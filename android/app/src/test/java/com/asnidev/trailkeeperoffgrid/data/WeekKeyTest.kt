package com.asnidev.trailkeeperoffgrid.data

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class WeekKeyTest {
    private val utc = ZoneId.of("UTC")

    @Test
    fun yearEndBelongsToWeek53() {
        assertEquals("2026-W53", isoWeekKey("2026-12-31T10:00:00Z", utc))
        assertEquals("2026-W53", isoWeekKey("2027-01-01T10:00:00Z", utc))
    }

    @Test
    fun firstWeekAndPadding() {
        assertEquals("2026-W01", isoWeekKey("2026-01-01T10:00:00Z", utc))
        assertEquals("2026-W52", isoWeekKey("2026-12-22T06:03:03.123Z", utc))
    }

    @Test
    fun usesGivenZone() {
        // 23:30 UTC on Sunday 2026-01-04 is already Monday in Tokyo (week 2).
        assertEquals("2026-W01", isoWeekKey("2026-01-04T23:30:00Z", utc))
        assertEquals("2026-W02", isoWeekKey("2026-01-04T23:30:00Z", ZoneId.of("Asia/Tokyo")))
    }

    @Test
    fun badInputFallsBack() {
        assertEquals("2026-12-22", isoWeekKey("2026-12-22 nonsense"))
        assertEquals("", isoWeekKey(""))
    }
}
