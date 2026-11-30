package de.jannesklee.hereabouts.sharing

import de.jannesklee.hereabouts.data.EndReason
import de.jannesklee.hereabouts.data.GuestLink
import de.jannesklee.hereabouts.net.GuestSendResult
import org.junit.Assert.assertEquals
import org.junit.Test

class GuestResultsTest {
    private val family = GuestLink(token = "fam", server = "https://a.example", name = "Kim", groupName = "Family", duration = 60, enabled = true)
    private val hiking = family.copy(token = "hik", groupName = "Hiking")

    @Test
    fun `a removed guest's link is switched off and marked`() {
        val result = applyGuestResults(listOf(family.copy(rejoin = true), hiking), mapOf(("fam" to "Kim") to GuestSendResult.REMOVED, ("hik" to "Kim") to GuestSendResult.OK))
        assertEquals(family.copy(enabled = false, ended = EndReason.REMOVED, rejoin = false), result[0])
        assertEquals(hiking, result[1])
    }

    @Test
    fun `a deleted group's link is marked gone`() {
        val result = applyGuestResults(listOf(family), mapOf(("fam" to "Kim") to GuestSendResult.GONE))
        assertEquals(family.copy(enabled = false, ended = EndReason.GONE), result[0])
    }

    @Test
    fun `an accepted rejoin is done, a failed one stays`() {
        val rejoining = family.copy(rejoin = true)
        assertEquals(family, applyGuestResults(listOf(rejoining), mapOf(("fam" to "Kim") to GuestSendResult.OK))[0])
        assertEquals(rejoining, applyGuestResults(listOf(rejoining), mapOf(("fam" to "Kim") to GuestSendResult.FAILED))[0])
    }

    @Test
    fun `links that weren't sent or were joined again under another name stay`() {
        val renamed = family.copy(name = "Kimberly")
        val result = applyGuestResults(listOf(renamed, hiking), mapOf(("fam" to "Kim") to GuestSendResult.REMOVED))
        assertEquals(listOf(renamed, hiking), result)
    }
}
