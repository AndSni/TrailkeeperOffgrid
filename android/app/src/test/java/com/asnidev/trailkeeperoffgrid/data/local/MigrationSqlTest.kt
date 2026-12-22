package com.asnidev.trailkeeperoffgrid.data.local

import com.google.gson.JsonParser
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Verifies [TrailkeeperDb.MIGRATION_1_2] and [TrailkeeperDb.MIGRATION_2_3]
 * against a real SQLite engine (`org.xerial:sqlite-jdbc`) rather than
 * Room's `MigrationTestHelper`, which needs Robolectric/instrumentation and
 * was tried first but is far too slow to run in this environment / CI (see
 * `TrailkeeperDb.kt`'s doc comment). This is a plain JVM unit test — no
 * Android runtime, fast.
 *
 * [V1_CREATE_TABLE] is the full, **frozen** v1 schema: one `CREATE TABLE`
 * per entity, copied verbatim from
 * `app/schemas/com.asnidev.trailkeeperoffgrid.data.local.TrailkeeperDb/1.json`
 * (Room's `${'$'}{TABLE_NAME}` placeholder substituted with the real name).
 * v1 never changes again by definition — a schema bump always ships as a
 * new version — so hardcoding it here carries no drift risk. Each migration
 * itself is run via the exact same SQL/DML string(s) the app ships
 * ([TrailkeeperDb.CREATE_TRAIL_REPORTS_V2],
 * [TrailkeeperDb.CREATE_STRUCTURE_TYPES_V3] +
 * [TrailkeeperDb.SEED_STRUCTURE_TYPES_V3]), not a copy.
 */
class MigrationSqlTest {

    private fun freshV1Connection(): Connection {
        val conn = DriverManager.getConnection("jdbc:sqlite::memory:")
        conn.createStatement().use { st -> V1_CREATE_TABLE.values.forEach { st.execute(it) } }
        return conn
    }

    /** v1 schema + [TrailkeeperDb.MIGRATION_1_2]'s DDL already applied. */
    private fun freshV2Connection(): Connection {
        val conn = freshV1Connection()
        conn.createStatement().use { it.execute(TrailkeeperDb.CREATE_TRAIL_REPORTS_V2) }
        return conn
    }

    /** v2 schema + [TrailkeeperDb.MIGRATION_2_3]'s DDL/seed already applied. */
    private fun freshV3Connection(): Connection {
        val conn = freshV2Connection()
        applyMigration2To3(conn)
        return conn
    }

    @Test
    fun v1SchemaHasEveryTableTheAppShipped() {
        freshV1Connection().use { conn ->
            assertEquals(V1_CREATE_TABLE.keys, tableNames(conn))
        }
    }

    @Test
    fun migrate1To2_addsTrailReports_withTheExactShipSchema() {
        freshV1Connection().use { conn ->
            conn.createStatement().use { it.execute(TrailkeeperDb.CREATE_TRAIL_REPORTS_V2) }

            assertEquals(V1_CREATE_TABLE.keys + "trail_reports", tableNames(conn))
            assertEquals(EXPECTED_TRAIL_REPORTS_COLUMNS, columnInfo(conn, "trail_reports"))
        }
    }

    @Test
    fun migrate1To2_isIdempotent() {
        // Room's CREATE_TRAIL_REPORTS_V2 is `IF NOT EXISTS` on purpose - a
        // re-run (e.g. a retried migration) must not fail or change anything.
        freshV1Connection().use { conn ->
            conn.createStatement().use { it.execute(TrailkeeperDb.CREATE_TRAIL_REPORTS_V2) }
            conn.createStatement().use { it.execute(TrailkeeperDb.CREATE_TRAIL_REPORTS_V2) }
            assertEquals(EXPECTED_TRAIL_REPORTS_COLUMNS, columnInfo(conn, "trail_reports"))
        }
    }

    @Test
    fun migrate1To2_preservesExistingRows_andAcceptsNewOnes() {
        freshV1Connection().use { conn ->
            conn.createStatement().use { st ->
                st.execute(
                    "INSERT INTO projects (id, organisationId, name, description, activity, status) " +
                        "VALUES ('p1', 'local', 'Blue Trail', '', 'mtb', 'active')"
                )
            }

            conn.createStatement().use { it.execute(TrailkeeperDb.CREATE_TRAIL_REPORTS_V2) }

            conn.createStatement().use { st ->
                val rs = st.executeQuery("SELECT name FROM projects WHERE id = 'p1'")
                assertTrue("the pre-migration project row must survive", rs.next())
                assertEquals("Blue Trail", rs.getString(1))
            }

            conn.prepareStatement(
                "INSERT INTO trail_reports (id, organisationId, projectId, status, kind, severity, " +
                    "note, geometryJson, nearestTrailId, photosJson, reportedById, createdAt, resolvedAt) " +
                    "VALUES (?, 'local', 'p1', 'impassable', 'bridge', 'high', 'washed out', " +
                    "NULL, NULL, '[]', 'me', '2026-09-10T00:00:00Z', NULL)"
            ).use { ps ->
                ps.setString(1, "r1")
                assertEquals(1, ps.executeUpdate())
            }

            conn.createStatement().use { st ->
                val rs = st.executeQuery("SELECT COUNT(*) FROM trail_reports")
                rs.next()
                assertEquals(1, rs.getInt(1))
            }
        }
    }

    private fun applyMigration2To3(conn: Connection) {
        conn.createStatement().use { it.execute(TrailkeeperDb.CREATE_STRUCTURE_TYPES_V3) }
        TrailkeeperDb.SEED_STRUCTURE_TYPES_V3.forEachIndexed { i, key ->
            conn.prepareStatement(
                "INSERT OR IGNORE INTO structure_types (`key`, sortOrder) VALUES (?, ?)"
            ).use { ps ->
                ps.setString(1, key)
                ps.setInt(2, i)
                ps.executeUpdate()
            }
        }
    }

    @Test
    fun migrate2To3_addsStructureTypes_withTheExactShipSchema() {
        freshV2Connection().use { conn ->
            applyMigration2To3(conn)

            assertEquals(V1_CREATE_TABLE.keys + "trail_reports" + "structure_types", tableNames(conn))
            assertEquals(EXPECTED_STRUCTURE_TYPES_COLUMNS, columnInfo(conn, "structure_types"))
        }
    }

    @Test
    fun migrate2To3_seedsTheOriginalHardcodedTypeList_inOrder() {
        freshV2Connection().use { conn ->
            applyMigration2To3(conn)

            conn.createStatement().use { st ->
                val rs = st.executeQuery("SELECT `key` FROM structure_types ORDER BY sortOrder ASC")
                val seen = mutableListOf<String>()
                while (rs.next()) seen.add(rs.getString(1))
                assertEquals(TrailkeeperDb.SEED_STRUCTURE_TYPES_V3, seen)
            }
        }
    }

    @Test
    fun migrate2To3_seedIsIdempotent() {
        // A migration only ever runs once, as part of opening the db at a
        // new version - but a retried/interrupted run (e.g. app killed
        // mid-migration) must not fail or duplicate rows on its next try.
        freshV2Connection().use { conn ->
            applyMigration2To3(conn)
            applyMigration2To3(conn)

            conn.createStatement().use { st ->
                val rs = st.executeQuery("SELECT COUNT(*) FROM structure_types")
                rs.next()
                assertEquals(TrailkeeperDb.SEED_STRUCTURE_TYPES_V3.size, rs.getInt(1))
            }
        }
    }

    @Test
    fun migrate2To3_preservesExistingStructures() {
        freshV2Connection().use { conn ->
            conn.createStatement().use { st ->
                st.execute(
                    "INSERT INTO structures (id, organisationId, name, structureType, status, " +
                        "geometryJson, nearestTrailId, material, color, installedOn, " +
                        "inspectionIntervalDays, notes) VALUES ('s1', 'local', 'Culvert 1', " +
                        "'culvert', 'good', NULL, NULL, '', '', NULL, NULL, '')"
                )
            }

            applyMigration2To3(conn)

            conn.createStatement().use { st ->
                val rs = st.executeQuery("SELECT name FROM structures WHERE id = 's1'")
                assertTrue("the pre-migration structure row must survive", rs.next())
                assertEquals("Culvert 1", rs.getString(1))
            }
        }
    }

    private fun applyMigration3To4(conn: Connection) {
        conn.createStatement().use { it.execute(TrailkeeperDb.ADD_TRAILS_PROJECT_ID_V4) }
        conn.createStatement().use { it.execute(TrailkeeperDb.ADD_STRUCTURES_PROJECT_ID_V4) }
    }

    @Test
    fun migrate3To4_addsProjectIdToTrailsAndStructures() {
        freshV3Connection().use { conn ->
            applyMigration3To4(conn)

            assertTrue(columnInfo(conn, "trails").contains(Col("projectId", "TEXT", notNull = false, pk = 0)))
            assertTrue(columnInfo(conn, "structures").contains(Col("projectId", "TEXT", notNull = false, pk = 0)))
        }
    }

    @Test
    fun migrate3To4_preservesExistingRows_withNullProjectId() {
        freshV3Connection().use { conn ->
            conn.createStatement().use { st ->
                st.execute(
                    "INSERT INTO trails (id, organisationId, name, activity, difficulty, status, " +
                        "source, lengthM, geometryJson) VALUES ('tr1', 'local', 'Blue Trail', 'mtb', " +
                        "'', 'open', 'walked', 100.0, NULL)"
                )
                st.execute(
                    "INSERT INTO structures (id, organisationId, name, structureType, status, " +
                        "geometryJson, nearestTrailId, material, color, installedOn, " +
                        "inspectionIntervalDays, notes) VALUES ('s1', 'local', 'Culvert 1', " +
                        "'culvert', 'good', NULL, NULL, '', '', NULL, NULL, '')"
                )
            }

            applyMigration3To4(conn)

            conn.createStatement().use { st ->
                val rs = st.executeQuery("SELECT name, projectId FROM trails WHERE id = 'tr1'")
                assertTrue("the pre-migration trail row must survive", rs.next())
                assertEquals("Blue Trail", rs.getString(1))
                assertEquals(null, rs.getString(2))
            }
            conn.createStatement().use { st ->
                val rs = st.executeQuery("SELECT name, projectId FROM structures WHERE id = 's1'")
                assertTrue("the pre-migration structure row must survive", rs.next())
                assertEquals("Culvert 1", rs.getString(1))
                assertEquals(null, rs.getString(2))
            }
        }
    }

    // ---- v4 -> v5 ------------------------------------------------------

    private val migrationNow = "2026-12-22T10:00:00.123456Z"

    private fun freshV4Connection(): Connection {
        val conn = freshV3Connection()
        applyMigration3To4(conn)
        return conn
    }

    /** Runs the exact strings [TrailkeeperDb.MIGRATION_4_5] runs, in its order. */
    private fun applyMigration4To5(conn: Connection) {
        conn.createStatement().use { st -> TrailkeeperDb.ADD_COLUMNS_V5.forEach { st.execute(it) } }
        TrailkeeperDb.BACKFILL_CREATED_V5.forEach { sql ->
            conn.prepareStatement(sql).use { ps ->
                ps.setString(1, migrationNow)
                ps.executeUpdate()
            }
        }
        conn.createStatement().use { st -> TrailkeeperDb.BACKFILL_UPDATED_V5.forEach { st.execute(it) } }
    }

    private data class SchemaCol(val name: String, val affinity: String, val notNull: Boolean, val dflt: String?)

    /** Every table of `5.json` -> its columns (name, affinity, NOT NULL, DEFAULT). */
    private fun v5SchemaFromJson(): Map<String, Set<SchemaCol>> {
        val f = File("schemas/com.asnidev.trailkeeperoffgrid.data.local.TrailkeeperDb/5.json")
        assertTrue("5.json must exist at ${f.absolutePath}", f.isFile)
        val db = JsonParser.parseString(f.readText()).asJsonObject.getAsJsonObject("database")
        assertEquals(5, db.get("version").asInt)
        return db.getAsJsonArray("entities").associate { e ->
            val o = e.asJsonObject
            o.get("tableName").asString to o.getAsJsonArray("fields").map { fe ->
                val c = fe.asJsonObject
                SchemaCol(
                    name = c.get("columnName").asString,
                    affinity = c.get("affinity").asString,
                    notNull = c.get("notNull").asBoolean,
                    dflt = c.get("defaultValue")?.asString,
                )
            }.toSet()
        }
    }

    private fun schemaColumns(conn: Connection, table: String): Set<SchemaCol> {
        val out = mutableSetOf<SchemaCol>()
        conn.createStatement().use { st ->
            val rs = st.executeQuery("PRAGMA table_info($table)")
            while (rs.next()) {
                out.add(
                    SchemaCol(
                        name = rs.getString("name"),
                        affinity = rs.getString("type"),
                        notNull = rs.getInt("notnull") == 1,
                        dflt = rs.getString("dflt_value"),
                    )
                )
            }
        }
        return out
    }

    @Test
    fun migrate4To5_matchesTheExported5JsonSchema_forEveryTable() {
        val expected = v5SchemaFromJson()
        freshV4Connection().use { conn ->
            applyMigration4To5(conn)

            assertEquals(expected.keys, tableNames(conn))
            for ((table, cols) in expected) {
                assertEquals("columns of $table", cols, schemaColumns(conn, table))
            }
        }
    }

    @Test
    fun migrate4To5_backfillsCreatedAtAndUpdatedAt() {
        freshV4Connection().use { conn ->
            conn.createStatement().use { st ->
                st.execute(
                    "INSERT INTO projects (id, organisationId, name, description, activity, status) " +
                        "VALUES ('p1', 'local', 'Blue', '', 'mtb', 'active')"
                )
                st.execute(
                    "INSERT INTO trails (id, organisationId, name, activity, difficulty, status, " +
                        "source, lengthM, geometryJson, projectId) VALUES ('tr1', 'local', 'T', 'mtb', " +
                        "'', 'open', 'walked', 1.0, NULL, 'p1')"
                )
                st.execute(
                    "INSERT INTO structures (id, organisationId, name, structureType, status, " +
                        "geometryJson, nearestTrailId, material, color, installedOn, " +
                        "inspectionIntervalDays, notes, projectId) VALUES ('s1', 'local', 'C', " +
                        "'culvert', 'good', NULL, NULL, '', '', NULL, NULL, '', NULL)"
                )
                val task = "INSERT INTO tasks (id, projectId, organisationId, title, description, " +
                    "taskType, priority, status, geometryJson, nearestTrailId, estimateMin, " +
                    "assigneeIdsJson, photosJson, updatedAt) VALUES "
                st.execute(task + "('t1', 'p1', 'local', 'A', '', '', 'low', 'open', NULL, NULL, NULL, '[]', '[]', '2026-01-02T00:00:00Z')")
                st.execute(task + "('t2', 'p1', 'local', 'B', '', '', 'low', 'open', NULL, NULL, NULL, '[]', '[]', '')")
                st.execute(
                    "INSERT INTO segment_work (id, projectId, jobTypeId, trailId, quantity, unit, " +
                        "quantitySource, startedAt, endedAt, activeSeconds, crewSize, equipmentJson, " +
                        "notes, createdById, personHours, rateMinPerUnit, vsExpectedMinPerUnit) VALUES " +
                        "('sw1', 'p1', NULL, NULL, 1.0, 'hours', 'manual', '2026-03-04T05:06:07Z', NULL, " +
                        "60, 1, '[]', '', NULL, 0.0, NULL, NULL)"
                )
                val track = "INSERT INTO tracks (id, projectId, name, activity, source, startedAt, " +
                    "endedAt, movingSeconds, lengthM, pointCount, geometryJson, recordedById) VALUES "
                st.execute(track + "('k1', 'p1', 'R', 'mtb', 'recorded', '2026-05-06T07:08:09Z', NULL, 0, 0.0, 0, NULL, NULL)")
                st.execute(track + "('k2', 'p1', 'R', 'mtb', 'imported', NULL, NULL, 0, 0.0, 0, NULL, NULL)")
                val report = "INSERT INTO trail_reports (id, organisationId, projectId, status, kind, " +
                    "severity, note, geometryJson, nearestTrailId, photosJson, reportedById, createdAt, " +
                    "resolvedAt) VALUES "
                st.execute(report + "('r1', 'local', NULL, 'caution', 'other', 'low', '', NULL, NULL, '[]', NULL, '2026-07-01T00:00:00Z', NULL)")
                st.execute(report + "('r2', 'local', NULL, 'caution', 'other', 'low', '', NULL, NULL, '[]', NULL, '2026-07-01T00:00:00Z', '2026-07-02T00:00:00Z')")
            }

            applyMigration4To5(conn)

            fun row(sql: String): Pair<String?, String?> = conn.createStatement().use { st ->
                val rs = st.executeQuery(sql)
                assertTrue("row for: $sql", rs.next())
                rs.getString(1) to rs.getString(2)
            }
            val nowPair = migrationNow to migrationNow
            assertEquals(nowPair, row("SELECT createdAt, updatedAt FROM projects WHERE id = 'p1'"))
            assertEquals(nowPair, row("SELECT createdAt, updatedAt FROM trails WHERE id = 'tr1'"))
            assertEquals(nowPair, row("SELECT createdAt, updatedAt FROM structures WHERE id = 's1'"))
            assertEquals(
                "2026-01-02T00:00:00Z" to "2026-01-02T00:00:00Z",
                row("SELECT createdAt, updatedAt FROM tasks WHERE id = 't1'"),
            )
            assertEquals(nowPair, row("SELECT createdAt, updatedAt FROM tasks WHERE id = 't2'"))
            assertEquals(
                "2026-03-04T05:06:07Z" to "2026-03-04T05:06:07Z",
                row("SELECT createdAt, updatedAt FROM segment_work WHERE id = 'sw1'"),
            )
            assertEquals(
                "2026-05-06T07:08:09Z" to "2026-05-06T07:08:09Z",
                row("SELECT createdAt, updatedAt FROM tracks WHERE id = 'k1'"),
            )
            assertEquals(nowPair, row("SELECT createdAt, updatedAt FROM tracks WHERE id = 'k2'"))
            assertEquals(
                "2026-07-01T00:00:00Z" to "2026-07-01T00:00:00Z",
                row("SELECT createdAt, updatedAt FROM trail_reports WHERE id = 'r1'"),
            )
            assertEquals(
                "2026-07-01T00:00:00Z" to "2026-07-02T00:00:00Z",
                row("SELECT createdAt, updatedAt FROM trail_reports WHERE id = 'r2'"),
            )
            // Existing data stays as it was.
            assertEquals("Blue" to "p1", row("SELECT name, id FROM projects WHERE id = 'p1'"))
            assertEquals("p1" to "T", row("SELECT projectId, name FROM trails WHERE id = 'tr1'"))
        }
    }

    @Test
    fun migrate4To5_newRowsWithoutTimestampsGetTheEmptyDefault() {
        freshV4Connection().use { conn ->
            applyMigration4To5(conn)
            conn.createStatement().use { st ->
                st.execute(
                    "INSERT INTO projects (id, organisationId, name, description, activity, status) " +
                        "VALUES ('p9', 'local', 'X', '', 'mtb', 'active')"
                )
                val rs = st.executeQuery("SELECT createdAt, updatedAt FROM projects WHERE id = 'p9'")
                assertTrue(rs.next())
                assertEquals("", rs.getString(1))
                assertEquals("", rs.getString(2))
            }
        }
    }

    // ---- helpers ------------------------------------------------------

    private fun tableNames(conn: Connection): Set<String> {
        val out = mutableSetOf<String>()
        conn.createStatement().use { st ->
            val rs = st.executeQuery(
                "SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'"
            )
            while (rs.next()) out.add(rs.getString(1))
        }
        return out
    }

    private data class Col(val name: String, val type: String, val notNull: Boolean, val pk: Int)

    private fun columnInfo(conn: Connection, table: String): List<Col> {
        val out = mutableListOf<Col>()
        conn.createStatement().use { st ->
            val rs = st.executeQuery("PRAGMA table_info($table)")
            while (rs.next()) {
                out.add(
                    Col(
                        name = rs.getString("name"),
                        type = rs.getString("type"),
                        notNull = rs.getInt("notnull") == 1,
                        pk = rs.getInt("pk"),
                    )
                )
            }
        }
        return out
    }

    private companion object {
        val V1_CREATE_TABLE: Map<String, String> = mapOf(
            "projects" to "CREATE TABLE IF NOT EXISTS `projects` (`id` TEXT NOT NULL, `organisationId` TEXT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `activity` TEXT NOT NULL, `status` TEXT NOT NULL, PRIMARY KEY(`id`))",
            "trails" to "CREATE TABLE IF NOT EXISTS `trails` (`id` TEXT NOT NULL, `organisationId` TEXT NOT NULL, `name` TEXT NOT NULL, `activity` TEXT NOT NULL, `difficulty` TEXT NOT NULL, `status` TEXT NOT NULL, `source` TEXT NOT NULL, `lengthM` REAL NOT NULL, `geometryJson` TEXT, PRIMARY KEY(`id`))",
            "tasks" to "CREATE TABLE IF NOT EXISTS `tasks` (`id` TEXT NOT NULL, `projectId` TEXT NOT NULL, `organisationId` TEXT NOT NULL, `title` TEXT NOT NULL, `description` TEXT NOT NULL, `taskType` TEXT NOT NULL, `priority` TEXT NOT NULL, `status` TEXT NOT NULL, `geometryJson` TEXT, `nearestTrailId` TEXT, `estimateMin` INTEGER, `assigneeIdsJson` TEXT NOT NULL, `photosJson` TEXT NOT NULL, `updatedAt` TEXT NOT NULL, PRIMARY KEY(`id`))",
            "work_logs" to "CREATE TABLE IF NOT EXISTS `work_logs` (`id` TEXT NOT NULL, `projectId` TEXT NOT NULL, `taskId` TEXT, `trailId` TEXT, `userId` TEXT NOT NULL, `minutes` INTEGER NOT NULL, `workedOn` TEXT NOT NULL, `note` TEXT NOT NULL, `autoFromTask` INTEGER NOT NULL, `updatedAt` TEXT NOT NULL, PRIMARY KEY(`id`))",
            "project_members" to "CREATE TABLE IF NOT EXISTS `project_members` (`projectId` TEXT NOT NULL, `userId` TEXT NOT NULL, `email` TEXT NOT NULL, `name` TEXT NOT NULL, `projectRole` TEXT NOT NULL, PRIMARY KEY(`projectId`, `userId`))",
            "messages" to "CREATE TABLE IF NOT EXISTS `messages` (`id` TEXT NOT NULL, `projectId` TEXT NOT NULL, `taskId` TEXT, `authorId` TEXT, `body` TEXT NOT NULL, `mentionedUserIdsJson` TEXT NOT NULL, `createdAt` TEXT NOT NULL, PRIMARY KEY(`id`))",
            "notifications" to "CREATE TABLE IF NOT EXISTS `notifications` (`id` TEXT NOT NULL, `type` TEXT NOT NULL, `subjectType` TEXT NOT NULL, `subjectId` TEXT NOT NULL, `projectId` TEXT, `actorId` TEXT, `body` TEXT NOT NULL, `createdAt` TEXT NOT NULL, `readAt` TEXT, PRIMARY KEY(`id`))",
            "job_types" to "CREATE TABLE IF NOT EXISTS `job_types` (`id` TEXT NOT NULL, `activity` TEXT NOT NULL, `key` TEXT NOT NULL, `label` TEXT NOT NULL, `unit` TEXT NOT NULL, `defaultCrew` INTEGER NOT NULL, `expectedRate` REAL, `color` TEXT NOT NULL, `sortGroup` TEXT NOT NULL, PRIMARY KEY(`id`))",
            "segment_work" to "CREATE TABLE IF NOT EXISTS `segment_work` (`id` TEXT NOT NULL, `projectId` TEXT NOT NULL, `jobTypeId` TEXT, `trailId` TEXT, `quantity` REAL NOT NULL, `unit` TEXT NOT NULL, `quantitySource` TEXT NOT NULL, `startedAt` TEXT NOT NULL, `endedAt` TEXT, `activeSeconds` INTEGER NOT NULL, `crewSize` INTEGER NOT NULL, `equipmentJson` TEXT NOT NULL, `notes` TEXT NOT NULL, `createdById` TEXT, `personHours` REAL NOT NULL, `rateMinPerUnit` REAL, `vsExpectedMinPerUnit` REAL, PRIMARY KEY(`id`))",
            "structures" to "CREATE TABLE IF NOT EXISTS `structures` (`id` TEXT NOT NULL, `organisationId` TEXT NOT NULL, `name` TEXT NOT NULL, `structureType` TEXT NOT NULL, `status` TEXT NOT NULL, `geometryJson` TEXT, `nearestTrailId` TEXT, `material` TEXT NOT NULL, `color` TEXT NOT NULL, `installedOn` TEXT, `inspectionIntervalDays` INTEGER, `notes` TEXT NOT NULL, PRIMARY KEY(`id`))",
            "inspection_forms" to "CREATE TABLE IF NOT EXISTS `inspection_forms` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `targetType` TEXT NOT NULL, `fieldsJson` TEXT NOT NULL, `version` INTEGER NOT NULL, `isActive` INTEGER NOT NULL, PRIMARY KEY(`id`))",
            "inspections" to "CREATE TABLE IF NOT EXISTS `inspections` (`id` TEXT NOT NULL, `projectId` TEXT NOT NULL, `structureId` TEXT NOT NULL, `formId` TEXT, `formVersion` INTEGER, `inspectorId` TEXT, `inspectedOn` TEXT NOT NULL, `answersJson` TEXT NOT NULL, `risk` TEXT, `condition` TEXT, `notes` TEXT NOT NULL, PRIMARY KEY(`id`))",
            "tracks" to "CREATE TABLE IF NOT EXISTS `tracks` (`id` TEXT NOT NULL, `projectId` TEXT NOT NULL, `name` TEXT NOT NULL, `activity` TEXT NOT NULL, `source` TEXT NOT NULL, `startedAt` TEXT, `endedAt` TEXT, `movingSeconds` INTEGER NOT NULL, `lengthM` REAL NOT NULL, `pointCount` INTEGER NOT NULL, `geometryJson` TEXT, `recordedById` TEXT, PRIMARY KEY(`id`))",
        )

        // Column order + notNull/pk, straight from
        // app/schemas/.../2.json's `trail_reports` entity.
        val EXPECTED_TRAIL_REPORTS_COLUMNS = listOf(
            Col("id", "TEXT", notNull = true, pk = 1),
            Col("organisationId", "TEXT", notNull = true, pk = 0),
            Col("projectId", "TEXT", notNull = false, pk = 0),
            Col("status", "TEXT", notNull = true, pk = 0),
            Col("kind", "TEXT", notNull = true, pk = 0),
            Col("severity", "TEXT", notNull = true, pk = 0),
            Col("note", "TEXT", notNull = true, pk = 0),
            Col("geometryJson", "TEXT", notNull = false, pk = 0),
            Col("nearestTrailId", "TEXT", notNull = false, pk = 0),
            Col("photosJson", "TEXT", notNull = true, pk = 0),
            Col("reportedById", "TEXT", notNull = false, pk = 0),
            Col("createdAt", "TEXT", notNull = true, pk = 0),
            Col("resolvedAt", "TEXT", notNull = false, pk = 0),
        )

        // Column order + notNull/pk, straight from
        // app/schemas/.../3.json's `structure_types` entity.
        val EXPECTED_STRUCTURE_TYPES_COLUMNS = listOf(
            Col("key", "TEXT", notNull = true, pk = 1),
            Col("sortOrder", "INTEGER", notNull = true, pk = 0),
        )
    }
}
