package com.asnidev.trailkeeperoffgrid.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class JobTypeRulesTest {
    private val others = listOf("Brushcutting", "General trail work")

    private fun check(
        label: String = "Mowing",
        unit: String = "km",
        crew: Int = 2,
        rate: Double? = null,
    ) = JobTypeRules.check(label, unit, crew, rate, others)

    @Test fun validInput() { assertNull(check()); assertNull(check(rate = 10_000.0)) }

    @Test fun labelLength() {
        assertNotNull(check(label = "   "))
        assertNull(check(label = "a".repeat(80)))
        assertNotNull(check(label = "a".repeat(81)))
    }

    @Test fun labelUniqueIgnoringCase() {
        assertNotNull(check(label = " brushcutting "))
        assertNull(check(label = "Brushcutting 2"))
    }

    @Test fun unit() {
        for (u in JobTypeRules.UNITS) assertNull(check(unit = u))
        assertNotNull(check(unit = "miles"))
    }

    @Test fun crew() {
        assertNotNull(check(crew = 0))
        assertNull(check(crew = 50))
        assertNotNull(check(crew = 51))
    }

    @Test fun rate() {
        assertNotNull(check(rate = 0.0))
        assertNotNull(check(rate = -1.0))
        assertNotNull(check(rate = 10_000.1))
        assertNotNull(check(rate = Double.NaN))
    }

    @Test fun slugAndColor() {
        assertEquals("tread_repair_2", JobTypeRules.slug("  Tread repair #2 "))
        assertEquals(JobTypeRules.PALETTE[0], JobTypeRules.colorFor(JobTypeRules.PALETTE.size))
    }

    @Test fun cleanLabelRemovesControlAndBidi() {
        assertEquals("ab", JobTypeRules.cleanLabel("a\u202Eb\u0007"))
        assertEquals("x", JobTypeRules.cleanLabel("  x\u2066 "))
        assertEquals(80, JobTypeRules.cleanLabel("a".repeat(200)).length)
        assertEquals("", JobTypeRules.cleanLabel(null))
    }
}
