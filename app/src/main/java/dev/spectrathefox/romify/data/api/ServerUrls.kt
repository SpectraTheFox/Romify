package dev.spectrathefox.romify.data.api

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object ServerUrls {
    /** Retrofit base URL; rewritten to the real server per request. */
    const val PLACEHOLDER_HOST = "romm.invalid"
    const val PLACEHOLDER_BASE = "http://$PLACEHOLDER_HOST/"

    /**
     * Turns what a person types ("192.168.1.5:8080", "romm.example.com", "https://x/romm")
     * into a base URL ending in '/'. Addresses without a scheme get [defaultScheme].
     * Returns null when the input can't be a URL.
     */
    fun normalize(input: String, defaultScheme: String = "http"): HttpUrl? {
        var s = input.trim()
        if (s.isEmpty()) return null
        if (!s.contains("://")) s = "$defaultScheme://$s"
        val url = s.toHttpUrlOrNull() ?: return null
        if (url.host.isBlank()) return null
        // Drop query/fragment and a trailing "/api" someone may have pasted.
        val segments = url.pathSegments.filter { it.isNotEmpty() }.toMutableList()
        if (segments.lastOrNull()?.equals("api", ignoreCase = true) == true) segments.removeAt(segments.lastIndex)
        val builder = url.newBuilder().query(null).fragment(null).encodedPath("/")
        segments.forEach { builder.addPathSegment(it) }
        val built = builder.build()
        return if (built.encodedPath.endsWith("/")) built else built.newBuilder().addPathSegment("").build()
    }

    /** Default scheme for an external address: https unless it looks like a LAN IP. */
    fun externalScheme(input: String): String {
        val host = input.trim().substringBefore('/').substringBefore(':')
        return if (isPrivateHost(host)) "http" else "https"
    }

    fun isPrivateHost(host: String): Boolean {
        if (host.equals("localhost", true) || host.endsWith(".local", true) || host.endsWith(".lan", true)) return true
        val parts = host.split('.').mapNotNull { it.toIntOrNull() }
        if (parts.size != 4) return false
        return parts[0] == 10 || (parts[0] == 192 && parts[1] == 168) || (parts[0] == 172 && parts[1] in 16..31) || parts[0] == 127
    }

    /** Resolves [relative] (e.g. "api/roms/1/content/x.zip") against [base], keeping any base path. */
    fun resolve(base: HttpUrl, relative: String): HttpUrl? = base.resolve(relative.trimStart('/'))

    /** URL for a RomM resource path such as `roms/12/345/cover/small.png?ts=...`. */
    fun resourceUrl(base: HttpUrl, path: String?): String? {
        if (path.isNullOrBlank()) return null
        if (path.startsWith("http://") || path.startsWith("https://")) return path
        val clean = path.trimStart('/')
        val rel = if (clean.startsWith("assets/")) clean else "assets/romm/resources/$clean"
        return resolve(base, rel)?.toString()
    }
}
