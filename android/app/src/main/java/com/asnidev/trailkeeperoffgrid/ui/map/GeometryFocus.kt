package com.asnidev.trailkeeperoffgrid.ui.map

import com.google.gson.JsonArray
import com.google.gson.JsonParser

/**
 * The point (lat, lon) that "Show on map" centres on for a GeoJSON geometry:
 * a Point itself, the middle vertex of a LineString (trails, recorded
 * routes), or the middle vertex of the first part of a Multi* or Polygon.
 * Null when the JSON has no usable coordinate.
 */
fun geometryFocusPoint(json: String?): Pair<Double, Double>? {
    if (json.isNullOrBlank()) return null
    return runCatching {
        var c: JsonArray = JsonParser.parseString(json).asJsonObject.getAsJsonArray("coordinates")
            ?: return null
        // Go down the nesting until c is one position [lon, lat, ...].
        while (c.size() > 0 && c[0].isJsonArray) {
            val first = c[0].asJsonArray
            c = if (first.size() > 0 && first[0].isJsonArray) first else c[c.size() / 2].asJsonArray
        }
        val lon = c[0].asDouble
        val lat = c[1].asDouble
        if (lat.isFinite() && lon.isFinite()) lat to lon else null
    }.getOrNull()
}
