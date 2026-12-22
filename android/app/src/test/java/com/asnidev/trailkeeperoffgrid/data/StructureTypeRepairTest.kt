package com.asnidev.trailkeeperoffgrid.data

import com.asnidev.trailkeeperoffgrid.data.StructureTypeRepair.typeKeysToAdd
import com.asnidev.trailkeeperoffgrid.data.local.StructureTypeEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailkeeperDb
import com.asnidev.trailkeeperoffgrid.data.local.sanitized
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StructureTypeRepairTest {
    private val defaults = listOf("culvert", "bridge", "other")

    @Test
    fun emptyTableGetsDefaultsThenCustomUsedKeys() {
        assertEquals(
            listOf("culvert", "bridge", "other", "pump_track"),
            typeKeysToAdd(emptyList(), listOf("bridge", "pump_track"), defaults),
        )
    }

    @Test
    fun emptyTableUsesRealSeedList() {
        assertEquals(
            TrailkeeperDb.SEED_STRUCTURE_TYPES_V3,
            typeKeysToAdd(emptyList(), emptyList(), TrailkeeperDb.SEED_STRUCTURE_TYPES_V3),
        )
    }

    @Test
    fun nonEmptyTableMissingOtherGetsOther() {
        assertEquals(listOf("other"), typeKeysToAdd(listOf("culvert"), listOf("culvert"), defaults))
    }

    @Test
    fun nonEmptyTableGetsMissingUsedKey() {
        assertEquals(
            listOf("jump"),
            typeKeysToAdd(listOf("culvert", "other"), listOf("culvert", "jump"), defaults),
        )
    }

    @Test
    fun completeTableAddsNothing() {
        assertEquals(emptyList<String>(), typeKeysToAdd(listOf("culvert", "other"), listOf("other"), defaults))
    }

    @Test
    fun invalidUsedKeysAreIgnored() {
        assertEquals(
            emptyList<String>(),
            typeKeysToAdd(listOf("other"), listOf("", "Big Jump", "a-b", "x".repeat(65)), defaults),
        )
        assertEquals(defaults, typeKeysToAdd(emptyList(), listOf("Bad Key", ""), defaults))
    }

    @Test
    fun noDuplicates() {
        assertEquals(
            listOf("other", "jump"),
            typeKeysToAdd(listOf("culvert"), listOf("jump", "other", "jump", "culvert"), defaults),
        )
        assertEquals(
            listOf("culvert", "bridge", "other", "jump"),
            typeKeysToAdd(emptyList(), listOf("jump", "culvert", "jump"), defaults),
        )
    }

    // ---- StructureTypeEntity.sanitized() --------------------------

    @Test
    fun sanitizerKeepsValidRow() {
        val row = StructureTypeEntity("pump_track_2", 7)
        assertEquals(row, row.sanitized())
        assertEquals(StructureTypeEntity("a".repeat(64), 0), StructureTypeEntity("a".repeat(64), 0).sanitized())
    }

    @Test
    fun sanitizerRejectsBlankKey() {
        assertNull(StructureTypeEntity("", 1).sanitized())
        assertNull(StructureTypeEntity("   ", 1).sanitized())
    }

    @Test
    fun sanitizerRejectsNullKeyFromGson() {
        val row = com.google.gson.Gson().fromJson("""{"sortOrder":3}""", StructureTypeEntity::class.java)
        assertNull(row.sanitized())
    }

    @Test
    fun sanitizerRejectsUppercaseSpaceAndSymbols() {
        assertNull(StructureTypeEntity("Bridge", 1).sanitized())
        assertNull(StructureTypeEntity("big jump", 1).sanitized())
        assertNull(StructureTypeEntity("a-b", 1).sanitized())
        assertNull(StructureTypeEntity("../x", 1).sanitized())
    }

    @Test
    fun sanitizerRejectsTooLongKey() {
        assertNull(StructureTypeEntity("a".repeat(65), 1).sanitized())
    }

    @Test
    fun sanitizerClampsSortOrder() {
        assertEquals(0, StructureTypeEntity("x", -5).sanitized()!!.sortOrder)
        assertEquals(100_000, StructureTypeEntity("x", Int.MAX_VALUE).sanitized()!!.sortOrder)
        assertEquals(42, StructureTypeEntity("x", 42).sanitized()!!.sortOrder)
    }
}
