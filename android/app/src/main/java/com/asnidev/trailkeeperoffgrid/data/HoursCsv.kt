package com.asnidev.trailkeeperoffgrid.data

import com.asnidev.trailkeeperoffgrid.data.local.JobTypeEntity
import com.asnidev.trailkeeperoffgrid.data.local.SegmentWorkEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailEntity
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The optional value of one volunteer hour. [amount] is per person-hour. */
data class HourValue(val amount: Double, val currency: String)

/** Pure checks for [HourValue] (no Android types, so JVM tests run). */
object HourValueRules {
    const val MAX_AMOUNT = 100_000.0
    const val MAX_CURRENCY_CHARS = 8

    /** An error text for the amount only, or null. */
    fun checkAmount(amount: Double): String? =
        if (amount.isNaN() || amount.isInfinite() || amount <= 0.0 || amount > MAX_AMOUNT) {
            "Value must be more than 0 and at most 100000"
        } else {
            null
        }

    /** An error text for the currency only, or null. */
    fun checkCurrency(currency: String): String? = when {
        currency.trim().length !in 1..MAX_CURRENCY_CHARS -> "Currency must have 1 to 8 characters"
        currency.any { it.isISOControl() } -> "Currency has invalid characters"
        else -> null
    }

    /** An error text, or null when the input is valid. */
    fun check(amount: Double, currency: String): String? = checkAmount(amount) ?: checkCurrency(currency)
}

/**
 * Builds the volunteer-hours CSV (RFC 4180, CRLF, UTF-8 BOM). Pure functions:
 * no Android types. Text cells that start with a formula character get a
 * leading apostrophe (CSV injection guard).
 */
object HoursCsv {
    const val BOM = "\uFEFF"
    private const val CRLF = "\r\n"
    private const val MAX_FILE_NAME_CHARS = 100
    private val DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.ROOT)
    private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT)

    private class Row(val rec: SegmentWorkEntity, val start: ZonedDateTime)

    /** Local date of an ISO timestamp, or null when it does not parse. */
    private fun parse(iso: String?, zone: ZoneId): ZonedDateTime? {
        if (iso.isNullOrBlank()) return null
        return runCatching { Instant.parse(iso).atZone(zone) }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(iso).atZoneSameInstant(zone) }.getOrNull()
    }

    /** Records whose local start date is in [from]..[to] (inclusive), by start time. */
    private fun select(
        records: List<SegmentWorkEntity>,
        from: LocalDate,
        to: LocalDate,
        zone: ZoneId,
    ): List<Row> = records.mapNotNull { r ->
        val s = parse(r.startedAt, zone) ?: return@mapNotNull null
        val d = s.toLocalDate()
        if (d.isBefore(from) || d.isAfter(to)) null else Row(r, s)
    }.sortedBy { it.start.toInstant() }

    /** Number of records [build] writes for this range. */
    fun count(records: List<SegmentWorkEntity>, from: LocalDate, to: LocalDate, zone: ZoneId): Int =
        select(records, from, to, zone).size

    fun build(
        records: List<SegmentWorkEntity>,
        jobTypes: List<JobTypeEntity>,
        trails: List<TrailEntity>,
        from: LocalDate,
        to: LocalDate,
        zone: ZoneId,
        hourValue: HourValue?,
        out: Appendable,
    ) {
        val trailNames = trails.associate { it.id to it.name }
        val jobLabels = jobTypes.associate { it.id to it.label }
        val withValue = hourValue != null
        out.append(BOM)

        val header = mutableListOf(
            "Date", "Start", "End", "Trail", "Job type", "Active hours", "Crew",
            "Person-hours", "Quantity", "Unit", "Notes",
        )
        if (hourValue != null) header += "Value (${hourValue.currency.trim()})"
        out.append(line(header.map { text(it) }))

        class Sum(var seconds: Long = 0, var personHours: Double = 0.0) {
            var quantity = 0.0
            var unit: String? = null
            var mixedUnits = false
        }
        val total = Sum()
        val perJob = HashMap<String, Sum>()
        val noJob = "\u0000none"

        for (row in select(records, from, to, zone)) {
            val r = row.rec
            val end = parse(r.endedAt, zone)
            val jobLabel = r.jobTypeId?.let { jobLabels[it] }
            val cells = mutableListOf(
                row.start.format(DATE_FMT),
                row.start.format(TIME_FMT),
                end?.format(TIME_FMT).orEmpty(),
                text(r.trailId?.let { trailNames[it] }.orEmpty()),
                text(jobLabel.orEmpty()),
                hours(r.activeSeconds / 3600.0),
                r.crewSize.toString(),
                hours(r.personHours),
                number(r.quantity),
                text(r.unit),
                text(r.notes),
            )
            if (hourValue != null) cells += hours(r.personHours * hourValue.amount)
            out.append(line(cells))

            total.seconds += r.activeSeconds
            total.personHours += r.personHours
            val s = perJob.getOrPut(jobLabel ?: noJob) { Sum() }
            s.seconds += r.activeSeconds
            s.personHours += r.personHours
            s.quantity += r.quantity
            if (s.unit == null) s.unit = r.unit else if (s.unit != r.unit) s.mixedUnits = true
        }

        fun totalRow(label: String, s: Sum, quantity: Boolean): String {
            val cells = MutableList(header.size) { "" }
            cells[0] = text(label)
            cells[5] = hours(s.seconds / 3600.0)
            cells[7] = hours(s.personHours)
            if (quantity && !s.mixedUnits && s.unit != null) {
                cells[8] = number(s.quantity)
                cells[9] = text(s.unit.orEmpty())
            }
            if (hourValue != null) cells[11] = hours(s.personHours * hourValue.amount)
            return line(cells)
        }

        out.append(CRLF)
        out.append(totalRow("TOTAL", total, false))
        perJob.entries
            .sortedWith(compareBy({ it.key == noJob }, { it.key.lowercase(Locale.ROOT) }, { it.key }))
            .forEach { (label, s) ->
                val name = if (label == noJob) "(no job type)" else label
                out.append(totalRow("TOTAL $name", s, true))
            }
    }

    /** Builds the whole CSV in memory (for tests and small data). */
    fun build(
        records: List<SegmentWorkEntity>,
        jobTypes: List<JobTypeEntity>,
        trails: List<TrailEntity>,
        from: LocalDate,
        to: LocalDate,
        zone: ZoneId,
        hourValue: HourValue?,
    ): String = StringBuilder().also { build(records, jobTypes, trails, from, to, zone, hourValue, it) }.toString()

    /** A safe file name: only [A-Za-z0-9._-], at most 100 chars. */
    fun fileName(project: String, from: LocalDate, to: LocalDate): String {
        val id = project.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val name = "hours-$id-$from-$to.csv"
        if (name.length <= MAX_FILE_NAME_CHARS) return name
        val tail = "-$from-$to.csv"
        return name.take(MAX_FILE_NAME_CHARS - tail.length) + tail
    }

    /** Formula guard: a leading apostrophe on text that a spreadsheet could run. */
    internal fun text(s: String): String =
        if (s.firstOrNull { !it.isWhitespace() && it != '"' && it != '\u00A0' }
                ?.let { it in "=+-@" } == true || (s.isNotEmpty() && s[0] in "\t\r\n")
        ) {
            "'$s"
        } else {
            s
        }

    internal fun quote(cell: String): String =
        if (cell.any { it == ',' || it == '"' || it == '\r' || it == '\n' }) {
            "\"" + cell.replace("\"", "\"\"") + "\""
        } else {
            cell
        }

    private fun line(cells: List<String>): String = cells.joinToString(",") { quote(it) } + CRLF

    private fun hours(v: Double): String = String.format(Locale.ROOT, "%.2f", v)

    private fun number(v: Double): String =
        String.format(Locale.ROOT, "%.2f", v).trimEnd('0').trimEnd('.').ifEmpty { "0" }
}
