package com.asnidev.trailkeeperoffgrid.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GeoTest {

    @Test
    fun `isValidLatLon accepts the full range`() {
        assertTrue(Geo.isValidLatLon(0.0, 0.0))
        assertTrue(Geo.isValidLatLon(90.0, 180.0))
        assertTrue(Geo.isValidLatLon(-90.0, -180.0))
        assertTrue(Geo.isValidLatLon(56.95, 24.1))
    }

    @Test
    fun `isValidLatLon rejects out of range and non-finite values`() {
        assertFalse(Geo.isValidLatLon(91.0, 0.0))
        assertFalse(Geo.isValidLatLon(-90.01, 0.0))
        assertFalse(Geo.isValidLatLon(0.0, 180.5))
        assertFalse(Geo.isValidLatLon(0.0, -181.0))
        assertFalse(Geo.isValidLatLon(Double.NaN, 0.0))
        assertFalse(Geo.isValidLatLon(0.0, Double.NaN))
        assertFalse(Geo.isValidLatLon(Double.POSITIVE_INFINITY, 0.0))
        assertFalse(Geo.isValidLatLon(0.0, Double.NEGATIVE_INFINITY))
    }

    @Test
    fun `checkedGeometry keeps valid Point, LineString and MultiLineString`() {
        assertNotNull(Geo.checkedGeometry("""{"type":"Point","coordinates":[24.1,56.95]}"""))
        assertNotNull(Geo.checkedGeometry("""{"type":"LineString","coordinates":[[24.1,56.95],[24.2,56.96,120]]}"""))
        assertNotNull(
            Geo.checkedGeometry(
                """{"type":"MultiLineString","coordinates":[[[24.1,56.95],[24.2,56.96]],[[1,2],[3,4]]]}""",
            ),
        )
    }

    @Test
    fun `checkedGeometry keeps only type and coordinates`() {
        val out = Geo.checkedGeometry("""{"type":"Point","coordinates":[24.1,56.95],"x":{"y":1}}""")
        assertEquals("""{"type":"Point","coordinates":[24.1,56.95]}""", out)
    }

    @Test
    fun `checkedGeometry rebuilds positions from numbers only`() {
        // Extra elements after the elevation are dropped.
        assertEquals(
            """{"type":"LineString","coordinates":[[24.1,56.95,120.0],[24.2,56.96]]}""",
            Geo.checkedGeometry(
                """{"type":"LineString","coordinates":[[24.1,56.95,120,{"x":"\u2028"},"y"],[24.2,56.96]]}""",
            ),
        )
        // A non-number elevation is dropped; the position stays.
        assertEquals(
            """{"type":"Point","coordinates":[24.1,56.95]}""",
            Geo.checkedGeometry("""{"type":"Point","coordinates":[24.1,56.95,"high"]}"""),
        )
        assertEquals(
            """{"type":"MultiLineString","coordinates":[[[1.0,2.0],[3.0,4.0,5.5]]]}""",
            Geo.checkedGeometry("""{"type":"MultiLineString","coordinates":[[[1,2,null],[3,4,5.5,[9]]]]}"""),
        )
    }

    @Test
    fun `checkedGeometry output is ASCII`() {
        val out = Geo.checkedGeometry("""{"type":"Point","coordinates":[24.1,56.95,1,"\u00e9\u2028"],"n":"\u00e9"}""")!!
        assertTrue(out.all { it.code < 0x80 })
    }

    @Test
    fun `checkedGeometry drops bad JSON and bad coordinates`() {
        assertNull(Geo.checkedGeometry(null))
        assertNull(Geo.checkedGeometry(""))
        assertNull(Geo.checkedGeometry("not json"))
        assertNull(Geo.checkedGeometry("[1,2]"))
        assertNull(Geo.checkedGeometry("""{"type":"Point"}"""))
        assertNull(Geo.checkedGeometry("""{"type":"Point","coordinates":[24.1]}"""))
        assertNull(Geo.checkedGeometry("""{"type":"Point","coordinates":[24.1,91]}"""))
        assertNull(Geo.checkedGeometry("""{"type":"Point","coordinates":[200,10]}"""))
        assertNull(Geo.checkedGeometry("""{"type":"Point","coordinates":["24.1","56.9"]}"""))
        assertNull(Geo.checkedGeometry("""{"type":"Point","coordinates":[null,56.9]}"""))
        assertNull(Geo.checkedGeometry("""{"type":"LineString","coordinates":[[24.1,56.95]]}"""))
        assertNull(Geo.checkedGeometry("""{"type":"LineString","coordinates":[[24.1,56.95],[24.2,"x"]]}"""))
        assertNull(Geo.checkedGeometry("""{"type":"MultiLineString","coordinates":[]}"""))
        assertNull(Geo.checkedGeometry("""{"type":"MultiLineString","coordinates":[[[1,2]]]}"""))
    }

    @Test
    fun `checkedGeometry drops a wrong type`() {
        assertNull(Geo.checkedGeometry("""{"type":"Polygon","coordinates":[[[1,2],[3,4],[5,6],[1,2]]]}"""))
        assertNull(Geo.checkedGeometry("""{"type":{"a":1},"coordinates":[1,2]}"""))
        assertNull(Geo.checkedGeometry("""{"type":null,"coordinates":[1,2]}"""))
        assertNull(Geo.checkedGeometry("""{"type":5,"coordinates":[1,2]}"""))
    }

    @Test
    fun `checkedGeometry drops a geometry that is too long`() {
        val pts = Geo.decimate((0 until 60_000).map { 56.0 + it * 1e-6 to 24.0 + it * 1e-6 }, max = 60_000)
        val json = Geo.lineStringJson(pts)
        assertTrue(json.length > Geo.MAX_GEOMETRY_CHARS)
        assertNull(Geo.checkedGeometry(json))
    }

    @Test
    fun `decimate keeps a short list unchanged`() {
        val pts = (0 until 100).toList()
        assertEquals(pts, Geo.decimate(pts, max = 100))
        assertEquals(emptyList<Int>(), Geo.decimate(emptyList<Int>()))
    }

    @Test
    fun `decimate keeps first and last and stays within the limit`() {
        for (n in listOf(20_001, 36_000, 50_000, 1_000_003)) {
            val pts = (0 until n).toList()
            val out = Geo.decimate(pts)
            assertTrue("n=$n size=${out.size}", out.size <= Geo.MAX_LINE_POINTS)
            assertTrue(out.size >= Geo.MAX_LINE_POINTS / 2)
            assertEquals(0, out.first())
            assertEquals(n - 1, out.last())
            assertEquals(out.sorted(), out)
            assertEquals(out.size, out.toSet().size)
        }
        val small = Geo.decimate((0 until 11).toList(), max = 4)
        assertEquals(listOf(0, 4, 8, 10), small)
    }

    @Test
    fun `lineLatLon skips bad points and never throws`() {
        val json = """{"type":"LineString","coordinates":[[24.1,56.95],["x",1],[1,95],[null,1],{},[24.2,56.96]]}"""
        assertEquals(listOf(56.95 to 24.1, 56.96 to 24.2), Geo.lineLatLon(json))
        assertEquals(emptyList<Pair<Double, Double>>(), Geo.lineLatLon("""{"type":[1],"coordinates":[]}"""))
        assertEquals(emptyList<Pair<Double, Double>>(), Geo.lineLatLon("[]"))
    }

    @Test
    fun `hasDoctype finds a DOCTYPE in any case`() {
        assertTrue(Gpx.hasDoctype("""<?xml version="1.0"?><!DOCTYPE gpx [<!ENTITY a "b">]><gpx/>"""))
        assertTrue(Gpx.hasDoctype("<!doctype gpx><gpx/>"))
        assertFalse(Gpx.hasDoctype("""<?xml version="1.0"?><gpx version="1.1"></gpx>"""))
    }
}
