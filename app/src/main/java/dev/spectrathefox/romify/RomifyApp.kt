package dev.spectrathefox.romify

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import coil3.svg.SvgDecoder
import dev.spectrathefox.romify.data.api.SessionManager
import dev.spectrathefox.romify.data.db.LibraryDatabase
import dev.spectrathefox.romify.data.local.LocalLibrary
import dev.spectrathefox.romify.data.repo.LibraryRepository
import dev.spectrathefox.romify.data.saves.SaveSyncManager
import dev.spectrathefox.romify.data.settings.SecretStore
import dev.spectrathefox.romify.data.settings.SettingsRepository
import dev.spectrathefox.romify.display.ScreenRoleManager
import dev.spectrathefox.romify.download.DownloadManager
import dev.spectrathefox.romify.input.InputRouter
import dev.spectrathefox.romify.ui.state.AppController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** App-wide singletons. Both activities (one per screen) share these, so they share all state. */
class AppContainer(val context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val settings = SettingsRepository(context, scope)
    val secrets = SecretStore(context)
    val session = SessionManager(context, settings, secrets, scope)
    private val database = LibraryDatabase.create(context)
    val library = LibraryRepository(database.dao(), session)
    val local = LocalLibrary(context, scope)
    val downloads = DownloadManager(context, scope)
    val saves = SaveSyncManager(context, settings, session, library, local)
    val input = InputRouter(scope) { settings.current.controller }
    val screens = ScreenRoleManager(
        context,
        scope,
        settings.settings.map { it.display }.stateIn(scope, SharingStarted.Eagerly, settings.current.display),
    )
    val controller = AppController(this)
}

class RomifyApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_DOWNLOADS, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                description = "ROM download progress"
            }
        )
        container.controller.start()
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                // Same client as the API so cover/icon requests to the server carry the login.
                add(OkHttpNetworkFetcherFactory(callFactory = { container.session.apiClient }))
                add(SvgDecoder.Factory())
            }
            .crossfade(true)
            .build()

    companion object {
        const val CHANNEL_DOWNLOADS = "downloads"
        fun container(context: Context): AppContainer = (context.applicationContext as RomifyApp).container
    }
}
