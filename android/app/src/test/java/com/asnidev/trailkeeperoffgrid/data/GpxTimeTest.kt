package com.asnidev.trailkeeperoffgrid.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GpxTimeTest {

    @Test
    fun `an ISO time stays`() {
        assertEquals("2026-05-01T10:00:00Z", Gpx.cleanTime(" 2026-05-01T10:00:00Z\n"))
        assertEquals("2026-05-01T10:00:00.123Z", Gpx.cleanTime("2026-05-01T10:00:00.123Z"))
        assertEquals("2026-05-01T12:00:00+02:00", Gpx.cleanTime("2026-05-01T12:00:00+02:00"))
        assertEquals("2026-05-01T10:00:00", Gpx.cleanTime("2026-05-01T10:00:00"))
    }

    @Test
    fun `a blank, too long or bad time is dropped`() {
        assertNull(Gpx.cleanTime(null))
        assertNull(Gpx.cleanTime("   "))
        assertNull(Gpx.cleanTime("yesterday"))
        assertNull(Gpx.cleanTime("2026-05-01T10:00:00Z" + " ".repeat(10) + "x".repeat(TextLimits.MAX_ID_CHARS)))
        assertNull(Gpx.cleanTime("x".repeat(3_000_000)))
    }

    @Test
    fun `the segment limit message names the limit`() {
        assertEquals(500, Gpx.MAX_SEGMENTS)
        assertEquals("This GPX file has more than 500 tracks or routes.", Gpx.TOO_MANY_SEGMENTS_MESSAGE)
    }
}
