package com.asnidev.trailkeeperoffgrid.data

import com.asnidev.trailkeeperoffgrid.data.local.MAX_TYPE_SORT_ORDER
import com.asnidev.trailkeeperoffgrid.data.local.StructureTypeEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailkeeperDb
import com.asnidev.trailkeeperoffgrid.data.local.isValidTypeKey

/**
 * Repair of the `structure_types` list (F10). A "Replace" restore in <= 0.3.12
 * wiped the table, and old backups do not contain it.
 */
object StructureTypeRepair {
    const val FALLBACK = "other"

    /**
     * The type keys to add, in insert order.
     *  - [existing] empty: [defaults], then the used keys that are not in [defaults].
     *  - else: [FALLBACK] if missing, then the used keys missing from [existing].
     * Only valid slug keys are returned, with no duplicates.
     */
    fun typeKeysToAdd(
        existing: List<String>,
        usedByStructures: List<String>,
        defaults: List<String>,
    ): List<String> {
        val have = existing.toSet()
        val wanted = if (have.isEmpty()) defaults + usedByStructures else listOf(FALLBACK) + usedByStructures
        return wanted.filter { isValidTypeKey(it) && it !in have }.distinct()
    }

    /** Reads the table and the used keys, then adds the missing keys at the
     * end of the sort order. Call it inside a transaction or on its own. */
    suspend fun ensure(db: TrailkeeperDb): Int {
        val typeDao = db.structureTypeDao()
        val existing = typeDao.listAll()
        val add = typeKeysToAdd(
            existing.map { it.key },
            db.structureDao().distinctTypes(),
            TrailkeeperDb.SEED_STRUCTURE_TYPES_V3,
        )
        if (add.isEmpty()) return 0
        val start = (existing.maxOfOrNull { it.sortOrder } ?: -1) + 1
        typeDao.upsertAll(
            add.mapIndexed { i, key -> StructureTypeEntity(key, (start + i).coerceAtMost(MAX_TYPE_SORT_ORDER)) }
        )
        return add.size
    }
}
