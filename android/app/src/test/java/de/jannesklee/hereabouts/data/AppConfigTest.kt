package de.jannesklee.hereabouts.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppConfigTest {
    @Test
    fun `settings survive saving and loading`() {
        val config = AppConfig(
            mode = AuthMode.GUEST,
            serverUrl = "https://example.com",
            guestLinks = listOf(
                GuestLink(token = "abc", server = "https://example.com", name = "Jane", groupName = "Family",
                    duration = 60, enabled = true),
                GuestLink(token = "def", server = "https://other.org", name = "J", duration = 0,
                    enabled = false, ended = EndReason.REMOVED, rejoin = true),
            ),
        )
        assertEquals(config, AppConfig.fromJson(config.toJson()))
    }

    @Test
    fun `an account needs server, user and app password`() {
        assertTrue(AppConfig(AuthMode.NEXTCLOUD, "https://example.com", "jane", "secret").isValid)
        assertFalse(AppConfig(AuthMode.NEXTCLOUD, "https://example.com", "jane", "").isValid)
        assertFalse(AppConfig(AuthMode.GUEST).isValid)
    }
}
