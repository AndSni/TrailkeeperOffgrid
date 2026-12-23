package com.asnidev.trailkeeperoffgrid.data

import com.asnidev.trailkeeperoffgrid.data.ShareBundle.Scope
import com.asnidev.trailkeeperoffgrid.data.ShareImportRules.Action
import java.io.File
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ShareImportRulesTest {

    private data class Row(val id: String?)

    private val rows = listOf(Row("a"), Row("b"), Row(null), Row("a"))

    @Test
    fun `non-project scopes write only their own table`() {
        assertEquals(setOf("tasks"), ShareImportRules.tablesFor(Scope.TASK))
        assertEquals(setOf("tracks"), ShareImportRules.tablesFor(Scope.ROUTE))
        assertEquals(setOf("trails"), ShareImportRules.tablesFor(Scope.TRAIL))
        assertEquals(setOf("structures"), ShareImportRules.tablesFor(Scope.STRUCTURE))
        assertEquals(setOf("tasks", "tracks", "trails", "structures"), ShareImportRules.tablesFor(Scope.PROJECT))
    }

    @Test
    fun `a task share keeps only the row with the manifest id`() {
        assertEquals(listOf(Row("b")), ShareImportRules.scopeRows(Scope.TASK, "tasks", rows, "b") { it.id })
        assertEquals(listOf(Row("a")), ShareImportRules.scopeRows(Scope.TASK, "tasks", rows, "a") { it.id })
        assertEquals(emptyList<Row>(), ShareImportRules.scopeRows(Scope.TASK, "tasks", rows, "zzz") { it.id })
        assertEquals(emptyList<Row>(), ShareImportRules.scopeRows(Scope.TASK, "tasks", rows, null) { it.id })
    }

    @Test
    fun `extra tables in a non-project share are dropped`() {
        assertEquals(emptyList<Row>(), ShareImportRules.scopeRows(Scope.TASK, "trails", rows, "a") { it.id })
        assertEquals(emptyList<Row>(), ShareImportRules.scopeRows(Scope.ROUTE, "tasks", rows, "a") { it.id })
        assertEquals(emptyList<Row>(), ShareImportRules.scopeRows(Scope.PROJECT, "work_logs", rows, "a") { it.id })
    }

    @Test
    fun `a project share keeps all rows once`() {
        val out = ShareImportRules.scopeRows(Scope.PROJECT, "tasks", rows, "p1") { it.id }
        assertEquals(listOf(Row("a"), Row("b"), Row(null)), out)
    }

    @Test
    fun `a project share with too many rows is refused`() {
        val ok = List(ShareImportRules.MAX_ROWS_PER_TABLE) { Row("r$it") }
        assertEquals(ok.size, ShareImportRules.scopeRows(Scope.PROJECT, "tasks", ok, "p") { it.id }.size)
        try {
            ShareImportRules.scopeRows(Scope.PROJECT, "tracks", ok + Row("x"), "p") { it.id }
            fail("expected RejectedException")
        } catch (e: ShareImportRules.RejectedException) {
            assertTrue(e.message!!.contains("routes"))
        }
    }

    private val now = Instant.parse("2026-12-23T12:00:00Z")

    @Test
    fun `a new id is added`() {
        assertEquals(Action.ADD, ShareImportRules.decide("2026-12-01T00:00:00Z", null, now))
        assertEquals(Action.ADD, ShareImportRules.decide("garbage", null, now))
    }

    @Test
    fun `the newer row wins`() {
        assertEquals(Action.UPDATE, ShareImportRules.decide("2026-12-20T00:00:00Z", "2026-12-19T00:00:00Z", now))
        assertEquals(Action.KEEP, ShareImportRules.decide("2026-12-18T00:00:00Z", "2026-12-19T00:00:00Z", now))
        assertEquals(Action.KEEP, ShareImportRules.decide("2026-12-19T00:00:00Z", "2026-12-19T00:00:00Z", now))
        assertEquals(
            Action.UPDATE,
            ShareImportRules.decide("2026-12-19T00:00:00.500Z", "2026-12-19T00:00:00.100Z", now),
        )
    }

    @Test
    fun `a future time is clamped to now`() {
        // The local row was edited a minute ago; the shared row says 2099.
        // Clamped to now, it is still newer.
        assertEquals(Action.UPDATE, ShareImportRules.decide("2099-01-01T00:00:00Z", "2026-12-23T11:59:00Z", now))
        // The local row is also "now": a future time cannot beat it.
        assertEquals(Action.KEEP, ShareImportRules.decide("2099-01-01T00:00:00Z", now.toString(), now))
        assertEquals(now.toString(), ShareImportRules.clampUpdatedAt("2099-01-01T00:00:00Z", now))
        assertEquals("2026-12-01T00:00:00Z", ShareImportRules.clampUpdatedAt("2026-12-01T00:00:00Z", now))
        assertEquals("garbage", ShareImportRules.clampUpdatedAt("garbage", now))
    }

    @Test
    fun `a bad time never replaces a local row`() {
        assertEquals(Action.KEEP, ShareImportRules.decide("garbage", "2026-12-19T00:00:00Z", now))
        assertEquals(Action.KEEP, ShareImportRules.decide(null, "2026-12-19T00:00:00Z", now))
        assertEquals(Action.UPDATE, ShareImportRules.decide("2026-12-19T00:00:00Z", "", now))
        assertEquals(Action.UPDATE, ShareImportRules.decide("2026-12-19T01:00:00+02:00", "2026-12-18T00:00:00Z", now))
    }

    @Test
    fun `photo folder names must be one safe path part`() {
        assertTrue(ShareImportRules.isSafeDirName("0190abc-1234"))
        assertFalse(ShareImportRules.isSafeDirName(""))
        assertFalse(ShareImportRules.isSafeDirName(null))
        assertFalse(ShareImportRules.isSafeDirName(".."))
        assertFalse(ShareImportRules.isSafeDirName("."))
        assertFalse(ShareImportRules.isSafeDirName("../x"))
        assertFalse(ShareImportRules.isSafeDirName("a\\b"))
    }

    @Test
    fun `a task id cannot be a trail report folder`() {
        assertFalse(ShareImportRules.isSafeDirName("report-abc"))
        assertFalse(ShareImportRules.isSafeDirName("Report-abc"))
        assertFalse(ShareImportRules.isSafeDirName("REPORT-"))
        assertTrue(ShareImportRules.isSafeDirName("reportabc"))
    }

    private val root = File("/data/app/files/photos")

    private fun photo(id: String, url: String) = """{"id":"$id","caption":"","url":"$url"}"""

    @Test
    fun `isInsideDir checks the canonical path`() {
        val dir = File(root, "t1")
        assertTrue(ShareImportRules.isInsideDir("$root/t1/a.jpg", dir))
        assertFalse(ShareImportRules.isInsideDir("$root/t2/a.jpg", dir))
        assertFalse(ShareImportRules.isInsideDir("$root/t1/../t2/a.jpg", dir))
        assertFalse(ShareImportRules.isInsideDir("$root/t1", dir))
        assertFalse(ShareImportRules.isInsideDir("$root/t10/a.jpg", dir))
    }

    @Test
    fun `ownPhotos keeps only entries in the item folder`() {
        val json = "[" + listOf(
            photo("a", "$root/t1/a.jpg"),
            photo("b", "$root/t2/b.jpg"),
            photo("c", "$root/t1/../report-x/c.jpg"),
            "\"text\"",
            """{"id":"d"}""",
        ).joinToString(",") + "]"
        assertEquals("[" + photo("a", "$root/t1/a.jpg") + "]", ShareImportRules.ownPhotos(json, File(root, "t1")))
        assertEquals("[]", ShareImportRules.ownPhotos("not json", File(root, "t1")))
        assertEquals("[]", ShareImportRules.ownPhotos("", File(root, "t1")))
    }

    @Test
    fun `mergePhotos keeps local entries and adds new incoming entries`() {
        val local = "[" + photo("a", "$root/t1/a.jpg") + "]"
        val incoming = "[" + listOf(
            photo("a", "$root/t1/a.jpg"),
            photo("a2", "$root/t1/a.jpg"),
            photo("b", "$root/t1/b.jpg"),
        ).joinToString(",") + "]"
        assertEquals(
            "[" + photo("a", "$root/t1/a.jpg") + "," + photo("b", "$root/t1/b.jpg") + "]",
            ShareImportRules.mergePhotos(local, incoming),
        )
        assertEquals(local, ShareImportRules.mergePhotos(local, "[]"))
        assertEquals(local, ShareImportRules.mergePhotos(local, "bad"))
    }

    @Test
    fun `mergePhotos stays under the photosJson cap`() {
        val big = "x".repeat(TextLimits.MAX_PHOTOS_JSON_CHARS - 100)
        val local = """[{"id":"a","caption":"$big","url":"$root/t1/a.jpg"}]"""
        val merged = ShareImportRules.mergePhotos(local, "[" + photo("b", "$root/t1/b.jpg") + "]")
        assertEquals(local, merged)
        assertTrue(merged.length <= TextLimits.MAX_PHOTOS_JSON_CHARS)
    }

    @Test
    fun `the result message tells added, updated and kept`() {
        val c = ShareImportRules.Counts().apply {
            count(Action.ADD); count(Action.ADD); count(Action.UPDATE); count(Action.KEEP)
        }
        val msg = ShareImportRules.describe(Scope.PROJECT, c, projectKept = true)
        assertTrue(msg, msg.contains("Added: 2."))
        assertTrue(msg, msg.contains("Updated: 1."))
        assertTrue(msg, msg.contains("Kept: 1."))
        assertTrue(msg, msg.contains("did not change"))
        val one = ShareImportRules.describe(Scope.TASK, ShareImportRules.Counts().apply { count(Action.ADD) }, false)
        assertEquals("Task imported. Added: 1. Updated: 0. Kept: 0.", one)
    }
}
