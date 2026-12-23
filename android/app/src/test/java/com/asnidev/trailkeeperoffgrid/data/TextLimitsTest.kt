package com.asnidev.trailkeeperoffgrid.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TextLimitsTest {

    @Test
    fun `cap keeps short text and cuts long text`() {
        assertEquals("abc", TextLimits.cap("abc", 5))
        assertEquals("abcde", TextLimits.cap("abcdefg", 5))
        assertEquals("", TextLimits.cap("abc", 0))
    }

    @Test
    fun `cap does not split a surrogate pair`() {
        val s = "ab\uD83D\uDE00c" // "ab", one emoji (2 chars), "c"
        assertEquals("ab", TextLimits.cap(s, 3))
        assertEquals("ab\uD83D\uDE00", TextLimits.cap(s, 4))
    }

    @Test
    fun `a too long photosJson becomes an empty list`() {
        assertEquals("[]", TextLimits.capPhotosJson("[" + "x".repeat(TextLimits.MAX_PHOTOS_JSON_CHARS) + "]"))
        assertEquals("[1]", TextLimits.capPhotosJson("[1]"))
    }

    @Test
    fun `a too long JSON column becomes its empty value`() {
        assertEquals("[]", TextLimits.capJsonColumn("[" + "1,".repeat(TextLimits.MAX_JSON_COLUMN_CHARS) + "1]", "[]"))
        assertEquals("{}", TextLimits.capJsonColumn(null, "{}"))
        assertEquals("{}", TextLimits.capJsonColumn("", "{}"))
        assertEquals("[\"a\"]", TextLimits.capJsonColumn("[\"a\"]", "[]"))
    }

    @Test
    fun `utf8Bytes counts UTF-8 bytes`() {
        assertEquals(0L, TextLimits.utf8Bytes())
        assertEquals(0L, TextLimits.utf8Bytes(null, ""))
        assertEquals(3L, TextLimits.utf8Bytes("abc"))
        assertEquals(2L, TextLimits.utf8Bytes("\u00e9"))
        assertEquals(3L, TextLimits.utf8Bytes("\u2028"))
        assertEquals(4L, TextLimits.utf8Bytes("\uD83D\uDE00"))
        assertEquals(3L, TextLimits.utf8Bytes("\uD83D")) // lone surrogate
        assertEquals("a\u00e9\u2028\uD83D\uDE00".toByteArray(Charsets.UTF_8).size.toLong(),
            TextLimits.utf8Bytes("a", "\u00e9", "\u2028\uD83D\uDE00"))
    }

    @Test
    fun `fitsRow checks the total size`() {
        val half = "x".repeat(TextLimits.MAX_ROW_BYTES / 2)
        assertEquals(true, TextLimits.fitsRow(half, half))
        assertEquals(false, TextLimits.fitsRow(half, half, "x"))
        assertEquals(false, TextLimits.fitsRow("\u2028".repeat(TextLimits.MAX_ROW_BYTES / 3 + 1)))
    }
}
