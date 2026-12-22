package com.asnidev.trailkeeperoffgrid.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkDerivedTest {
    @Test
    fun personHoursRateAndDelta() {
        val (ph, rate, vs) = workDerived(7200, 3, 4.0, 20.0)
        assertEquals(6.0, ph, 1e-9)
        assertEquals(30.0, rate!!, 1e-9)
        assertEquals(10.0, vs!!, 1e-9)
    }

    @Test
    fun zeroQuantityGivesNoRate() {
        val (ph, rate, vs) = workDerived(3600, 2, 0.0, 20.0)
        assertEquals(2.0, ph, 1e-9)
        assertNull(rate)
        assertNull(vs)
    }

    @Test
    fun noExpectedRateGivesNoDelta() {
        val (_, rate, vs) = workDerived(600, 1, 5.0, null)
        assertEquals(2.0, rate!!, 1e-9)
        assertNull(vs)
    }
}
