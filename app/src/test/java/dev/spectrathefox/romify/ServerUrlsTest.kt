package dev.spectrathefox.romify

import dev.spectrathefox.romify.data.api.ServerUrls
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerUrlsTest {
    @Test fun ipAndPortGetHttp() {
        assertEquals("http://192.168.1.20:8080/", ServerUrls.normalize("192.168.1.20:8080").toString())
    }

    @Test fun whitespaceAndTrailingApiAreRemoved() {
        assertEquals("http://192.168.1.20:8080/", ServerUrls.normalize("  http://192.168.1.20:8080/api/ ").toString())
    }

    @Test fun subPathIsKept() {
        assertEquals("https://example.com/romm/", ServerUrls.normalize("https://example.com/romm").toString())
    }

    @Test fun queryAndFragmentDropped() {
        assertEquals("https://example.com/", ServerUrls.normalize("https://example.com/?x=1#top").toString())
    }

    @Test fun externalDefaultsToHttpsUnlessPrivate() {
        assertEquals("https", ServerUrls.externalScheme("romm.example.com"))
        assertEquals("http", ServerUrls.externalScheme("10.0.0.5:8080"))
        assertEquals("http", ServerUrls.externalScheme("172.20.1.1"))
        assertEquals("https", ServerUrls.externalScheme("172.40.1.1"))
        assertEquals(
            "https://romm.example.com/",
            ServerUrls.normalize("romm.example.com", ServerUrls.externalScheme("romm.example.com")).toString(),
        )
    }

    @Test fun privateHosts() {
        assertTrue(ServerUrls.isPrivateHost("192.168.0.2"))
        assertTrue(ServerUrls.isPrivateHost("nas.local"))
        assertFalse(ServerUrls.isPrivateHost("8.8.8.8"))
    }

    @Test fun garbageIsRejected() {
        assertNull(ServerUrls.normalize(""))
        assertNull(ServerUrls.normalize("   "))
        assertNull(ServerUrls.normalize("http://"))
    }

    @Test fun resolveKeepsBasePath() {
        val base = "https://example.com/romm/".toHttpUrl()
        assertEquals("https://example.com/romm/api/platforms", ServerUrls.resolve(base, "/api/platforms").toString())
    }

    @Test fun resourceUrls() {
        val base = "http://10.0.0.2:8080/".toHttpUrl()
        assertEquals(
            "http://10.0.0.2:8080/assets/romm/resources/roms/1/2/cover/small.png?ts=123",
            ServerUrls.resourceUrl(base, "roms/1/2/cover/small.png?ts=123"),
        )
        assertEquals("http://10.0.0.2:8080/assets/platforms/snes.svg", ServerUrls.resourceUrl(base, "/assets/platforms/snes.svg"))
        assertEquals("https://images.igdb.com/x.jpg", ServerUrls.resourceUrl(base, "https://images.igdb.com/x.jpg"))
        assertNull(ServerUrls.resourceUrl(base, ""))
    }
}
