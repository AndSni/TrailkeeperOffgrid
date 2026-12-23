package com.asnidev.trailkeeperoffgrid.data

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.StringReader
import java.time.Instant
import java.time.LocalDateTime
import java.time.OffsetDateTime

/**
 * A tiny GPX 1.1 reader/writer. GPX is the lingua franca for handing a route
 * or a trail to another app or another phone — the interoperability layer an
 * app with no server needs. No dependency: `<trk>`/`<trkseg>`/`<trkpt>` and
 * `<rte>`/`<rtept>` only, which is all Trailkeeper Offgrid produces or needs.
 */
object Gpx {
    data class Pt(val lat: Double, val lon: Double, val ele: Double?, val time: String?)
    data class Segment(val name: String, val kind: Kind, val points: List<Pt>)

    enum class Kind { TRACK, ROUTE }

    // ---- write --------------------------------------------------------

    fun document(segments: List<Segment>, author: String): String = buildString {
        append("""<?xml version="1.0" encoding="UTF-8"?>""").append('\n')
        append(
            """<gpx version="1.1" creator="Trailkeeper Offgrid" """ +
                """xmlns="http://www.topografix.com/GPX/1/1">""",
        ).append('\n')
        append("  <metadata><author><name>").append(esc(author)).append("</name></author></metadata>\n")
        for (s in segments) {
            when (s.kind) {
                Kind.TRACK -> {
                    append("  <trk><name>").append(esc(s.name)).append("</name><trkseg>\n")
                    s.points.forEach { append(pt("trkpt", it)) }
                    append("  </trkseg></trk>\n")
                }
                Kind.ROUTE -> {
                    append("  <rte><name>").append(esc(s.name)).append("</name>\n")
                    s.points.forEach { append(pt("rtept", it)) }
                    append("  </rte>\n")
                }
            }
        }
        append("</gpx>\n")
    }

    private fun pt(tag: String, p: Pt): String = buildString {
        append("    <").append(tag).append(" lat=\"").append(p.lat).append("\" lon=\"").append(p.lon).append("\">")
        p.ele?.let { append("<ele>").append(it).append("</ele>") }
        p.time?.let { append("<time>").append(esc(it)).append("</time>") }
        append("</").append(tag).append(">\n")
    }

    private fun esc(s: String): String =
        s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    // ---- read --------------------------------------------------------

    /** A GPX file that the app refuses. [message] is for the user. */
    class RejectedException(message: String) : Exception(message)

    /** True when the document has a DOCTYPE. GPX never needs one, and a
     * DOCTYPE can declare entities that expand to a very large text. */
    fun hasDoctype(xml: String): Boolean = xml.contains("<!DOCTYPE", ignoreCase = true)

    /** The most tracks and routes that one GPX import accepts. Each one
     * becomes a database row and a sidecar file. */
    const val MAX_SEGMENTS = 500

    const val TOO_MANY_SEGMENTS_MESSAGE = "This GPX file has more than $MAX_SEGMENTS tracks or routes."

    /** The trimmed `<time>` text of a point, or null when it is blank, longer
     * than [TextLimits.MAX_ID_CHARS] or not an ISO date-time. */
    fun cleanTime(raw: String?): String? {
        val t = raw?.trim() ?: return null
        if (t.isEmpty() || t.length > TextLimits.MAX_ID_CHARS) return null
        val ok = runCatching { Instant.parse(t) }.isSuccess ||
            runCatching { OffsetDateTime.parse(t) }.isSuccess ||
            runCatching { LocalDateTime.parse(t) }.isSuccess
        return if (ok) t else null
    }

    fun parse(xml: String): List<Segment> {
        if (hasDoctype(xml)) throw RejectedException("This GPX file has a DOCTYPE. The app does not open such files.")
        val out = ArrayList<Segment>()
        val parser: XmlPullParser = Xml.newPullParser()
        parser.setInput(StringReader(xml))

        var event = parser.eventType
        var curName = ""
        var curKind: Kind? = null
        var pts = ArrayList<Pt>()
        var text = StringBuilder()
        // Null when the point has a missing, non-numeric or invalid lat/lon.
        var pendingLat: Double? = null
        var pendingLon: Double? = null
        var pendingEle: Double? = null
        var pendingTime: String? = null
        var inPt = false

        fun flush() {
            curKind?.let { k ->
                if (pts.isNotEmpty()) {
                    // Stop early: a crafted file can hold very many small segments.
                    if (out.size >= MAX_SEGMENTS) throw RejectedException(TOO_MANY_SEGMENTS_MESSAGE)
                    out.add(Segment(curName.ifBlank { k.name.lowercase().replaceFirstChar { c -> c.uppercase() } }, k, pts.toList()))
                }
            }
            curName = ""; curKind = null; pts = ArrayList()
        }

        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    text = StringBuilder()
                    when (parser.name.lowercase()) {
                        "trk" -> { flush(); curKind = Kind.TRACK }
                        "rte" -> { flush(); curKind = Kind.ROUTE }
                        "trkpt", "rtept" -> {
                            inPt = true
                            val lat = parser.getAttributeValue(null, "lat")?.trim()?.toDoubleOrNull()
                            val lon = parser.getAttributeValue(null, "lon")?.trim()?.toDoubleOrNull()
                            val valid = lat != null && lon != null && Geo.isValidLatLon(lat, lon)
                            pendingLat = if (valid) lat else null
                            pendingLon = if (valid) lon else null
                            pendingEle = null; pendingTime = null
                        }
                    }
                }
                XmlPullParser.TEXT -> text.append(parser.text)
                XmlPullParser.END_TAG -> {
                    when (parser.name.lowercase()) {
                        "name" -> if (curKind != null && !inPt && curName.isBlank()) {
                            curName = TextLimits.cap(text.toString().trim(), TextLimits.MAX_GPX_NAME_CHARS)
                        }
                        "ele" -> if (inPt) pendingEle = text.toString().trim().toDoubleOrNull()?.takeIf { it.isFinite() }
                        "time" -> if (inPt) pendingTime = cleanTime(text.toString())
                        "trkpt", "rtept" -> {
                            val lat = pendingLat
                            val lon = pendingLon
                            if (lat != null && lon != null) pts.add(Pt(lat, lon, pendingEle, pendingTime))
                            inPt = false
                        }
                        "trk", "rte" -> flush()
                    }
                    text = StringBuilder()
                }
            }
            event = parser.next()
        }
        flush()
        return out
    }
}
