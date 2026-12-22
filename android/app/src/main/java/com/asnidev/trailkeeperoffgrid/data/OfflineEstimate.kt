package com.asnidev.trailkeeperoffgrid.data

import java.util.Locale
import kotlin.math.PI
import kotlin.math.asinh
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.tan

/**
 * Size estimate for an offline map download. Pure Kotlin, no Android
 * classes, so it runs in JVM unit tests. The app never fetches anything
 * to estimate; the numbers below were measured once on the dev machine
 * (2026-12-22, OpenFreeMap "liberty" style, planet 20261220).
 *
 * Tile count. The style has one vector source (`openmaptiles`, TileJSON
 * maxzoom 14, no tileSize so MapLibre uses 512) and one raster source
 * (`ne2_shaded`, tileSize 256, maxzoom 6). MapLibre counts the tiles of
 * the bbox with the standard slippy-tile formula (floor/ceil of the
 * projected corners) for every zoom MIN..MAX, plus the raster tiles of
 * zoom MIN..6. On top of that come [FIXED_RESOURCES] fixed resources
 * (style, TileJSON, 4 sprite files, 3 font stacks x 128 glyph ranges).
 * This reproduces the real `requiredResourceCount` of the emulator:
 * Latvia [21.06,55.62,28.18,57.97] 85818 vs 85817, Riga/Vidzeme
 * [23.6,56.7,26.4,57.9] 18014 vs 18016.
 *
 * Bytes. Stored size is the gzip size of each resource.
 * - Glyph ranges: 20 sampled ranges of "Noto Sans Regular", mean 69 KB
 *   (many ranges are 230 bytes, CJK ranges reach 150 KB); 384 ranges
 *   plus the sprites (0.22 MB) give about [FIXED_BYTES] = 25 MB.
 * - Vector tiles: about 205 random tiles by zoom. Mean bytes per tile:
 *   z4 234 KB, z6 105 KB, z8 83 KB, z10 33 KB, z11 21 KB, z12 7.6 KB,
 *   z13 3.1 KB, z14 1.9 KB in Latvia; Berlin z13 44 KB, z14 91 KB;
 *   the Germany bbox z14 20 KB (z12-14 mean 19.4 KB over the whole
 *   zoom pyramid). Weighted by tile count per zoom, Latvia and
 *   Riga/Vidzeme give 2.9 and 2.8 KB per tile, Germany 19 KB. Rural
 *   and sea areas are small, dense cities are big.
 * - Model: tile count per zoom x the Latvia mean of that zoom
 *   ([VECTOR_BYTES_BY_ZOOM], gaps interpolated), x [CALIBRATION], plus
 *   [RASTER_BYTES] per raster tile and [FIXED_BYTES]. One size per tile
 *   is wrong: a z4 tile is ~100x a z14 tile.
 * - Calibration: the complete Latvia region on the emulator is 321.9 MB;
 *   the uncalibrated model gives 269 MB, so [CALIBRATION] = 1.2.
 * - Dense countries (Germany: z14 ~10x Latvia) come out too low; the UI
 *   then drops the total once the download passes it ([displayTotal]).
 *
 * The total stays fixed during a download: extrapolating from the
 * finished resources does not work, because the large low-zoom tiles
 * load first and the projection then drops all the time.
 */
object OfflineEstimate {
    const val MIN_ZOOM = 4
    const val MAX_ZOOM = 14
    const val RASTER_MAX_ZOOM = 6
    const val TILE_LIMIT = 200_000L

    const val FIXED_RESOURCES = 393L
    const val FIXED_BYTES = 25_000_000L

    /** Mean gzip bytes of one vector tile per zoom (Latvia samples). */
    private val VECTOR_BYTES_BY_ZOOM = mapOf(
        4 to 234_000L, 5 to 157_000L, 6 to 105_000L, 7 to 93_000L, 8 to 83_000L,
        9 to 52_000L, 10 to 33_000L, 11 to 21_000L, 12 to 7_600L, 13 to 3_100L, 14 to 1_900L,
    )
    const val CALIBRATION = 1.2
    const val RASTER_BYTES = 25_000L

    /** Mean bytes per resource of the complete Latvia region (321.9 MB / 85817). */
    const val BYTES_PER_RESOURCE = 3_750L

    data class Estimate(val tiles: Long, val resources: Long, val bytes: Long) {
        val tooLarge: Boolean get() = tiles > TILE_LIMIT
    }

    /** Inclusive tile ranges [x1, x2, y1, y2] of a bbox at one zoom, or null when empty. */
    private fun tileRange(west: Double, south: Double, east: Double, north: Double, zoom: Int): LongArray? {
        val n = 2.0.pow(zoom)
        fun x(lon: Double) = (lon + 180.0) / 360.0 * n
        fun y(lat: Double): Double {
            val l = lat.coerceIn(-85.0511, 85.0511)
            return (1.0 - asinh(tan(Math.toRadians(l))) / PI) / 2.0 * n
        }
        val x1 = floor(x(west)).coerceIn(0.0, n - 1)
        val x2 = (ceil(x(east)) - 1).coerceIn(0.0, n - 1)
        val y1 = floor(y(north)).coerceIn(0.0, n - 1)
        val y2 = (ceil(y(south)) - 1).coerceIn(0.0, n - 1)
        if (x2 < x1 || y2 < y1) return null
        return longArrayOf(x1.toLong(), x2.toLong(), y1.toLong(), y2.toLong())
    }

    /** Tiles of the bbox at one zoom (standard slippy-tile formula). */
    fun tileCount(west: Double, south: Double, east: Double, north: Double, zoom: Int): Long {
        val r = tileRange(west, south, east, north, zoom) ?: return 0L
        return (r[1] - r[0] + 1) * (r[3] - r[2] + 1)
    }

    /** Exact number of cells in the union of inclusive rectangles [x1, x2, y1, y2]. */
    private fun unionCells(rects: List<LongArray>): Long {
        if (rects.isEmpty()) return 0L
        val xs = rects.flatMap { listOf(it[0], it[1] + 1) }.distinct().sorted()
        var total = 0L
        for (i in 0 until xs.size - 1) {
            val xa = xs[i]
            val width = xs[i + 1] - xa
            val ys = rects.filter { it[0] <= xa && it[1] >= xs[i + 1] - 1 }
                .map { longArrayOf(it[2], it[3] + 1) }
                .sortedBy { it[0] }
            var covered = 0L
            var curEnd = Long.MIN_VALUE
            var curStart = 0L
            for (iv in ys) {
                if (curEnd == Long.MIN_VALUE) { curStart = iv[0]; curEnd = iv[1] }
                else if (iv[0] <= curEnd) { if (iv[1] > curEnd) curEnd = iv[1] }
                else { covered += curEnd - curStart; curStart = iv[0]; curEnd = iv[1] }
            }
            if (curEnd != Long.MIN_VALUE) covered += curEnd - curStart
            total += width * covered
        }
        return total
    }

    /**
     * Estimate for several boxes (each [west, south, east, north]) as one
     * download: shared tiles count once, and so do the fixed resources.
     * One box gives the same result as [estimate].
     */
    fun estimateUnion(boxes: List<DoubleArray>): Estimate {
        if (boxes.isEmpty()) return Estimate(0, 0, 0)
        var tiles = 0L
        var vector = 0.0
        var raster = 0L
        for (z in MIN_ZOOM..MAX_ZOOM) {
            val c = unionCells(boxes.mapNotNull { tileRange(it[0], it[1], it[2], it[3], z) })
            tiles += c
            vector += c * (VECTOR_BYTES_BY_ZOOM[z] ?: 0L) * CALIBRATION
            if (z <= RASTER_MAX_ZOOM) { tiles += c; raster += c * RASTER_BYTES }
        }
        return Estimate(tiles, tiles + FIXED_RESOURCES, FIXED_BYTES + vector.toLong() + raster)
    }

    @JvmName("estimateUnionOfPresets")
    fun estimateUnion(presets: List<OfflineMaps.Preset>): Estimate =
        estimateUnion(presets.map { doubleArrayOf(it.west, it.south, it.east, it.north) })

    /** Vector tiles z[MIN_ZOOM]..z[MAX_ZOOM] plus raster tiles up to [RASTER_MAX_ZOOM]. */
    fun tiles(west: Double, south: Double, east: Double, north: Double): Long {
        var sum = 0L
        for (z in MIN_ZOOM..MAX_ZOOM) {
            sum += tileCount(west, south, east, north, z)
            if (z <= RASTER_MAX_ZOOM) sum += tileCount(west, south, east, north, z)
        }
        return sum
    }

    fun estimate(west: Double, south: Double, east: Double, north: Double): Estimate {
        val t = tiles(west, south, east, north)
        var vector = 0.0
        var raster = 0L
        for (z in MIN_ZOOM..MAX_ZOOM) {
            val c = tileCount(west, south, east, north, z)
            vector += c * (VECTOR_BYTES_BY_ZOOM[z] ?: 0L) * CALIBRATION
            if (z <= RASTER_MAX_ZOOM) raster += c * RASTER_BYTES
        }
        return Estimate(t, t + FIXED_RESOURCES, FIXED_BYTES + vector.toLong() + raster)
    }

    /** Guess from a known required-resource count, when the area is unknown. */
    fun bytesForResources(required: Long): Long = required * BYTES_PER_RESOURCE

    /**
     * The total shown during a download: the fixed [estimate], so the number
     * does not jump. Null (show no total) once [bytes] is past it.
     */
    fun displayTotal(bytes: Long, estimate: Long?): Long? =
        estimate?.takeIf { bytes <= it }

    /** "≈ 850 MB" under 1 GB, "≈ 1.2 GB" above. */
    fun formatApprox(bytes: Long): String = "≈ " + formatSize(bytes)

    fun formatSize(bytes: Long): String {
        val mb = bytes / 1_000_000.0
        return if (mb < 1000.0) {
            if (mb < 10.0) String.format(Locale.ROOT, "%.1f MB", mb)
            else String.format(Locale.ROOT, "%d MB", Math.round(mb))
        } else {
            String.format(Locale.ROOT, "%.1f GB", mb / 1000.0)
        }
    }
}
