package com.asnidev.trailkeeperoffgrid.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineEstimateTest {
    private fun required(w: Double, s: Double, e: Double, n: Double) =
        OfflineEstimate.estimate(w, s, e, n).resources.toDouble()

    @Test
    fun matchesRealLatviaCount() {
        val r = required(21.06, 55.62, 28.18, 57.97)
        assertEquals(85817.0, r, 85817 * 0.03)
    }

    @Test
    fun matchesRealRigaCount() {
        val r = required(23.6, 56.7, 26.4, 57.9)
        assertEquals(18016.0, r, 18016 * 0.03)
    }

    @Test
    fun hugeAreaIsTooLarge() {
        assertTrue(OfflineEstimate.estimate(5.9, 47.3, 15.0, 55.0).tooLarge)
        assertFalse(OfflineEstimate.estimate(23.6, 56.7, 26.4, 57.9).tooLarge)
    }

    @Test
    fun latviaSizeMatchesRealDownload() {
        // The complete Latvia region on the emulator was 321.9 MB.
        val bytes = OfflineEstimate.estimate(21.06, 55.62, 28.18, 57.97).bytes.toDouble()
        assertEquals(321_900_000.0, bytes, 321_900_000 * 0.05)
    }

    @Test
    fun totalStaysFixedUntilPassed() {
        assertEquals(300L, OfflineEstimate.displayTotal(10, 300L))
        assertEquals(300L, OfflineEstimate.displayTotal(300, 300L))
        assertEquals(null, OfflineEstimate.displayTotal(301, 300L))
        assertEquals(null, OfflineEstimate.displayTotal(0, null))
    }

    @Test
    fun formats() {
        assertEquals("≈ 850 MB", OfflineEstimate.formatApprox(850_000_000))
        assertEquals("≈ 1.2 GB", OfflineEstimate.formatApprox(1_200_000_000))
        assertEquals("78 MB", OfflineEstimate.formatSize(77_700_000))
    }

    private val riga = doubleArrayOf(23.6, 56.7, 26.4, 57.9)
    private val madrid = doubleArrayOf(-4.0, 40.0, -3.0, 41.0)

    @Test
    fun unionOfOneBoxEqualsEstimate() {
        val e = OfflineEstimate.estimate(riga[0], riga[1], riga[2], riga[3])
        assertEquals(e, OfflineEstimate.estimateUnion(listOf(riga)))
    }

    @Test
    fun sameBoxTwiceCountsOnce() {
        assertEquals(
            OfflineEstimate.estimateUnion(listOf(riga)),
            OfflineEstimate.estimateUnion(listOf(riga, riga.copyOf())),
        )
    }

    @Test
    fun emptyUnionIsZero() {
        assertEquals(OfflineEstimate.Estimate(0, 0, 0), OfflineEstimate.estimateUnion(emptyList<DoubleArray>()))
    }

    @Test
    fun disjointBoxesSumMinusFixed() {
        val a = OfflineEstimate.estimateUnion(listOf(riga))
        val b = OfflineEstimate.estimateUnion(listOf(madrid))
        val u = OfflineEstimate.estimateUnion(listOf(riga, madrid))
        assertEquals(a.tiles + b.tiles, u.tiles)
        assertEquals(a.resources + b.resources - OfflineEstimate.FIXED_RESOURCES, u.resources)
        assertEquals((a.bytes + b.bytes - OfflineEstimate.FIXED_BYTES).toDouble(), u.bytes.toDouble(), 2.0)
    }

    @Test
    fun overlappingBoxesCountSharedTilesOnce() {
        val left = doubleArrayOf(23.6, 56.7, 25.0, 57.9)
        val right = doubleArrayOf(24.5, 56.7, 26.4, 57.9)
        val u = OfflineEstimate.estimateUnion(listOf(left, right))
        val sum = OfflineEstimate.estimateUnion(listOf(left)).tiles + OfflineEstimate.estimateUnion(listOf(right)).tiles
        assertTrue(u.tiles < sum)
        assertTrue(u.tiles >= OfflineEstimate.estimateUnion(listOf(riga)).tiles)
    }

    @Test
    fun germanyLeavesUnionIsAboutOneGigabyte() {
        val file = java.io.File("src/main/assets/offline_regions.json")
        assertTrue(file.exists())
        val root = com.google.gson.JsonParser.parseString(file.readText()).asJsonObject
        val countries = OfflineMaps.parsePresets(root.getAsJsonArray("countries"), "")
        val de = countries.first { it.name == "Germany" }
        val leaves = OfflineMaps.leavesOf(listOf(de))
        assertTrue(leaves.size > 1)
        val bytes = OfflineEstimate.estimateUnion(leaves).bytes
        assertTrue("Germany union $bytes", bytes in 700_000_000L..1_100_000_000L)
        val sum = leaves.sumOf { it.estimate.bytes }
        assertTrue(bytes < sum)
    }
}
