package com.asnidev.trailkeeperoffgrid.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Trailkeeper Offgrid's local database — the **only** copy of the user's
 * data. There is no server to re-sync from, so:
 *
 *  - `exportSchema = true`: the schema JSON for every version is committed
 *    under `app/schemas/`. Each [Migration]'s DDL lives in a named
 *    `..._SQL` constant so `data/local/MigrationSqlTest.kt` (a plain-JVM
 *    test against real SQLite via `org.xerial:sqlite-jdbc` — a Robolectric
 *    `MigrationTestHelper` harness was tried first but is far too slow to
 *    run in this environment / CI) can build the real v1 schema, run the
 *    exact same SQL Room runs, and assert the result against the exported
 *    schema JSON.
 *  - **No** `fallbackToDestructiveMigration()`. A missing migration throws
 *    loudly at open instead of silently wiping the field data.
 *
 * ## Migration history
 * - v1 → v2: add `trail_reports` (P5 trail-condition reports).
 * - v2 → v3: add `structure_types` (editable structure-type taxonomy,
 *   seeded with the app's original hardcoded list; `"other"` is the
 *   permanent fallback a deleted type's structures get reassigned to).
 * - v3 → v4: add nullable `projectId` to `trails` and `structures` - a soft
 *   link (like `trail_reports.projectId`, not a foreign key) recording which
 *   project a trail/structure was created in, used by the map's "This
 *   project" scope. Existing rows get NULL (no way to know retroactively).
 * - v4 → v5: add `createdAt` / `updatedAt` (`TEXT NOT NULL DEFAULT ''`,
 *   ISO-8601 UTC) for the list sort: both on projects, trails, structures,
 *   tracks, segment_work; `createdAt` on tasks; `updatedAt` on trail_reports.
 *   Existing rows get a backfill (see [BACKFILL_CREATED_V5]).
 */
@Database(
    entities = [
        ProjectEntity::class,
        TrailEntity::class,
        TaskEntity::class,
        WorkLogEntity::class,
        ProjectMemberEntity::class,
        MessageEntity::class,
        NotificationEntity::class,
        JobTypeEntity::class,
        SegmentWorkEntity::class,
        StructureEntity::class,
        InspectionFormEntity::class,
        InspectionEntity::class,
        TrailReportEntity::class,
        TrackEntity::class,
        StructureTypeEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
abstract class TrailkeeperDb : RoomDatabase() {
    abstract fun projectDao(): ProjectDao
    abstract fun trailDao(): TrailDao
    abstract fun taskDao(): TaskDao
    abstract fun workLogDao(): WorkLogDao
    abstract fun projectMemberDao(): ProjectMemberDao
    abstract fun messageDao(): MessageDao
    abstract fun notificationDao(): NotificationDao
    abstract fun jobTypeDao(): JobTypeDao
    abstract fun segmentWorkDao(): SegmentWorkDao
    abstract fun structureDao(): StructureDao
    abstract fun inspectionFormDao(): InspectionFormDao
    abstract fun inspectionDao(): InspectionDao
    abstract fun trailReportDao(): TrailReportDao
    abstract fun trackDao(): TrackDao
    abstract fun structureTypeDao(): StructureTypeDao
    abstract fun backupDao(): BackupDao

    companion object {
        /** The exact DDL [MIGRATION_1_2] runs — pulled out so
         * `MigrationSqlTest` can execute this same string against a real
         * SQLite engine and assert it produces the schema `2.json` declares. */
        const val CREATE_TRAIL_REPORTS_V2: String =
            "CREATE TABLE IF NOT EXISTS `trail_reports` (" +
                "`id` TEXT NOT NULL, " +
                "`organisationId` TEXT NOT NULL, " +
                "`projectId` TEXT, " +
                "`status` TEXT NOT NULL, " +
                "`kind` TEXT NOT NULL, " +
                "`severity` TEXT NOT NULL, " +
                "`note` TEXT NOT NULL, " +
                "`geometryJson` TEXT, " +
                "`nearestTrailId` TEXT, " +
                "`photosJson` TEXT NOT NULL, " +
                "`reportedById` TEXT, " +
                "`createdAt` TEXT NOT NULL, " +
                "`resolvedAt` TEXT, " +
                "PRIMARY KEY(`id`))"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_TRAIL_REPORTS_V2)
            }
        }

        /** The exact DDL [MIGRATION_2_3] runs to create the table itself -
         * the seed rows are separate ([SEED_STRUCTURE_TYPES_V3]) since they're
         * DML, not part of the schema `MigrationSqlTest` checks against
         * `3.json`. */
        const val CREATE_STRUCTURE_TYPES_V3: String =
            "CREATE TABLE IF NOT EXISTS `structure_types` (" +
                "`key` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, PRIMARY KEY(`key`))"

        /** The original hardcoded `STRUCTURE_TYPES` list, in its original
         * order, becoming the seed data for the new editable table. */
        val SEED_STRUCTURE_TYPES_V3: List<String> = listOf(
            "culvert", "bridge", "boardwalk", "ford", "steps", "retaining_wall",
            "drain", "waterbar", "sign", "gate", "bench", "kiosk", "other",
        )

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(CREATE_STRUCTURE_TYPES_V3)
                SEED_STRUCTURE_TYPES_V3.forEachIndexed { i, key ->
                    db.execSQL(
                        "INSERT OR IGNORE INTO structure_types (`key`, sortOrder) VALUES (?, ?)",
                        arrayOf<Any>(key, i),
                    )
                }
            }
        }

        /** [MIGRATION_3_4]'s DDL — one `ALTER TABLE` per table, pulled out so
         * `MigrationSqlTest` runs the exact same strings. Nullable column, no
         * `DEFAULT` clause needed: SQLite already backfills NULL. */
        const val ADD_TRAILS_PROJECT_ID_V4: String =
            "ALTER TABLE `trails` ADD COLUMN `projectId` TEXT"
        const val ADD_STRUCTURES_PROJECT_ID_V4: String =
            "ALTER TABLE `structures` ADD COLUMN `projectId` TEXT"

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(ADD_TRAILS_PROJECT_ID_V4)
                db.execSQL(ADD_STRUCTURES_PROJECT_ID_V4)
            }
        }

        /** [MIGRATION_4_5]'s DDL - one `ALTER TABLE` per new column, run in
         * this order by both the migration and `MigrationSqlTest`. The
         * `DEFAULT ''` is necessary for `NOT NULL` on existing rows; the
         * entities declare `@ColumnInfo(defaultValue = "")` to match. */
        const val ADD_PROJECTS_CREATED_AT_V5: String =
            "ALTER TABLE `projects` ADD COLUMN `createdAt` TEXT NOT NULL DEFAULT ''"
        const val ADD_PROJECTS_UPDATED_AT_V5: String =
            "ALTER TABLE `projects` ADD COLUMN `updatedAt` TEXT NOT NULL DEFAULT ''"
        const val ADD_TRAILS_CREATED_AT_V5: String =
            "ALTER TABLE `trails` ADD COLUMN `createdAt` TEXT NOT NULL DEFAULT ''"
        const val ADD_TRAILS_UPDATED_AT_V5: String =
            "ALTER TABLE `trails` ADD COLUMN `updatedAt` TEXT NOT NULL DEFAULT ''"
        const val ADD_TASKS_CREATED_AT_V5: String =
            "ALTER TABLE `tasks` ADD COLUMN `createdAt` TEXT NOT NULL DEFAULT ''"
        const val ADD_SEGMENT_WORK_CREATED_AT_V5: String =
            "ALTER TABLE `segment_work` ADD COLUMN `createdAt` TEXT NOT NULL DEFAULT ''"
        const val ADD_SEGMENT_WORK_UPDATED_AT_V5: String =
            "ALTER TABLE `segment_work` ADD COLUMN `updatedAt` TEXT NOT NULL DEFAULT ''"
        const val ADD_STRUCTURES_CREATED_AT_V5: String =
            "ALTER TABLE `structures` ADD COLUMN `createdAt` TEXT NOT NULL DEFAULT ''"
        const val ADD_STRUCTURES_UPDATED_AT_V5: String =
            "ALTER TABLE `structures` ADD COLUMN `updatedAt` TEXT NOT NULL DEFAULT ''"
        const val ADD_TRAIL_REPORTS_UPDATED_AT_V5: String =
            "ALTER TABLE `trail_reports` ADD COLUMN `updatedAt` TEXT NOT NULL DEFAULT ''"
        const val ADD_TRACKS_CREATED_AT_V5: String =
            "ALTER TABLE `tracks` ADD COLUMN `createdAt` TEXT NOT NULL DEFAULT ''"
        const val ADD_TRACKS_UPDATED_AT_V5: String =
            "ALTER TABLE `tracks` ADD COLUMN `updatedAt` TEXT NOT NULL DEFAULT ''"

        val ADD_COLUMNS_V5: List<String> = listOf(
            ADD_PROJECTS_CREATED_AT_V5, ADD_PROJECTS_UPDATED_AT_V5,
            ADD_TRAILS_CREATED_AT_V5, ADD_TRAILS_UPDATED_AT_V5,
            ADD_TASKS_CREATED_AT_V5,
            ADD_SEGMENT_WORK_CREATED_AT_V5, ADD_SEGMENT_WORK_UPDATED_AT_V5,
            ADD_STRUCTURES_CREATED_AT_V5, ADD_STRUCTURES_UPDATED_AT_V5,
            ADD_TRAIL_REPORTS_UPDATED_AT_V5,
            ADD_TRACKS_CREATED_AT_V5, ADD_TRACKS_UPDATED_AT_V5,
        )

        /** Backfill of `createdAt`. Each statement has exactly one `?`: the
         * migration time, `Instant.now().toString()` (the format of
         * `LocalStore.nowIso()`). `WHERE createdAt = ''` keeps a re-run safe. */
        const val BACKFILL_PROJECTS_CREATED_V5: String =
            "UPDATE `projects` SET `createdAt` = ? WHERE `createdAt` = ''"
        const val BACKFILL_TRAILS_CREATED_V5: String =
            "UPDATE `trails` SET `createdAt` = ? WHERE `createdAt` = ''"
        const val BACKFILL_STRUCTURES_CREATED_V5: String =
            "UPDATE `structures` SET `createdAt` = ? WHERE `createdAt` = ''"
        const val BACKFILL_TASKS_CREATED_V5: String =
            "UPDATE `tasks` SET `createdAt` = CASE WHEN `updatedAt` <> '' THEN `updatedAt` ELSE ? END " +
                "WHERE `createdAt` = ''"
        const val BACKFILL_SEGMENT_WORK_CREATED_V5: String =
            "UPDATE `segment_work` SET `createdAt` = COALESCE(NULLIF(`startedAt`, ''), ?) " +
                "WHERE `createdAt` = ''"
        const val BACKFILL_TRACKS_CREATED_V5: String =
            "UPDATE `tracks` SET `createdAt` = COALESCE(NULLIF(`startedAt`, ''), ?) " +
                "WHERE `createdAt` = ''"

        val BACKFILL_CREATED_V5: List<String> = listOf(
            BACKFILL_PROJECTS_CREATED_V5, BACKFILL_TRAILS_CREATED_V5,
            BACKFILL_STRUCTURES_CREATED_V5, BACKFILL_TASKS_CREATED_V5,
            BACKFILL_SEGMENT_WORK_CREATED_V5, BACKFILL_TRACKS_CREATED_V5,
        )

        /** Backfill of `updatedAt` (no parameters). Runs after
         * [BACKFILL_CREATED_V5], because it copies `createdAt`. */
        const val BACKFILL_PROJECTS_UPDATED_V5: String =
            "UPDATE `projects` SET `updatedAt` = `createdAt` WHERE `updatedAt` = ''"
        const val BACKFILL_TRAILS_UPDATED_V5: String =
            "UPDATE `trails` SET `updatedAt` = `createdAt` WHERE `updatedAt` = ''"
        const val BACKFILL_STRUCTURES_UPDATED_V5: String =
            "UPDATE `structures` SET `updatedAt` = `createdAt` WHERE `updatedAt` = ''"
        const val BACKFILL_TASKS_UPDATED_V5: String =
            "UPDATE `tasks` SET `updatedAt` = `createdAt` WHERE `updatedAt` = ''"
        const val BACKFILL_SEGMENT_WORK_UPDATED_V5: String =
            "UPDATE `segment_work` SET `updatedAt` = `createdAt` WHERE `updatedAt` = ''"
        const val BACKFILL_TRACKS_UPDATED_V5: String =
            "UPDATE `tracks` SET `updatedAt` = `createdAt` WHERE `updatedAt` = ''"
        const val BACKFILL_TRAIL_REPORTS_UPDATED_V5: String =
            "UPDATE `trail_reports` SET `updatedAt` = COALESCE(`resolvedAt`, `createdAt`) " +
                "WHERE `updatedAt` = ''"

        val BACKFILL_UPDATED_V5: List<String> = listOf(
            BACKFILL_PROJECTS_UPDATED_V5, BACKFILL_TRAILS_UPDATED_V5,
            BACKFILL_STRUCTURES_UPDATED_V5, BACKFILL_TASKS_UPDATED_V5,
            BACKFILL_SEGMENT_WORK_UPDATED_V5, BACKFILL_TRACKS_UPDATED_V5,
            BACKFILL_TRAIL_REPORTS_UPDATED_V5,
        )

        /** Room runs a migration inside one transaction, so a failure rolls
         * back all of the ALTER TABLE and UPDATE statements together. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val now = java.time.Instant.now().toString()
                ADD_COLUMNS_V5.forEach { db.execSQL(it) }
                BACKFILL_CREATED_V5.forEach { db.execSQL(it, arrayOf<Any>(now)) }
                BACKFILL_UPDATED_V5.forEach { db.execSQL(it) }
            }
        }

        val ALL_MIGRATIONS = arrayOf(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)

        /** A brand-new install creates `structure_types` straight from the
         * entity (no migration runs), so it still needs seeding here. */
        private val SEED_ON_CREATE = object : RoomDatabase.Callback() {
            override fun onCreate(db: SupportSQLiteDatabase) {
                super.onCreate(db)
                SEED_STRUCTURE_TYPES_V3.forEachIndexed { i, key ->
                    db.execSQL(
                        "INSERT OR IGNORE INTO structure_types (`key`, sortOrder) VALUES (?, ?)",
                        arrayOf<Any>(key, i),
                    )
                }
            }
        }

        @Volatile private var built: TrailkeeperDb? = null

        /** Call once from MainActivity with the application context. */
        fun init(context: Context) {
            get(context)
        }

        /** The singleton, after [init]. */
        val db: TrailkeeperDb
            get() = built ?: error("TrailkeeperDb.init() was not called")

        fun get(context: Context): TrailkeeperDb =
            built
                ?: synchronized(this) {
                    built
                        ?: Room.databaseBuilder(
                                context.applicationContext,
                                TrailkeeperDb::class.java,
                                "trailkeeper_offgrid.db",
                            )
                            .addMigrations(*ALL_MIGRATIONS)
                            .addCallback(SEED_ON_CREATE)
                            .build()
                            .also { built = it }
                }
    }
}
