package com.asnidev.trailkeeperoffgrid.data

/**
 * Length limits for imported text. A row near the 2 MB SQLite CursorWindow
 * limit crashes Room when a list reads it, so an import cuts long text.
 */
object TextLimits {
    /** Titles, names, labels and short code-like values (status, kind, ...). */
    const val MAX_NAME_CHARS = 500

    /** Descriptions, notes and message bodies. */
    const val MAX_TEXT_CHARS = 64_000

    /** The `<name>` of a GPX track or route. */
    const val MAX_GPX_NAME_CHARS = 200

    /** Largest `photosJson` that an import keeps. A longer value becomes "[]". */
    const val MAX_PHOTOS_JSON_CHARS = 256_000

    /** Ids, foreign keys and time stamps (ISO text). */
    const val MAX_ID_CHARS = 200

    /** Largest JSON list or object column (ids, equipment, fields, answers)
     * that an import keeps. A longer value becomes its empty value. */
    const val MAX_JSON_COLUMN_CHARS = 64_000

    /** Largest total size (UTF-8 bytes) of the text columns of one imported
     * row. The SQLite CursorWindow is 2 MB; a larger row is skipped. */
    const val MAX_ROW_BYTES = 1_500_000

    /** [s] cut to at most [max] chars. The cut does not split a surrogate pair. */
    fun cap(s: String, max: Int): String {
        if (s.length <= max) return s
        val end = if (max > 0 && Character.isHighSurrogate(s[max - 1])) max - 1 else max
        return s.substring(0, end)
    }

    /** [json], or "[]" when it is longer than [MAX_PHOTOS_JSON_CHARS]. */
    fun capPhotosJson(json: String): String = if (json.length > MAX_PHOTOS_JSON_CHARS) "[]" else json

    /** [json], or [empty] when it is null, empty or longer than
     * [MAX_JSON_COLUMN_CHARS]. The value is not cut, so it still parses. */
    fun capJsonColumn(json: String?, empty: String): String =
        if (json.isNullOrEmpty() || json.length > MAX_JSON_COLUMN_CHARS) empty else json

    /** The total UTF-8 size in bytes of [s] (null counts as 0). */
    fun utf8Bytes(vararg s: String?): Long {
        var total = 0L
        for (v in s) {
            if (v == null) continue
            var i = 0
            while (i < v.length) {
                val c = v[i]
                total += when {
                    c.code < 0x80 -> 1
                    c.code < 0x800 -> 2
                    Character.isHighSurrogate(c) && i + 1 < v.length && Character.isLowSurrogate(v[i + 1]) -> { i++; 4 }
                    else -> 3
                }
                i++
            }
        }
        return total
    }

    /** True when the text columns [s] of one row fit in [MAX_ROW_BYTES]. */
    fun fitsRow(vararg s: String?): Boolean = utf8Bytes(*s) <= MAX_ROW_BYTES
}
