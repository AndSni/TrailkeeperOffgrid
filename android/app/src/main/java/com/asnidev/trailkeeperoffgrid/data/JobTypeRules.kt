package com.asnidev.trailkeeperoffgrid.data

/** Pure checks for the job-type editor (no Android types). */
object JobTypeRules {
    const val GENERAL_ID = "general"
    const val MAX_LABEL_CHARS = 80
    const val MAX_CREW = 50
    const val MAX_RATE = 10_000.0
    val UNITS = listOf("hours", "km", "m2", "count")

    /** Colors for new job types, picked by position. */
    val PALETTE = listOf("#4C6B3C", "#6B4C3C", "#B7791F", "#2F6D7A", "#8A6A4A", "#B23B3B", "#5C6450", "#607D8B")

    fun colorFor(position: Int): String = PALETTE[Math.floorMod(position, PALETTE.size)]

    /** Same rule as the structure-type key: lower case, a-z 0-9 and "_", max 64. */
    fun slug(label: String): String =
        label.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(64).trim('_')

    private fun isBidi(c: Char) =
        c == '\u061C' || c == '\u200E' || c == '\u200F' || c in '\u202A'..'\u202E' || c in '\u2066'..'\u2069'

    /** Imported label: no control or bidi-override characters, trimmed, at most 80 chars. */
    fun cleanLabel(label: String?): String =
        (label ?: "").filterNot { it.isISOControl() || isBidi(it) }.trim().take(MAX_LABEL_CHARS).trim()

    /**
     * An error text, or null when the input is valid. [otherLabels] are the
     * labels of all other job types (the label must be unique, ignoring case).
     */
    fun check(
        label: String,
        unit: String,
        defaultCrew: Int,
        expectedRate: Double?,
        otherLabels: Collection<String>,
    ): String? {
        val l = label.trim()
        return when {
            l.length !in 1..MAX_LABEL_CHARS -> "Name must have 1 to 80 characters"
            l.any { it.isISOControl() } -> "Name has invalid characters"
            otherLabels.any { it.trim().equals(l, ignoreCase = true) } -> "\"$l\" already exists"
            unit !in UNITS -> "Unit must be hours, km, m2 or count"
            defaultCrew !in 1..MAX_CREW -> "Crew must be 1 to 50"
            expectedRate != null &&
                (expectedRate.isNaN() || expectedRate <= 0.0 || expectedRate > MAX_RATE) ->
                "Expected rate must be more than 0 and at most 10000"
            else -> null
        }
    }
}
