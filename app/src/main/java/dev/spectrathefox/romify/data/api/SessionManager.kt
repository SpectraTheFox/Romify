package dev.spectrathefox.romify.data.api

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.util.Log
import dev.spectrathefox.romify.data.settings.ConnectionPreference
import dev.spectrathefox.romify.data.settings.SecretStore
import dev.spectrathefox.romify.data.settings.ServerProfile
import dev.spectrathefox.romify.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Authenticator
import okhttp3.Credentials
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.Route
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException

enum class AddressKind { LOCAL, EXTERNAL }

sealed interface ConnectionState {
    data object NoServer : ConnectionState
    data class Connecting(val serverName: String) : ConnectionState
    data class Connected(val serverName: String, val baseUrl: HttpUrl, val via: AddressKind, val version: String? = null) : ConnectionState
    data class Failed(val serverName: String, val message: String) : ConnectionState
}

class LoginException(message: String) : Exception(message)

data class ConnectionTest(
    val localReachable: Boolean?,
    val externalReachable: Boolean?,
    val loginError: String?,
) {
    val ok get() = loginError == null && (localReachable == true || externalReachable == true)
}

/**
 * Owns the connection to the active RomM server: picks the local or external address,
 * logs in, keeps the access token fresh and exposes the OkHttp client / Retrofit API.
 */
class SessionManager(
    context: Context,
    private val settings: SettingsRepository,
    private val secrets: SecretStore,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.NoServer)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    @Volatile var baseUrl: HttpUrl? = null
        private set
    @Volatile private var accessToken: String? = null
    @Volatile private var basicAuth: String? = null
    @Volatile private var profile: ServerProfile? = null

    private val connectMutex = Mutex()

    val plainClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    private val probeClient: OkHttpClient = plainClient.newBuilder()
        .connectTimeout(1500, TimeUnit.MILLISECONDS)
        .readTimeout(2500, TimeUnit.MILLISECONDS)
        .callTimeout(3500, TimeUnit.MILLISECONDS)
        .build()

    /** Client for API, image and download requests: rewrites the host and authenticates. */
    val apiClient: OkHttpClient = plainClient.newBuilder()
        .readTimeout(60, TimeUnit.SECONDS)
        .addInterceptor(HostRewriteInterceptor())
        .addInterceptor(AuthInterceptor())
        .authenticator(TokenAuthenticator())
        .build()

    val api: RommApi = Retrofit.Builder()
        .baseUrl(ServerUrls.PLACEHOLDER_BASE)
        .client(apiClient)
        .addConverterFactory(RommJson.asConverterFactory("application/json".toMediaType()))
        .build()
        .create(RommApi::class.java)

    init {
        // Re-pick local vs external whenever the network changes (e.g. leaving home Wi-Fi).
        val cm = context.getSystemService(ConnectivityManager::class.java)
        cm?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) = scheduleReconnect()
            override fun onLost(network: Network) = scheduleReconnect()
        })
    }

    private var reconnectJob: Job? = null
    private fun scheduleReconnect() {
        val p = profile ?: return
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay(1200)
            connect(p)
        }
    }

    fun imageUrl(path: String?): String? = baseUrl?.let { ServerUrls.resourceUrl(it, path) }

    fun url(relative: String): HttpUrl? = baseUrl?.let { ServerUrls.resolve(it, relative) }

    /** Connects to [server], using [password] if given (and storing it) or the saved credentials. */
    suspend fun connect(server: ServerProfile, password: String? = null): Result<Unit> = connectMutex.withLock {
        withContext(Dispatchers.IO) {
            _state.value = ConnectionState.Connecting(server.name)
            if (profile?.id != server.id) {
                accessToken = null
                basicAuth = null
            }
            profile = server
            val result = runCatching {
                val (base, via) = resolveAddress(server)
                    ?: throw LoginException("Can't reach ${server.name}. Check the address and that you're on the right network.")
                baseUrl = base
                if (password != null) secrets.put(SecretStore.passwordKey(server.id), password)
                authenticate(server, base, password)
                val version = runCatching { api.heartbeat().system?.version }.getOrNull()
                _state.value = ConnectionState.Connected(server.name, base, via, version)
            }
            result.exceptionOrNull()?.let {
                Log.w(TAG, "connect failed", it)
                _state.value = ConnectionState.Failed(server.name, friendlyMessage(it))
            }
            result
        }
    }

    fun disconnect() {
        profile = null
        baseUrl = null
        accessToken = null
        basicAuth = null
        _state.value = ConnectionState.NoServer
    }

    /** Checks each address and the credentials without changing the active session. */
    suspend fun test(server: ServerProfile, password: String?): ConnectionTest = withContext(Dispatchers.IO) {
        val local = ServerUrls.normalize(server.localUrl)
        val external = server.externalUrl.takeIf { it.isNotBlank() }
            ?.let { ServerUrls.normalize(it, ServerUrls.externalScheme(it)) }
        val localOk = local?.let { probe(it) }
        val externalOk = external?.let { probe(it) }
        val base = when {
            localOk == true -> local
            externalOk == true -> external
            else -> null
        }
        val loginError = if (base == null) {
            "Neither address responded."
        } else {
            val pw = password ?: secrets.get(SecretStore.passwordKey(server.id))
            if (pw == null) "No password saved." else runCatching { passwordGrant(base, server.username, pw) }
                .fold({ null }, { friendlyMessage(it) })
        }
        ConnectionTest(localOk, externalOk, loginError)
    }

    private fun resolveAddress(server: ServerProfile): Pair<HttpUrl, AddressKind>? {
        val local = ServerUrls.normalize(server.localUrl)?.let { it to AddressKind.LOCAL }
        val external = server.externalUrl.takeIf { it.isNotBlank() }
            ?.let { ServerUrls.normalize(it, ServerUrls.externalScheme(it)) }
            ?.let { it to AddressKind.EXTERNAL }
        val order = when (server.preference) {
            ConnectionPreference.AUTO -> listOfNotNull(local, external)
            ConnectionPreference.LOCAL -> listOfNotNull(local)
            ConnectionPreference.EXTERNAL -> listOfNotNull(external ?: local)
        }
        return order.firstOrNull { probe(it.first) }
    }

    private fun probe(base: HttpUrl): Boolean {
        for (path in listOf("api/heartbeat/live", "api/heartbeat")) {
            val url = ServerUrls.resolve(base, path) ?: continue
            val ok = runCatching {
                probeClient.newCall(Request.Builder().url(url).get().build()).execute().use { it.isSuccessful }
            }.getOrDefault(false)
            if (ok) return true
        }
        return false
    }

    private fun authenticate(server: ServerProfile, base: HttpUrl, password: String?) {
        // Try the saved refresh token first so we don't need the password for every launch.
        if (password == null) {
            secrets.get(SecretStore.refreshKey(server.id))?.let { rt ->
                val ok = runCatching { refreshGrant(base, server.id, rt) }.isSuccess
                if (ok) return
            }
        }
        val pw = password ?: secrets.get(SecretStore.passwordKey(server.id))
            ?: throw LoginException("Sign in again: no saved password for ${server.name}.")
        passwordGrantAndStore(server, base, pw)
    }

    private fun passwordGrantAndStore(server: ServerProfile, base: HttpUrl, password: String) {
        try {
            val token = passwordGrant(base, server.username, password)
            accessToken = token.accessToken
            basicAuth = null
            secrets.put(SecretStore.refreshKey(server.id), token.refreshToken)
        } catch (e: TokenEndpointMissing) {
            // Older or OAuth-less servers: fall back to HTTP Basic on every request.
            val cred = Credentials.basic(server.username, password)
            val url = ServerUrls.resolve(base, "api/platforms")!!
            plainClient.newCall(Request.Builder().url(url).header("Authorization", cred).build()).execute().use {
                if (it.code == 401 || it.code == 403) throw LoginException("Wrong username or password.")
                if (!it.isSuccessful) throw LoginException("Server error (${it.code}).")
            }
            basicAuth = cred
            accessToken = null
        }
    }

    private class TokenEndpointMissing : IOException()

    private fun passwordGrant(base: HttpUrl, username: String, password: String): TokenResponse {
        var lastCode = 0
        for (scope in SCOPES) {
            val body = FormBody.Builder()
                .add("grant_type", "password")
                .add("username", username)
                .add("password", password)
                .add("scope", scope)
                .build()
            val res = tokenCall(base, body)
            lastCode = res.first
            when (res.first) {
                in 200..299 -> return RommJson.decodeFromString(TokenResponse.serializer(), res.second)
                401 -> throw LoginException("Wrong username or password.")
                403 -> continue // likely a scope this user doesn't have; retry with fewer
                404, 405 -> throw TokenEndpointMissing()
                else -> throw LoginException("Server error (${res.first}).")
            }
        }
        throw LoginException(if (lastCode == 403) "This account isn't allowed to read the library." else "Login failed.")
    }

    private fun refreshGrant(base: HttpUrl, serverId: String, refreshToken: String) {
        val body = FormBody.Builder()
            .add("grant_type", "refresh_token")
            .add("refresh_token", refreshToken)
            .build()
        val (code, text) = tokenCall(base, body)
        if (code !in 200..299) throw LoginException("Refresh failed ($code)")
        val token = RommJson.decodeFromString(TokenResponse.serializer(), text)
        accessToken = token.accessToken
        basicAuth = null
        token.refreshToken?.let { secrets.put(SecretStore.refreshKey(serverId), it) }
    }

    private fun tokenCall(base: HttpUrl, body: FormBody): Pair<Int, String> {
        val url = ServerUrls.resolve(base, "api/token")!!
        return plainClient.newCall(Request.Builder().url(url).post(body).build()).execute().use {
            it.code to (it.body?.string() ?: "")
        }
    }

    /** Called from OkHttp's thread when a request got 401. Returns true if credentials were renewed. */
    @Synchronized
    private fun renewBlocking(failedWith: String?): Boolean {
        val server = profile ?: return false
        val base = baseUrl ?: return false
        val current = accessToken?.let { "Bearer $it" } ?: basicAuth
        if (current != null && current != failedWith) return true // another thread already renewed
        if (basicAuth != null) return false
        secrets.get(SecretStore.refreshKey(server.id))?.let { rt ->
            if (runCatching { refreshGrant(base, server.id, rt) }.isSuccess) return true
        }
        val pw = secrets.get(SecretStore.passwordKey(server.id)) ?: return false
        return runCatching { passwordGrantAndStore(server, base, pw) }.isSuccess
    }

    /**
     * Signs in again with the saved password. Tokens from before save sync existed lack the
     * assets.write scope, and refreshing a token keeps its old scopes, so this picks them up.
     */
    @Synchronized
    fun reloginBlocking(): Boolean {
        val server = profile ?: return false
        val base = baseUrl ?: return false
        if (basicAuth != null) return false
        val pw = secrets.get(SecretStore.passwordKey(server.id)) ?: return false
        return runCatching { passwordGrantAndStore(server, base, pw) }.isSuccess
    }

    private fun authHeader(): String? = accessToken?.let { "Bearer $it" } ?: basicAuth

    private inner class HostRewriteInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            if (req.url.host != ServerUrls.PLACEHOLDER_HOST) return chain.proceed(req)
            val base = baseUrl ?: throw IOException("Not connected to a RomM server")
            val rel = req.url.encodedPath.trimStart('/') + (req.url.encodedQuery?.let { "?$it" } ?: "")
            val target = base.resolve(rel) ?: throw IOException("Bad URL $rel")
            return chain.proceed(req.newBuilder().url(target).build())
        }
    }

    private inner class AuthInterceptor : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val req = chain.request()
            val base = baseUrl
            val header = authHeader()
            if (base == null || header == null || req.header("Authorization") != null ||
                req.url.host != base.host || req.url.port != base.port
            ) return chain.proceed(req)
            return chain.proceed(req.newBuilder().header("Authorization", header).build())
        }
    }

    private inner class TokenAuthenticator : Authenticator {
        override fun authenticate(route: Route?, response: Response): Request? {
            if (responseCount(response) >= 2) return null
            val base = baseUrl ?: return null
            if (response.request.url.host != base.host) return null
            val failed = response.request.header("Authorization")
            if (!renewBlocking(failed)) return null
            val header = authHeader() ?: return null
            return response.request.newBuilder().header("Authorization", header).build()
        }

        private fun responseCount(response: Response): Int {
            var r: Response? = response
            var n = 0
            while (r != null) { n++; r = r.priorResponse }
            return n
        }
    }

    companion object {
        private const val TAG = "Romify"
        private val SCOPES = listOf(
            // assets.* covers saves: reading and uploading them.
            "me.read roms.read platforms.read assets.read assets.write",
            "me.read roms.read platforms.read assets.read",
            "roms.read platforms.read",
        )

        fun friendlyMessage(t: Throwable): String = when (t) {
            is LoginException -> t.message ?: "Login failed."
            is UnknownHostException -> "Unknown host. Check the server address."
            is ConnectException -> "Connection refused. Is RomM running?"
            is SocketTimeoutException -> "The server took too long to answer."
            is SSLException -> "Secure connection failed (HTTPS problem)."
            is retrofit2.HttpException -> "Server error (${t.code()})."
            else -> t.message ?: t.javaClass.simpleName
        }
    }
}
