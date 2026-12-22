package com.asnidev.trailkeeperoffgrid.data

import java.time.Instant
import java.time.ZoneId
import java.time.temporal.IsoFields

/**
 * ISO week key "YYYY-Www" of an ISO-8601 instant string, in [zone]. The year
 * is the ISO week-based year. If [startedAt] does not parse, falls back to its
 * first 10 characters. Pure Kotlin, so it runs in a JVM test.
 */
fun isoWeekKey(startedAt: String, zone: ZoneId = ZoneId.systemDefault()): String =
    runCatching {
        val d = Instant.parse(startedAt).atZone(zone)
        val year = d.get(IsoFields.WEEK_BASED_YEAR)
        val week = d.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
        "%04d-W%02d".format(year, week)
    }.getOrElse { startedAt.take(10) }
