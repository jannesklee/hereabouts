package de.jannesklee.hereabouts.sharing

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The filter for Android 8–11, where GPS and network location arrive side by side. */
class FixFilterTest {
    private val gps = Fix(time = 100_000, provider = "gps", accuracy = 5f)

    @Test
    fun `repeated and older fixes are dropped`() {
        assertFalse(isBetterFix(gps, gps))
        assertFalse(isBetterFix(gps.copy(time = 90_000), gps))
    }

    @Test
    fun `a newer fix from the same provider always counts`() {
        assertTrue(isBetterFix(gps.copy(time = 101_000, accuracy = 50f), gps))
    }

    @Test
    fun `a rough network fix doesn't replace a recent good GPS fix`() {
        assertFalse(isBetterFix(Fix(time = 105_000, provider = "network", accuracy = 40f), gps))
        assertTrue(isBetterFix(Fix(time = 105_000, provider = "network", accuracy = 4f), gps))
    }

    @Test
    fun `after 30 seconds without GPS the network fix is taken`() {
        assertTrue(isBetterFix(Fix(time = 131_000, provider = "network", accuracy = 40f), gps))
    }
}
