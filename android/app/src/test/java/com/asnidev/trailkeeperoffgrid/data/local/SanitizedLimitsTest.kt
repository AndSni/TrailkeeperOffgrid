package com.asnidev.trailkeeperoffgrid.data.local

import com.asnidev.trailkeeperoffgrid.data.Geo
import com.asnidev.trailkeeperoffgrid.data.TextLimits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SanitizedLimitsTest {

    private val now = "2026-12-23T00:00:00Z"

    private fun task(id: String, title: String = "t", description: String = "d", photosJson: String = "[]") =
        TaskEntity(
            id = id, projectId = "p", organisationId = "o", title = title, description = description,
            taskType = "", priority = "", status = "", geometryJson = null, nearestTrailId = null,
            estimateMin = null, assigneeIdsJson = "[]", photosJson = photosJson, updatedAt = now,
        )

    @Test
    fun `long task text is cut`() {
        val t = task("a", title = "x".repeat(10_000), description = "y".repeat(3_000_000))
            .sanitized(now)
        assertNotNull(t)
        assertEquals(TextLimits.MAX_NAME_CHARS, t!!.title.length)
        assertEquals(TextLimits.MAX_TEXT_CHARS, t.description.length)
    }

    @Test
    fun `a too long photosJson becomes an empty list`() {
        val t = task("a", photosJson = "[\"" + "z".repeat(TextLimits.MAX_PHOTOS_JSON_CHARS) + "\"]").sanitized(now)
        assertEquals("[]", t!!.photosJson)
    }

    @Test
    fun `a task with a report folder id is dropped`() {
        assertNull(task("report-abc").sanitized(now))
        assertNull(task("REPORT-abc").sanitized(now))
        assertNotNull(task("abc").sanitized(now))
    }

    @Test
    fun `long project text is cut`() {
        val p = ProjectEntity("p", "o", "n".repeat(600), "d".repeat(70_000), "mtb", "active").sanitized(now)
        assertEquals(TextLimits.MAX_NAME_CHARS, p!!.name.length)
        assertEquals(TextLimits.MAX_TEXT_CHARS, p.description.length)
    }

    @Test
    fun `ids, foreign keys and time stamps are cut`() {
        val long = "k".repeat(5_000)
        val t = task("a").copy(projectId = long, nearestTrailId = long, createdAt = long, updatedAt = long)
            .sanitized(now)!!
        assertEquals(TextLimits.MAX_ID_CHARS, t.projectId.length)
        assertEquals(TextLimits.MAX_ID_CHARS, t.nearestTrailId!!.length)
        assertEquals(TextLimits.MAX_ID_CHARS, t.createdAt.length)
        assertEquals(TextLimits.MAX_ID_CHARS, t.updatedAt.length)
    }

    @Test
    fun `a too long primary key drops the row`() {
        assertNull(task("i".repeat(TextLimits.MAX_ID_CHARS + 1)).sanitized(now))
        assertNotNull(task("i".repeat(TextLimits.MAX_ID_CHARS)).sanitized(now))
    }

    @Test
    fun `a too long JSON column becomes its empty value`() {
        val big = "[" + "\"u\",".repeat(TextLimits.MAX_JSON_COLUMN_CHARS) + "\"u\"]"
        assertEquals("[]", task("a").copy(assigneeIdsJson = big).sanitized(now)!!.assigneeIdsJson)
        val insp = InspectionEntity(
            id = "i", projectId = "p", structureId = "s", formId = null, formVersion = null,
            inspectorId = null, inspectedOn = now, answersJson = "{\"a\":\"" + "x".repeat(70_000) + "\"}",
            risk = "r".repeat(1_000), condition = "c".repeat(1_000), notes = "",
        ).sanitized(now)!!
        assertEquals("{}", insp.answersJson)
        assertEquals(TextLimits.MAX_NAME_CHARS, insp.risk!!.length)
        assertEquals(TextLimits.MAX_NAME_CHARS, insp.condition!!.length)
    }

    @Test
    fun `a row larger than the row limit is dropped`() {
        // Each column is inside its own limit, but the total is too large.
        val desc = "\u2028".repeat(TextLimits.MAX_TEXT_CHARS) // 192 000 bytes
        val photos = "[\"" + "\u2028".repeat(TextLimits.MAX_PHOTOS_JSON_CHARS - 10) + "\"]" // ~768 000 bytes
        val geom = Geo.lineStringJson((0 until 20_000).map { 56.0 + it * 1e-6 to 24.0 + it * 1e-6 })
        val ids = "[\"" + "\u2028".repeat(TextLimits.MAX_JSON_COLUMN_CHARS - 10) + "\"]" // ~192 000 bytes
        val g = Geo.checkedGeometry(geom)
        assertNotNull(g)
        val t = task("a", description = desc, photosJson = photos).copy(geometryJson = geom, assigneeIdsJson = ids)
        assertTrue(TextLimits.utf8Bytes(desc, photos, ids, g) > TextLimits.MAX_ROW_BYTES)
        assertNull(t.sanitized(now))
        assertNotNull(task("a", description = desc, photosJson = photos).sanitized(now))
    }

    @Test
    fun `a primary key that is not one path segment drops the row`() {
        val bad = listOf(
            "x/../victim", "a/../report-abc", "a\\b", "..", ".", "a\u0000b", "a\nb", "a\u007Fb", "/abs",
        )
        for (id in bad) {
            assertNull(id, task(id).sanitized(now))
            val track = TrackEntity(
                id = id, projectId = "p", name = "n", activity = "mtb", source = "gpx", startedAt = null,
                endedAt = null, movingSeconds = 0, lengthM = 0.0, pointCount = 0, geometryJson = null,
                recordedById = null,
            )
            assertNull(id, track.sanitized(now))
            assertNull(id, ProjectEntity(id, "o", "n", "d", "mtb", "active").sanitized(now))
            assertNull(id, ProjectMemberEntity("p", id, "", "", "").sanitized())
        }
        assertNotNull(task("3f2a-uuid_like.id").sanitized(now))
    }

    @Test
    fun `job type import follows editor rules`() {
        val j = JobTypeEntity("j", "a", "k", "Dig\u202E\u0007", "parsec", 500, Double.NaN, "#fff", "g").sanitized()!!
        assertEquals("Dig", j.label)
        assertEquals("hours", j.unit)
        assertEquals(50, j.defaultCrew)
        assertNull(j.expectedRate)
        val k = JobTypeEntity("j", "a", "k", "x", "km", -3, 12.5, "#fff", "g").sanitized()!!
        assertEquals("km", k.unit)
        assertEquals(1, k.defaultCrew)
        assertEquals(12.5, k.expectedRate!!, 0.0)
        assertNull(JobTypeEntity("j", "a", "k", "x", "km", 1, 20_000.0, "#fff", "g").sanitized()!!.expectedRate)
    }

    @Test
    fun `form import stores only clean fields`() {
        val f = InspectionFormEntity(
            "f", "n", "any", """[null,{"label":"x"},{"key":"a","type":"bool"}]""", 1, true,
        ).sanitized()
        assertNotNull(f)
        assertTrue(f!!.fieldsJson.contains("\"a\"") && !f.fieldsJson.contains("null"))
    }
}
