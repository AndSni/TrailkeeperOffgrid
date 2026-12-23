package com.asnidev.trailkeeperoffgrid.data

import com.asnidev.trailkeeperoffgrid.data.local.JobTypeEntity
import com.asnidev.trailkeeperoffgrid.data.local.SegmentWorkEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailEntity
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HoursCsvTest {
    private val zone = ZoneId.of("UTC")
    private val jobs = listOf(
        job("a", "Brushcutting", "km"),
        job("b", "Drainage", "count"),
    )

    private fun job(id: String, label: String, unit: String) =
        JobTypeEntity(id, "", id, label, unit, 1, null, "#000000", "x")

    private fun trail(id: String, name: String) = TrailEntity(
        id = id, organisationId = "o", projectId = null, name = name, activity = "", difficulty = "",
        status = "", source = "", lengthM = 0.0, geometryJson = null,
    )

    private fun rec(
        id: String,
        start: String,
        job: String? = "a",
        trail: String? = null,
        seconds: Int = 3600,
        crew: Int = 2,
        qty: Double = 1.5,
        unit: String = "km",
        notes: String = "",
    ) = SegmentWorkEntity(
        id = id, projectId = "p", jobTypeId = job, trailId = trail, quantity = qty, unit = unit,
        quantitySource = "manual", startedAt = start, endedAt = "2026-03-02T11:30:00Z", activeSeconds = seconds,
        crewSize = crew, equipmentJson = "[]", notes = notes, createdById = null,
        personHours = seconds / 3600.0 * crew, rateMinPerUnit = null, vsExpectedMinPerUnit = null,
    )

    private fun build(
        recs: List<SegmentWorkEntity>,
        from: String = "2026-01-01",
        to: String = "2026-12-31",
        value: HourValue? = null,
        trails: List<TrailEntity> = emptyList(),
        z: ZoneId = zone,
    ) = HoursCsv.build(recs, jobs, trails, LocalDate.parse(from), LocalDate.parse(to), z, value)

    private fun lines(csv: String) = csv.removePrefix(HoursCsv.BOM).split("\r\n")

    @Test
    fun bomCrlfAndHeader() {
        val csv = build(emptyList())
        assertTrue(csv.startsWith("\uFEFFDate,Start,End,Trail,Job type,Active hours,Crew,Person-hours,Quantity,Unit,Notes\r\n"))
        assertFalse(csv.removePrefix(HoursCsv.BOM).contains("Value"))
    }

    @Test
    fun emptyRangeHasOnlyHeaderAndZeroTotal() {
        val l = lines(build(listOf(rec("1", "2025-03-02T10:00:00Z"))))
        assertEquals(4, l.size) // header, empty, TOTAL, trailing ""
        assertEquals("", l[1])
        assertEquals("TOTAL,,,,,0.00,,0.00,,,", l[2])
    }

    @Test
    fun filtersInclusiveByLocalDateAndSorts() {
        val recs = listOf(
            rec("3", "2026-03-04T10:00:00Z"),
            rec("1", "2026-03-02T23:30:00Z"),
            rec("2", "2026-03-03T10:00:00Z"),
            rec("x", "2026-03-05T00:00:00Z"),
        )
        val l = lines(build(recs, "2026-03-02", "2026-03-04"))
        assertEquals("2026-03-02", l[1].substringBefore(','))
        assertEquals("2026-03-03", l[2].substringBefore(','))
        assertEquals("2026-03-04", l[3].substringBefore(','))
        assertEquals("", l[4])
    }

    @Test
    fun usesPhoneTimeZoneForDate() {
        val r = rec("1", "2026-03-02T23:30:00Z")
        val l = lines(build(listOf(r), "2026-03-03", "2026-03-03", z = ZoneId.of("Europe/Paris")))
        assertTrue(l[1].startsWith("2026-03-03,00:30,12:30,"))
    }

    @Test
    fun totalsAndPerJobTotals() {
        val recs = listOf(
            rec("1", "2026-03-02T10:00:00Z", job = "a", seconds = 3600, crew = 2, qty = 1.5),
            rec("2", "2026-03-02T12:00:00Z", job = "a", seconds = 1800, crew = 1, qty = 0.5),
            rec("3", "2026-03-02T14:00:00Z", job = "b", seconds = 7200, crew = 1, qty = 4.0, unit = "count"),
        )
        val l = lines(build(recs))
        assertEquals("2026-03-02,10:00,11:30,,Brushcutting,1.00,2,2.00,1.5,km,", l[1])
        assertEquals("TOTAL,,,,,3.50,,4.50,,,", l[5])
        assertEquals("TOTAL Brushcutting,,,,,1.50,,2.50,2,km,", l[6])
        assertEquals("TOTAL Drainage,,,,,2.00,,2.00,4,count,", l[7])
    }

    @Test
    fun mixedUnitsGiveNoQuantityTotal() {
        val recs = listOf(
            rec("1", "2026-03-02T10:00:00Z", qty = 1.0, unit = "km"),
            rec("2", "2026-03-02T12:00:00Z", qty = 2.0, unit = "hours"),
        )
        val l = lines(build(recs))
        assertEquals("TOTAL Brushcutting,,,,,2.00,,4.00,,,", l[5])
    }

    @Test
    fun missingJobTypeAndTrailGiveEmptyCellsAndOwnTotal() {
        val l = lines(build(listOf(rec("1", "2026-03-02T10:00:00Z", job = "gone", trail = "t9"))))
        assertEquals("2026-03-02,10:00,11:30,,,1.00,2,2.00,1.5,km,", l[1])
        assertTrue(l[4].startsWith("TOTAL (no job type),"))
    }

    @Test
    fun valueColumnAndTotals() {
        val recs = listOf(rec("1", "2026-03-02T10:00:00Z", seconds = 3600, crew = 2))
        val l = lines(build(recs, value = HourValue(10.5, "EUR")))
        assertTrue(l[0].endsWith(",Notes,Value (EUR)"))
        assertTrue(l[1].endsWith(",km,,21.00"))
        assertEquals("TOTAL,,,,,1.00,,2.00,,,,21.00", l[3])
        assertEquals("TOTAL Brushcutting,,,,,1.00,,2.00,1.5,km,,21.00", l[4])
    }

    @Test
    fun rfc4180Quoting() {
        val recs = listOf(rec("1", "2026-03-02T10:00:00Z", notes = "a,b \"q\"\r\nline2"))
        val csv = build(recs, trails = listOf(trail("t", "x")))
        assertTrue(csv.contains(",\"a,b \"\"q\"\"\r\nline2\"\r\n"))
    }

    @Test
    fun formulaGuard() {
        for (c in listOf("=1+1", "+1", "-1", "@SUM(A1)", "\tx", "\rx")) {
            val recs = listOf(rec("1", "2026-03-02T10:00:00Z", notes = c))
            val csv = build(recs)
            assertTrue("guard $c", csv.contains("'" + c.replace("\"", "\"\"")) || csv.contains("\"'$c\""))
            assertFalse(csv.contains(",$c\r\n"))
        }
        assertEquals("'=x", HoursCsv.text("=x"))
        assertEquals("a=x", HoursCsv.text("a=x"))
    }

    @Test
    fun guardAppliesToTrailJobAndCurrency() {
        val badJobs = listOf(job("a", "=cmd", "km"))
        val csv = HoursCsv.build(
            listOf(rec("1", "2026-03-02T10:00:00Z", trail = "t")), badJobs, listOf(trail("t", "@evil")),
            LocalDate.parse("2026-01-01"), LocalDate.parse("2026-12-31"), zone, HourValue(1.0, "=X"),
        )
        assertTrue(csv.contains(",'@evil,'=cmd,"))
        assertTrue(csv.contains("Value (=X)"))
    }

    @Test
    fun fileNameIsSafeAndShort() {
        val n = HoursCsv.fileName("../a b/" + "x".repeat(300), LocalDate.parse("2026-01-01"), LocalDate.parse("2026-02-01"))
        assertTrue(n.length <= 100)
        assertTrue(Regex("[A-Za-z0-9._-]+").matches(n))
        assertTrue(n.endsWith("-2026-01-01-2026-02-01.csv"))
        assertEquals("hours-abc-2026-01-01-2026-02-01.csv", HoursCsv.fileName("abc", LocalDate.parse("2026-01-01"), LocalDate.parse("2026-02-01")))
    }

    @Test
    fun hourValueRules() {
        assertEquals(null, HourValueRules.check(10.0, " EUR "))
        assertTrue(HourValueRules.check(0.0, "EUR") != null)
        assertTrue(HourValueRules.check(100_000.01, "EUR") != null)
        assertTrue(HourValueRules.check(Double.NaN, "EUR") != null)
        assertTrue(HourValueRules.check(1.0, "  ") != null)
        assertTrue(HourValueRules.check(1.0, "123456789") != null)
    }

    @Test
    fun formulaGuardSkipsLeadingSpacesAndQuotes() {
        assertEquals("' =HYPERLINK(\"x\")", HoursCsv.text(" =HYPERLINK(\"x\")"))
        assertEquals("'\n=1+1", HoursCsv.text("\n=1+1"))
        assertEquals("'\"=1", HoursCsv.text("\"=1"))
        assertEquals("' \t@x", HoursCsv.text(" \t@x"))
        assertEquals("plain", HoursCsv.text("plain"))
        assertEquals(" a=b", HoursCsv.text(" a=b"))
    }

    @Test
    fun buildToAppendableMatchesString() {
        val sb = StringBuilder()
        val z = java.time.ZoneId.of("UTC")
        val d = java.time.LocalDate.of(2026, 1, 1)
        HoursCsv.build(emptyList(), emptyList(), emptyList(), d, d, z, null, sb)
        assertEquals(HoursCsv.build(emptyList(), emptyList(), emptyList(), d, d, z, null), sb.toString())
        assertTrue(sb.startsWith(HoursCsv.BOM))
    }

    @Test
    fun hourValueSplitChecks() {
        assertNull(HourValueRules.checkAmount(2.5))
        assertNotNull(HourValueRules.checkAmount(0.0))
        assertNull(HourValueRules.checkCurrency("EUR"))
        assertNotNull(HourValueRules.checkCurrency(" "))
    }
}
