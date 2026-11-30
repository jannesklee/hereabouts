package de.jannesklee.hereabouts.net

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The answers as the server sends them (see the shapes in CLAUDE.md). */
class ParseTest {
    @Test
    fun `member with a position`() {
        val m = parseMember(
            JSONObject(
                """{"type":"guest","userId":"guest_3","displayName":"Mom","avatarUrl":null,"isMe":false,
                "lat":52.5,"lon":13.38,"acc":20.0,"updatedAt":1710500010,"hasPosition":true}""",
            ),
        )
        assertEquals("guest_3", m.userId)
        assertEquals("Mom", m.displayName)
        assertTrue(m.isGuest)
        assertTrue(m.isOnMap)
        assertEquals(52.5, m.lat!!, 0.0)
        assertEquals(1710500010L, m.updatedAt)
    }

    @Test
    fun `member without a position`() {
        val m = parseMember(
            JSONObject(
                """{"type":"user","userId":"admin","displayName":"","isMe":true,
                "lat":null,"lon":null,"acc":null,"updatedAt":null,"hasPosition":false}""",
            ),
        )
        assertEquals("admin", m.displayName)
        assertFalse(m.isGuest)
        assertFalse(m.isOnMap)
        assertNull(m.lat)
        assertNull(m.updatedAt)
    }

    @Test
    fun `share link with and without an end`() {
        val timed = parseShare(JSONObject("""{"id":4,"token":"t","url":"https://x/view/t","expiresAt":1710500000,"createdAt":1}"""))
        assertEquals(4, timed.id)
        assertEquals(1710500000L, timed.expiresAt)
        val open = parseShare(JSONObject("""{"id":5,"token":"u","url":"https://x/view/u","expiresAt":null,"createdAt":1}"""))
        assertNull(open.expiresAt)
    }
}
