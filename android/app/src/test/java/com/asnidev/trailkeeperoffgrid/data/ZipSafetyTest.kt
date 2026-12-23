package com.asnidev.trailkeeperoffgrid.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ZipSafetyTest {
    private lateinit var tmp: File
    private lateinit var staging: File

    @Before
    fun setUp() {
        tmp = Files.createTempDirectory("zipsafety").toFile()
        staging = File(tmp, "staging").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        tmp.deleteRecursively()
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for ((name, body) in entries) {
                z.putNextEntry(ZipEntry(name))
                z.write(body)
                z.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    /** Same loop as Backup / ShareBundle: photos/ entries go to staging. */
    private fun extractAll(zip: ByteArray, ex: ZipSafety.Extractor): List<Boolean> {
        val results = ArrayList<Boolean>()
        ZipInputStream(ByteArrayInputStream(zip)).use { z ->
            var e = z.nextEntry
            while (e != null) {
                ex.onEntry()
                if (e.name.startsWith("photos/") && !e.isDirectory) {
                    results.add(ex.extract(e.name.removePrefix("photos/"), z))
                }
                z.closeEntry()
                e = z.nextEntry
            }
        }
        return results
    }

    @Test
    fun extractsNormalEntry() {
        val body = byteArrayOf(1, 2, 3)
        val ex = ZipSafety.Extractor(staging, maxBytes = 1_000, maxEntries = 10)
        assertEquals(listOf(true), extractAll(zipOf("photos/a/b.jpg" to body), ex))
        assertArrayEquals(body, File(staging, "a/b.jpg").readBytes())
    }

    @Test
    fun rejectsZipSlipEntry() {
        val ex = ZipSafety.Extractor(staging, maxBytes = 1_000, maxEntries = 10)
        val res = extractAll(zipOf("photos/../../evil.txt" to byteArrayOf(9), "photos/../x" to byteArrayOf(9)), ex)
        assertEquals(listOf(false, false), res)
        assertFalse(File(tmp, "evil.txt").exists())
        assertFalse(File(tmp, "x").exists())
        assertNull(ZipSafety.safeChild(staging, ""))
        assertNull(ZipSafety.safeChild(staging, "."))
    }

    @Test
    fun stopsAboveTotalByteLimit() {
        val ex = ZipSafety.Extractor(staging, maxBytes = 100, maxEntries = 10)
        try {
            extractAll(zipOf("photos/a" to ByteArray(60), "photos/b" to ByteArray(60)), ex)
            fail("expected LimitException")
        } catch (e: ZipSafety.LimitException) {
            assertTrue(ex.bytes > 100)
        }
    }

    @Test
    fun stopsAboveEntryLimit() {
        val ex = ZipSafety.Extractor(staging, maxBytes = 1_000, maxEntries = 3)
        val entries = (1..4).map { "photos/$it" to byteArrayOf(1) }.toTypedArray()
        try {
            extractAll(zipOf(*entries), ex)
            fail("expected LimitException")
        } catch (e: ZipSafety.LimitException) {
            assertEquals(4, ex.entries)
        }
    }

    @Test
    fun readBoundedRejectsOversize() {
        assertEquals(10, ZipSafety.readBounded(ByteArrayInputStream(ByteArray(10)), 10, "x").size)
        try {
            ZipSafety.readBounded(ByteArrayInputStream(ByteArray(11)), 10, "x")
            fail("expected LimitException")
        } catch (e: ZipSafety.LimitException) {
        }
    }

    @Test
    fun moveTreeWithoutOverwriteKeepsExistingFile() {
        val dest = File(tmp, "photos").apply { mkdirs() }
        File(dest, "same.jpg").writeText("old")
        File(staging, "same.jpg").writeText("new")
        File(staging, "sub").mkdirs()
        File(staging, "sub/new.jpg").writeText("n")
        ZipSafety.moveTree(staging, dest, overwrite = false)
        assertEquals("old", File(dest, "same.jpg").readText())
        assertEquals("n", File(dest, "sub/new.jpg").readText())
    }

    @Test
    fun replaceTreeSwapsAndRemovesOld() {
        val dest = File(tmp, "photos").apply { mkdirs() }
        File(dest, "gone.jpg").writeText("old")
        File(staging, "kept.jpg").writeText("new")
        ZipSafety.replaceTree(staging, dest)
        assertFalse(File(dest, "gone.jpg").exists())
        assertEquals("new", File(dest, "kept.jpg").readText())
        assertFalse(File(tmp, "photos.old").exists())
    }

    @Test
    fun deleteStaleStagingRemovesOnlyStagingDirs() {
        val cache = File(tmp, "cache").apply { mkdirs() }
        File(cache, "restore-1").mkdirs()
        File(cache, "share-import-2").mkdirs()
        File(cache, "shares").mkdirs()
        ZipSafety.deleteStaleStaging(cache)
        assertEquals(listOf("shares"), cache.list()!!.toList())
    }

    @Test
    fun `isSafePathSegment refuses separators, dots and control chars`() {
        for (bad in listOf(null, "", ".", "..", "a/b", "a\\b", "x/../y", "a\u0000", "a\tb", "\u0085")) {
            assertFalse(bad.toString(), ZipSafety.isSafePathSegment(bad))
        }
        for (ok in listOf("abc", "report-1", "a.b", "...", "id_with-dash")) {
            assertTrue(ok, ZipSafety.isSafePathSegment(ok))
        }
    }

    @Test
    fun `directChild refuses a name that resolves to an other item`() {
        val root = File(tmp, "photos").apply { mkdirs() }
        File(root, "victim").mkdirs()
        assertNull(ZipSafety.directChild(root, "x/../victim"))
        assertNull(ZipSafety.directChild(root, "a/../report-1"))
        assertNull(ZipSafety.directChild(root, ".."))
        assertNull(ZipSafety.directChild(root, "  "))
        assertNull(ZipSafety.directChild(root, "x/../victim.json"))
        assertEquals(File(root.canonicalFile, "victim"), ZipSafety.directChild(root, "victim"))
        assertEquals(File(root.canonicalFile, "t1.json"), ZipSafety.directChild(root, "t1.json"))
    }
}
