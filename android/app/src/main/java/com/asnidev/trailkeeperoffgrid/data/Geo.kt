package com.asnidev.trailkeeperoffgrid.data

import com.asnidev.trailkeeperoffgrid.data.local.TrailEntity
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.google.gson.JsonPrimitive
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * On-device replacements for the geometry the FastAPI backend used to compute
 * with PostGIS: line length (`ST_Length`), polygon area (`ST_Area`) and
 * nearest-trail attach (`ST_Distance` / `ST_DWithin`). Everything works on
 * WGS-84 lat/lon; distances are metres.
 */
object Geo {
    private const val EARTH_R = 6_371_000.0

    /** Great-circle distance between two points, in metres. */
    fun haversineM(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a =
            sin(dLat / 2) * sin(dLat / 2) +
                cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
                sin(dLon / 2) * sin(dLon / 2)
        return EARTH_R * 2 * atan2(sqrt(a), sqrt(1 - a))
    }

    /** Great-circle initial bearing from point 1 to point 2, degrees
     * clockwise from true north, in [0, 360). Spherical approximation —
     * same model as [haversineM] — which is within a fraction of a degree
     * of the WGS-84 ellipsoidal value at track-back distances (checked
     * against `pyproj.Geod` before porting). */
    fun bearingDeg(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLon = Math.toRadians(lon2 - lon1)
        val y = sin(dLon) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLon)
        val theta = atan2(y, x)
        return (Math.toDegrees(theta) + 360) % 360
    }

    private val COMPASS_POINTS = listOf(
        "N", "NNE", "NE", "ENE", "E", "ESE", "SE", "SSE",
        "S", "SSW", "SW", "WSW", "W", "WNW", "NW", "NNW",
    )

    /** 16-point compass label for a bearing in degrees. */
    fun cardinal(bearingDeg: Double): String {
        val idx = (((bearingDeg % 360) + 360) % 360 / 22.5 + 0.5).toInt() % 16
        return COMPASS_POINTS[idx]
    }

    /** Length of a polyline given as [lat,lon] pairs, in metres. */
    fun lineLengthM(points: List<Pair<Double, Double>>): Double {
        var m = 0.0
        for (i in 1 until points.size) {
            val (la1, lo1) = points[i - 1]
            val (la2, lo2) = points[i]
            m += haversineM(la1, lo1, la2, lo2)
        }
        return m
    }

    /** Area of a polygon given as [lat,lon] pairs (ring auto-closed), m².
     * Shoelace on a local equirectangular projection about the centroid. */
    fun polygonAreaM2(points: List<Pair<Double, Double>>): Double {
        if (points.size < 3) return 0.0
        val lat0 = points.sumOf { it.first } / points.size
        val mPerDegLat = 111_320.0
        val mPerDegLon = 111_320.0 * cos(Math.toRadians(lat0))
        val xy = points.map { (la, lo) -> lo * mPerDegLon to la * mPerDegLat }
        var s = 0.0
        for (i in xy.indices) {
            val (x1, y1) = xy[i]
            val (x2, y2) = xy[(i + 1) % xy.size]
            s += x1 * y2 - x2 * y1
        }
        return abs(s) / 2.0
    }

    /** True for a finite latitude in -90..90 and a finite longitude in -180..180. */
    fun isValidLatLon(lat: Double, lon: Double): Boolean =
        lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0

    /** Largest `geometryJson` (in characters) that an import keeps. A larger
     * row comes near the 2 MB SQLite CursorWindow limit and crashes Room. */
    const val MAX_GEOMETRY_CHARS = 1_000_000

    /** Most points in a LineString that the app stores in a row. */
    const val MAX_LINE_POINTS = 20_000

    /**
     * Checks an imported GeoJSON geometry. Returns a clean copy for a valid
     * Point, LineString or MultiLineString with valid coordinates. The copy
     * has only `type` and `coordinates`, and each position is rebuilt from
     * numbers only: lon, lat and an optional finite elevation (other elements
     * are dropped). The output is pure ASCII. Returns null for anything else:
     * bad JSON, an other type, a bad coordinate, or an input or output longer
     * than [MAX_GEOMETRY_CHARS].
     */
    fun checkedGeometry(geometryJson: String?): String? {
        if (geometryJson == null || geometryJson.length > MAX_GEOMETRY_CHARS) return null
        return runCatching {
            val geom = JsonParser.parseString(geometryJson) as? JsonObject ?: return null
            val type = (geom.get("type") as? JsonPrimitive)?.takeIf { it.isString }?.asString ?: return null
            val coords = geom.get("coordinates") as? JsonArray ?: return null
            val clean: JsonArray = when (type) {
                "Point" -> cleanPosition(coords)
                "LineString" -> cleanLine(coords)
                "MultiLineString" -> if (coords.size() > 0) {
                    JsonArray().apply { for (l in coords) add(cleanLine(l as? JsonArray ?: return null) ?: return null) }
                } else {
                    null
                }
                else -> null
            } ?: return null
            JsonObject().apply {
                addProperty("type", type)
                add("coordinates", clean)
            }.toString().takeIf { it.length <= MAX_GEOMETRY_CHARS }
        }.getOrNull()
    }

    /** A copy of a line with at least 2 valid positions, or null. */
    private fun cleanLine(a: JsonArray): JsonArray? {
        if (a.size() < 2) return null
        return JsonArray().apply { for (p in a) add(cleanPosition(p) ?: return null) }
    }

    /** `[lon, lat]` or `[lon, lat, ele]` rebuilt from numbers, or null for a
     * bad position. A non-number or non-finite elevation is dropped. */
    private fun cleanPosition(el: JsonElement?): JsonArray? {
        val (lat, lon) = position(el) ?: return null
        val out = JsonArray()
        out.add(lon)
        out.add(lat)
        val ele = (el as JsonArray).takeIf { it.size() >= 3 }?.let { number(it[2]) }
        if (ele != null && ele.isFinite()) out.add(ele)
        return out
    }

    /** [lat, lon] of one GeoJSON position (`[lon, lat, ...]`), or null if the
     * value is not an array of numbers or the lat/lon is not valid. */
    fun position(el: JsonElement?): Pair<Double, Double>? {
        val a = el as? JsonArray ?: return null
        if (a.size() < 2) return null
        val lon = number(a[0]) ?: return null
        val lat = number(a[1]) ?: return null
        return if (isValidLatLon(lat, lon)) lat to lon else null
    }

    private fun number(el: JsonElement?): Double? {
        val p = el as? JsonPrimitive ?: return null
        if (!p.isNumber) return null
        return runCatching { p.asDouble }.getOrNull()
    }

    /**
     * At most [max] points: the first point, the last point and every n-th
     * point between them. A shorter list comes back unchanged.
     */
    fun <T> decimate(points: List<T>, max: Int = MAX_LINE_POINTS): List<T> {
        require(max >= 2) { "max must be 2 or more" }
        if (points.size <= max) return points
        val step = Math.ceil((points.size - 1).toDouble() / (max - 1)).toInt()
        val out = ArrayList<T>(max)
        var i = 0
        while (i < points.size - 1) {
            out.add(points[i])
            i += step
        }
        out.add(points.last())
        return out
    }

    /** GeoJSON Point string for a lat/lon. */
    fun pointJson(lat: Double, lon: Double): String =
        """{"type":"Point","coordinates":[$lon,$lat]}"""

    /** GeoJSON LineString from [lat,lon] pairs. */
    fun lineStringJson(points: List<Pair<Double, Double>>): String {
        val coords = points.joinToString(",") { (la, lo) -> "[$lo,$la]" }
        return """{"type":"LineString","coordinates":[$coords]}"""
    }

    /**
     * The id of the trail whose line passes within [withinM] metres of
     * ([lat],[lon]), nearest first. Mirrors the backend's 75 m task
     * auto-attach. Null when nothing is close enough.
     */
    fun nearestTrailId(
        lat: Double,
        lon: Double,
        trails: List<TrailEntity>,
        withinM: Double = 75.0,
    ): String? {
        var bestId: String? = null
        var bestDist = withinM
        for (t in trails) {
            val line = t.geometryJson?.let { parseLineLatLon(it) } ?: continue
            val d = pointToPolylineM(lat, lon, line)
            if (d < bestDist) {
                bestDist = d
                bestId = t.id
            }
        }
        return bestId
    }

    /** Minimum distance from a point to a polyline, in metres. */
    fun pointToPolylineM(lat: Double, lon: Double, line: List<Pair<Double, Double>>): Double {
        if (line.isEmpty()) return Double.MAX_VALUE
        if (line.size == 1) return haversineM(lat, lon, line[0].first, line[0].second)
        // Local equirectangular projection so we can do planar segment math.
        val lat0 = lat
        val mPerDegLat = 111_320.0
        val mPerDegLon = 111_320.0 * cos(Math.toRadians(lat0))
        fun proj(la: Double, lo: Double) = Pair((lo - lon) * mPerDegLon, (la - lat) * mPerDegLat)
        var best = Double.MAX_VALUE
        for (i in 1 until line.size) {
            val (ax, ay) = proj(line[i - 1].first, line[i - 1].second)
            val (bx, by) = proj(line[i].first, line[i].second)
            best = min(best, pointSegDist(0.0, 0.0, ax, ay, bx, by))
        }
        return best
    }

    private fun pointSegDist(
        px: Double, py: Double,
        ax: Double, ay: Double,
        bx: Double, by: Double,
    ): Double {
        val dx = bx - ax
        val dy = by - ay
        val len2 = dx * dx + dy * dy
        val t = if (len2 == 0.0) 0.0 else (((px - ax) * dx + (py - ay) * dy) / len2).coerceIn(0.0, 1.0)
        val cx = ax + t * dx
        val cy = ay + t * dy
        return sqrt((px - cx) * (px - cx) + (py - cy) * (py - cy))
    }

    /** Public: [lat,lon] pairs from a GeoJSON LineString / MultiLineString. */
    fun lineLatLon(geometryJson: String?): List<Pair<Double, Double>> =
        geometryJson?.let { parseLineLatLon(it) } ?: emptyList()

    /** Pull [lat,lon] pairs out of a GeoJSON LineString / MultiLineString string. */
    private fun parseLineLatLon(geometryJson: String): List<Pair<Double, Double>> {
        val geom = runCatching { JsonParser.parseString(geometryJson) as? JsonObject }.getOrNull()
            ?: return emptyList()
        val coords = geom.get("coordinates") as? JsonArray ?: return emptyList()
        val out = ArrayList<Pair<Double, Double>>()
        // A bad point (not a number, out of range) is skipped, never thrown.
        when ((geom.get("type") as? JsonPrimitive)?.takeIf { it.isString }?.asString) {
            "LineString" -> coords.forEach { p -> position(p)?.let(out::add) }
            "MultiLineString" -> coords.forEach { line ->
                (line as? JsonArray)?.forEach { p -> position(p)?.let(out::add) }
            }
        }
        return out
    }

    /** Convenience: bounding box of some [lat,lon] pairs, or null if empty. */
    fun bbox(points: List<Pair<Double, Double>>): DoubleArray? {
        if (points.isEmpty()) return null
        var minLa = points[0].first; var maxLa = minLa
        var minLo = points[0].second; var maxLo = minLo
        for ((la, lo) in points) {
            minLa = min(minLa, la); maxLa = max(maxLa, la)
            minLo = min(minLo, lo); maxLo = max(maxLo, lo)
        }
        return doubleArrayOf(minLa, minLo, maxLa, maxLo)
    }
}
