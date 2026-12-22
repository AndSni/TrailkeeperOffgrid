package com.asnidev.trailkeeperoffgrid.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The Trailkeeper Offgrid database. Unlike the original Trailkeeper — where
 * these were a rebuildable cache of a server — this Room database is the
 * **source of truth**: nothing else holds the data. Geometry is kept as the
 * raw GeoJSON string and parsed on demand by the map layer.
 *
 * `organisationId` / `createdBy`-style columns are retained with the local
 * constants in `Identity` so the ported mappers and queries didn't have to
 * change; they carry no real meaning in a single-user app.
 */

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val organisationId: String,
    val name: String,
    val description: String,
    val activity: String,
    val status: String,
    // DB v5: ISO-8601 UTC, set by LocalStore. DEFAULT '' matches the
    // MIGRATION_4_5 ALTER TABLE, so Room's schema check passes.
    @ColumnInfo(defaultValue = "") val createdAt: String = "",
    @ColumnInfo(defaultValue = "") val updatedAt: String = "",
)

@Entity(tableName = "trails")
data class TrailEntity(
    @PrimaryKey val id: String,
    val organisationId: String,
    // Which project this trail was created in, if any - a soft link (not a
    // foreign key) the same way TrailReportEntity.projectId works: the trail
    // stays org-wide/shared and outlives the project, but the map's
    // "This project" scope uses it as rule A. Null for anything created
    // before this field existed, or via the org-wide backup/restore import.
    val projectId: String?,
    val name: String,
    val activity: String,
    val difficulty: String,
    val status: String,
    val source: String,
    val lengthM: Double,
    val geometryJson: String?,
    // DB v5: ISO-8601 UTC, set by LocalStore. DEFAULT '' matches the
    // MIGRATION_4_5 ALTER TABLE, so Room's schema check passes.
    @ColumnInfo(defaultValue = "") val createdAt: String = "",
    @ColumnInfo(defaultValue = "") val updatedAt: String = "",
)

@Entity(tableName = "tasks")
data class TaskEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val organisationId: String,
    val title: String,
    val description: String,
    val taskType: String,
    val priority: String,
    val status: String,
    val geometryJson: String?,
    val nearestTrailId: String?,
    val estimateMin: Int?,
    val assigneeIdsJson: String, // JSON array of user ids
    val photosJson: String, // JSON array of {id, caption, url}
    // The server version this row reflects - sent as base_updated_at when an
    // offline edit is pushed, so the server can detect a stale write. Empty
    // for a row that only exists locally (not yet pushed).
    val updatedAt: String,
    // DB v5 (see ProjectEntity.createdAt).
    @ColumnInfo(defaultValue = "") val createdAt: String = "",
)

@Entity(tableName = "work_logs")
data class WorkLogEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val taskId: String?,
    val trailId: String?,
    val userId: String,
    val minutes: Int,
    val workedOn: String,
    val note: String,
    val autoFromTask: Boolean,
    val updatedAt: String,
)

@Entity(tableName = "project_members", primaryKeys = ["projectId", "userId"])
data class ProjectMemberEntity(
    val projectId: String,
    val userId: String,
    val email: String,
    val name: String,
    val projectRole: String,
)

@Entity(tableName = "messages")
data class MessageEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val taskId: String?, // null = the project's own thread
    val authorId: String?,
    val body: String,
    val mentionedUserIdsJson: String,
    val createdAt: String,
)

@Entity(tableName = "notifications")
data class NotificationEntity(
    @PrimaryKey val id: String,
    val type: String,
    val subjectType: String,
    val subjectId: String,
    val projectId: String?,
    val actorId: String?,
    val body: String,
    val createdAt: String,
    val readAt: String?,
)

/** Org-wide taxonomy: how a kind of trail work is measured (BLUEPRINT sec 10). */
@Entity(tableName = "job_types")
data class JobTypeEntity(
    @PrimaryKey val id: String,
    val activity: String,
    val key: String,
    val label: String,
    val unit: String, // hours | km | m2 | count
    val defaultCrew: Int,
    val expectedRate: Double?, // minutes per unit
    val color: String,
    val sortGroup: String,
)

/** One timed piece of work. Derived numbers (person-hours, rate, delta) come
 * pre-computed from the server; the rollup view fetches fresh from the API. */
@Entity(tableName = "segment_work")
data class SegmentWorkEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val jobTypeId: String?,
    val trailId: String?,
    val quantity: Double,
    val unit: String,
    val quantitySource: String,
    val startedAt: String,
    val endedAt: String?,
    val activeSeconds: Int,
    val crewSize: Int,
    val equipmentJson: String,
    val notes: String,
    val createdById: String?,
    val personHours: Double,
    val rateMinPerUnit: Double?,
    val vsExpectedMinPerUnit: Double?,
    // DB v5: ISO-8601 UTC, set by LocalStore. DEFAULT '' matches the
    // MIGRATION_4_5 ALTER TABLE, so Room's schema check passes.
    @ColumnInfo(defaultValue = "") val createdAt: String = "",
    @ColumnInfo(defaultValue = "") val updatedAt: String = "",
)

/** Built asset on the network (culvert, bridge, sign, ...). Org-wide like a
 * trail; geometry kept as raw GeoJSON for the map layer. */
@Entity(tableName = "structures")
data class StructureEntity(
    @PrimaryKey val id: String,
    val organisationId: String,
    // Soft link to the project this structure was created in - see
    // TrailEntity.projectId for why it's nullable and not a foreign key.
    val projectId: String?,
    val name: String,
    val structureType: String,
    val status: String,
    val geometryJson: String?,
    val nearestTrailId: String?,
    val material: String,
    val color: String,
    val installedOn: String?,
    val inspectionIntervalDays: Int?,
    val notes: String,
    // DB v5: ISO-8601 UTC, set by LocalStore. DEFAULT '' matches the
    // MIGRATION_4_5 ALTER TABLE, so Room's schema check passes.
    @ColumnInfo(defaultValue = "") val createdAt: String = "",
    @ColumnInfo(defaultValue = "") val updatedAt: String = "",
)

/**
 * The editable structure-type taxonomy shown in "Add/edit structure" and
 * managed from Settings → Structure types. [key] is what's actually stored
 * in [StructureEntity.structureType] (so renaming cascades: the row's key
 * changes and every structure using the old key is updated to match).
 * `"other"` is a permanent, undeletable fallback - deleting a type
 * reassigns its structures to `"other"` rather than leaving them dangling.
 * Added in DB v3.
 */
@Entity(tableName = "structure_types")
data class StructureTypeEntity(
    @PrimaryKey val key: String,
    val sortOrder: Int,
)

/** A reusable JSON-schema inspection questionnaire (org-wide, versioned).
 * [fieldsJson] is the serialized list of InspectionFieldDto. */
@Entity(tableName = "inspection_forms")
data class InspectionFormEntity(
    @PrimaryKey val id: String,
    val name: String,
    val targetType: String,
    val fieldsJson: String,
    val version: Int,
    val isActive: Boolean,
)

/** One filled-in form against one structure, in a project's context.
 * [answersJson] is the serialized answers object. */
@Entity(tableName = "inspections")
data class InspectionEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val structureId: String,
    val formId: String?,
    val formVersion: Int?,
    val inspectorId: String?,
    val inspectedOn: String,
    val answersJson: String,
    val risk: String?,
    val condition: String?,
    val notes: String,
)

/**
 * A trail-condition report — the "monitoring" half of the app, decoupled
 * from a [TaskEntity] (which is planned work). Log what you find on the
 * trail whether or not anyone will fix it: a blowdown, a washout, a
 * bridge out. Point geometry, org-wide like a structure. Added in DB v2.
 */
@Entity(tableName = "trail_reports")
data class TrailReportEntity(
    @PrimaryKey val id: String,
    val organisationId: String,
    val projectId: String?,          // the project it was logged from, if any
    val status: String,              // passable | caution | impassable
    val kind: String,                // blowdown | washout | bridge | overgrown | erosion | sign | drainage | other
    val severity: String,            // low | medium | high
    val note: String,
    val geometryJson: String?,       // GeoJSON Point
    val nearestTrailId: String?,
    val photosJson: String,          // JSON array of {id, caption, url}
    val reportedById: String?,
    val createdAt: String,
    val resolvedAt: String?,         // set when the condition is cleared
    // DB v5 (see ProjectEntity.createdAt).
    @ColumnInfo(defaultValue = "") val updatedAt: String = "",
)

/** A recorded or imported GPX route. Geometry kept as raw GeoJSON for the
 * map; the per-point detail lives only on the server (fetch via GPX). */
@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val name: String,
    val activity: String,
    val source: String,
    val startedAt: String?,
    val endedAt: String?,
    val movingSeconds: Int,
    val lengthM: Double,
    val pointCount: Int,
    val geometryJson: String?,
    val recordedById: String?,
    // DB v5: ISO-8601 UTC, set by LocalStore. DEFAULT '' matches the
    // MIGRATION_4_5 ALTER TABLE, so Room's schema check passes.
    @ColumnInfo(defaultValue = "") val createdAt: String = "",
    @ColumnInfo(defaultValue = "") val updatedAt: String = "",
)
