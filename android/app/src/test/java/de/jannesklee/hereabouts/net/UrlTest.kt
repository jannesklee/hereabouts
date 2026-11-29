package de.jannesklee.hereabouts.net

import org.junit.Assert.assertEquals
import org.junit.Test

class UrlTest {
    @Test
    fun `withScheme adds https only when no scheme is given`() {
        assertEquals("https://cloud.example.com", withScheme("cloud.example.com"))
        assertEquals("https://cloud.example.com", withScheme("  cloud.example.com/ "))
        assertEquals("http://10.0.2.2:8080", withScheme("http://10.0.2.2:8080"))
        assertEquals("HTTPS://cloud.example.com", withScheme("HTTPS://cloud.example.com"))
    }

    @Test
    fun `appUrl always goes through index php exactly once`() {
        assertEquals(
            "https://example.com/index.php/apps/hereabouts/api/groups",
            appUrl("https://example.com/", "/api/groups"),
        )
        assertEquals(
            "https://example.com/nextcloud/index.php/apps/hereabouts/position",
            appUrl("https://example.com/nextcloud/index.php", "/position"),
        )
    }
}
