package com.asnidev.trailkeeperoffgrid.ui.map

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GeometryFocusTest {
    @Test
    fun pointIsItself() {
        assertEquals(56.95 to 24.1, geometryFocusPoint("""{"type":"Point","coordinates":[24.1,56.95]}"""))
    }

    @Test
    fun lineStringUsesMiddleVertex() {
        val json = """{"type":"LineString","coordinates":[[24.0,56.0],[24.1,56.1],[24.2,56.2]]}"""
        assertEquals(56.1 to 24.1, geometryFocusPoint(json))
    }

    @Test
    fun multiLineStringUsesFirstPart() {
        val json = """{"type":"MultiLineString","coordinates":[[[1.0,2.0],[3.0,4.0],[5.0,6.0]],[[9.0,9.0]]]}"""
        assertEquals(4.0 to 3.0, geometryFocusPoint(json))
    }

    @Test
    fun polygonUsesOuterRing() {
        val json = """{"type":"Polygon","coordinates":[[[0.0,0.0],[2.0,0.0],[2.0,2.0],[0.0,0.0]]]}"""
        assertEquals(2.0 to 2.0, geometryFocusPoint(json))
    }

    @Test
    fun invalidGivesNull() {
        assertNull(geometryFocusPoint(null))
        assertNull(geometryFocusPoint(""))
        assertNull(geometryFocusPoint("not json"))
        assertNull(geometryFocusPoint("""{"type":"LineString","coordinates":[]}"""))
        assertNull(geometryFocusPoint("""{"type":"GeometryCollection","geometries":[]}"""))
    }

    @Test
    fun outOfRangeLatLonGivesNull() {
        assertNull(geometryFocusPoint("""{"type":"Point","coordinates":[24.1,91.0]}"""))
        assertNull(geometryFocusPoint("""{"type":"Point","coordinates":[181.0,10.0]}"""))
        assertNull(geometryFocusPoint("""{"type":"LineString","coordinates":[[0,0],[0,95],[0,0]]}"""))
    }
}
