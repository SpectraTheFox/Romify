package dev.spectrathefox.romify

import dev.spectrathefox.romify.download.DownloadWorker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadErrorTest {
    @Test fun nginxForbiddenExplainsPermissions() {
        val html = "<html>\n<head><title>403 Forbidden</title></head>\n</html>"
        val msg = DownloadWorker.serverError(403, html, "nginx/1.30.7")
        assertTrue(msg, msg.contains("permissions"))
    }

    @Test fun rommDetailIsShown() {
        val msg = DownloadWorker.serverError(403, """{"detail":"Forbidden"}""", "nginx")
        assertEquals("Server refused the download (403): Forbidden", msg)
    }

    @Test fun plainCodeFallback() {
        assertEquals("Server answered 500", DownloadWorker.serverError(500, "", null))
    }
}
