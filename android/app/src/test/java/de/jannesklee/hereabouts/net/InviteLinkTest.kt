package de.jannesklee.hereabouts.net

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class InviteLinkTest {
    @Test
    fun `plain invite link`() {
        assertEquals(
            InviteLink("https://cloud.example.com", "abc123"),
            parseInviteUrl("https://cloud.example.com/apps/hereabouts/join/abc123"),
        )
    }

    @Test
    fun `with index php, spaces, query and trailing slash`() {
        assertEquals(
            InviteLink("https://cloud.example.com", "abc123"),
            parseInviteUrl("  https://cloud.example.com/index.php/apps/hereabouts/join/abc123/?app=missing "),
        )
    }

    @Test
    fun `Nextcloud under a path and with a port`() {
        assertEquals(
            InviteLink("http://example.com:8080/nextcloud", "abc123"),
            parseInviteUrl("http://example.com:8080/nextcloud/index.php/apps/hereabouts/join/abc123"),
        )
    }

    @Test
    fun `not an invite link`() {
        assertNull(parseInviteUrl("https://cloud.example.com/apps/hereabouts/"))
        assertNull(parseInviteUrl("https://cloud.example.com/apps/hereabouts/join/"))
        assertNull(parseInviteUrl("cloud.example.com/apps/hereabouts/join/abc"))
        assertNull(parseInviteUrl("ftp://cloud.example.com/join/abc"))
        assertNull(parseInviteUrl("not a link"))
    }
}

class AppLinkTest {
    @Test
    fun `the web page's app link carries the invite`() {
        assertEquals(
            "https://cloud.example.com/apps/hereabouts/join/abc123",
            inviteFromAppLink("hereabouts://join?url=https%3A%2F%2Fcloud.example.com%2Fapps%2Fhereabouts%2Fjoin%2Fabc123"),
        )
    }

    @Test
    fun `other links are ignored`() {
        assertNull(inviteFromAppLink(null))
        assertNull(inviteFromAppLink("hereabouts://join"))
        assertNull(inviteFromAppLink("hereabouts://other?url=https%3A%2F%2Fx%2Fapps%2Fhereabouts%2Fjoin%2Fa"))
        assertNull(inviteFromAppLink("hereabouts://join?url=https%3A%2F%2Fcloud.example.com%2Fnothing"))
        assertNull(inviteFromAppLink("https://cloud.example.com/apps/hereabouts/join/abc123"))
    }
}
