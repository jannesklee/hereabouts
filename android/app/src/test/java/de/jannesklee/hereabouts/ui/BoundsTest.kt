package de.jannesklee.hereabouts.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class BoundsTest {
    @Test
    fun `people far apart keep their area`() {
        val b = bounds(listOf(52.0 to 13.0, 53.0 to 14.0))
        assertEquals(Bounds(west = 13.0, south = 52.0, east = 14.0, north = 53.0), b)
    }

    @Test
    fun `one person gets at least about a kilometre around them`() {
        val b = bounds(listOf(52.5 to 13.4))
        assertEquals(0.01, b.east - b.west, 1e-9)
        assertEquals(0.01, b.north - b.south, 1e-9)
        assertEquals(13.4, (b.east + b.west) / 2, 1e-9)
        assertEquals(52.5, (b.north + b.south) / 2, 1e-9)
    }
}
