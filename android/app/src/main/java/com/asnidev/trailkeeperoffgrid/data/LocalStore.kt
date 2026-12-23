package com.asnidev.trailkeeperoffgrid.data

import android.content.Context
import androidx.room.withTransaction
import com.asnidev.trailkeeperoffgrid.data.local.InspectionEntity
import com.asnidev.trailkeeperoffgrid.data.local.InspectionFormEntity
import com.asnidev.trailkeeperoffgrid.data.local.JobTypeEntity
import com.asnidev.trailkeeperoffgrid.data.local.MessageEntity
import com.asnidev.trailkeeperoffgrid.data.local.ProjectEntity
import com.asnidev.trailkeeperoffgrid.data.local.SegmentWorkEntity
import com.asnidev.trailkeeperoffgrid.data.local.StructureEntity
import com.asnidev.trailkeeperoffgrid.data.local.StructureTypeEntity
import com.asnidev.trailkeeperoffgrid.data.local.TaskEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrackEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailkeeperDb
import com.asnidev.trailkeeperoffgrid.model.InspectionCreateRequest
import com.asnidev.trailkeeperoffgrid.model.InspectionFieldDto
import com.asnidev.trailkeeperoffgrid.model.RollupDto
import com.asnidev.trailkeeperoffgrid.model.RollupGroupDto
import com.asnidev.trailkeeperoffgrid.model.SegmentWorkCreateRequest
import com.asnidev.trailkeeperoffgrid.model.StructureCreateRequest
import com.asnidev.trailkeeperoffgrid.model.StructurePatchRequest
import com.asnidev.trailkeeperoffgrid.model.TrackCreateRequest
import com.asnidev.trailkeeperoffgrid.model.TrackDto
import com.asnidev.trailkeeperoffgrid.model.TrackPointDto
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun nowIso(): String = Instant.now().toString()

/** A time-ordered id so lists stay in creation order without a server. */
private fun newId(): String {
    val ts = System.currentTimeMillis().toString(16).padStart(12, '0')
    return ts + "-" + UUID.randomUUID().toString().substring(0, 12)
}

/**
 * The single writer for Trailkeeper Offgrid. Replaces Trailkeeper's
 * `SyncRepository`: there is no server, no outbox and no `change_log`, so
 * every call just writes Room (the source of truth) and returns. Values the
 * backend used to derive with PostGIS — line length, polygon area,
 * nearest-trail attach, productivity rollups — are computed here via [Geo].
 *
 * The read side stays where it was: ViewModels observe the DAO `Flow`s
 * directly.
 */
object LocalStore {
    private val db get() = TrailkeeperDb.db
    private val gson = Gson()
    private lateinit var appContext: Context

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    // ---- projects ---------------------------------------------------------

    suspend fun createProject(name: String, activity: String): String {
        val id = newId()
        val now = nowIso()
        db.projectDao().upsert(
            ProjectEntity(
                id = id,
                organisationId = Identity.ORG_ID,
                name = name.trim().ifBlank { "Project" },
                description = "",
                activity = activity.ifBlank { "mtb" },
                status = "active",
                createdAt = now,
                updatedAt = now,
            )
        )
        return id
    }

    suspend fun renameProject(id: String, name: String) {
        val p = db.projectDao().getById(id) ?: return
        db.projectDao().upsert(p.copy(name = name.trim().ifBlank { p.name }, updatedAt = nowIso()))
    }

    /** Rename and/or change the activity (long-press a project card → Edit). */
    suspend fun editProject(id: String, name: String, activity: String) {
        val p = db.projectDao().getById(id) ?: return
        db.projectDao().upsert(
            p.copy(
                name = name.trim().ifBlank { p.name },
                activity = activity.trim().ifBlank { p.activity },
                updatedAt = nowIso(),
            )
        )
    }

    suspend fun deleteProject(id: String) {
        db.withTransaction {
            db.taskDao().deleteForProject(id)
            db.workLogDao().deleteForProject(id)
            db.messageDao().deleteForProject(id)
            db.segmentWorkDao().deleteForProject(id)
            db.inspectionDao().deleteForProject(id)
            db.trackDao().deleteForProject(id)
            db.projectMemberDao().deleteForProject(id)
            // Trail reports are the monitoring layer, org-wide like trails
            // and structures - detach rather than delete, same reasoning.
            db.trailReportDao().clearProjectId(id, nowIso())
            db.projectDao().deleteById(id)
        }
    }

    // ---- tasks ----------------------------------------------------------

    suspend fun createTask(
        projectId: String,
        title: String,
        priority: String,
        lat: Double? = null,
        lon: Double? = null,
    ): String {
        val id = newId()
        val geometry = if (lat != null && lon != null) Geo.pointJson(lat, lon) else null
        val nearest =
            if (lat != null && lon != null)
                Geo.nearestTrailId(lat, lon, db.trailDao().listForOrg(Identity.ORG_ID))
            else null
        val now = nowIso()
        db.taskDao().upsert(
            TaskEntity(
                id = id,
                projectId = projectId,
                organisationId = Identity.ORG_ID,
                title = title.trim(),
                description = "",
                taskType = "",
                priority = priority,
                status = "open",
                geometryJson = geometry,
                nearestTrailId = nearest,
                estimateMin = null,
                assigneeIdsJson = "[]",
                photosJson = "[]",
                updatedAt = now,
                createdAt = now,
            )
        )
        return id
    }

    /** Alias kept for the route-recording "mark spot" caller. */
    suspend fun createTaskAt(
        projectId: String,
        title: String,
        priority: String,
        lat: Double,
        lon: Double,
    ): String = createTask(projectId, title, priority, lat, lon)

    suspend fun setTaskStatus(taskId: String, status: String) {
        val t = db.taskDao().getById(taskId) ?: return
        db.taskDao().upsert(t.copy(status = status, updatedAt = nowIso()))
        if (status == "done" || status == "closed") maybeAutoWorkLog(t)
    }

    suspend fun editTask(taskId: String, title: String, description: String, priority: String) {
        val t = db.taskDao().getById(taskId) ?: return
        db.taskDao().upsert(
            t.copy(
                title = title.trim().ifBlank { t.title },
                description = description.trim(),
                priority = priority,
                updatedAt = nowIso(),
            )
        )
    }

    suspend fun moveTask(taskId: String, lat: Double, lon: Double) {
        val t = db.taskDao().getById(taskId) ?: return
        val nearest = Geo.nearestTrailId(lat, lon, db.trailDao().listForOrg(Identity.ORG_ID))
        db.taskDao().upsert(
            t.copy(
                geometryJson = Geo.pointJson(lat, lon),
                nearestTrailId = nearest,
                updatedAt = nowIso(),
            )
        )
    }

    suspend fun deleteTask(taskId: String) {
        db.withTransaction {
            db.messageDao().deleteForTask(taskId)
            db.notificationDao().deleteForTask(taskId)
            db.workLogDao().detachFromTask(taskId, nowIso())
            deleteTaskPhotoFiles(taskId)
            db.taskDao().deleteById(taskId)
        }
    }

    private suspend fun maybeAutoWorkLog(task: TaskEntity) {
        // Mirrors the backend's "auto work log on completion" convenience:
        // one zero-minute entry the user can edit later. Skipped if one
        // already exists for this task.
        // (Left minimal for P1 — a real estimate-based minutes value is a
        // later slice.)
    }

    // ---- task photos (local files) ------------------------------------

    private fun photosRoot(): File =
        File(appContext.getExternalFilesDir(null), "photos").apply { mkdirs() }

    /** Report folders are "report-<id>" in the same root, so a task id with
     * that prefix (from a crafted share) could reach a report's photos. */
    fun taskPhotoDir(taskId: String): File {
        require(!taskId.startsWith("report-", ignoreCase = true)) { "Bad task id" }
        return photoSubdir(taskId)
    }

    /** A folder directly inside [photosRoot]. Task and report ids can come
     * from a restored backup or a shared bundle, so an id such as ".." or
     * "a/../.." must not point outside the photos folder (a task delete
     * would then delete that folder recursively). An id such as
     * "x/../<otherId>" must not reach an other item's folder. */
    private fun photoSubdir(name: String): File {
        val dir = requireNotNull(ZipSafety.directChild(photosRoot(), name)) { "Bad photo folder name" }
        return dir.apply { mkdirs() }
    }

    /** Deletes a source JPEG only if it is a file inside the cache folder. */
    private fun deleteIfInCache(f: File) {
        runCatching {
            val cache = appContext.cacheDir.canonicalPath + File.separator
            val c = f.canonicalFile
            if (c.isFile && c.path.startsWith(cache)) c.delete()
        }
    }

    /** The photo folder of task [taskId] (photos/<taskId>/), or null for an
     * id that cannot be one folder there. Does not create the folder. */
    fun taskPhotoFolder(taskId: String): File? =
        if (taskId.startsWith("report-", ignoreCase = true)) null else photoFolderOrNull(taskId)

    /** The photo folder of trail report [reportId] (photos/report-<id>/), or
     * null for a bad id. Does not create the folder. */
    fun reportPhotoFolder(reportId: String): File? = photoFolderOrNull("report-$reportId")

    private fun photoFolderOrNull(name: String): File? =
        ZipSafety.directChild(File(appContext.getExternalFilesDir(null), "photos"), name)

    /** Move an already-compressed JPEG into the task's photo folder and
     * record it in `photos_json`. */
    suspend fun addTaskPhoto(taskId: String, jpeg: File, caption: String = ""): Unit =
        withContext(Dispatchers.IO) {
            val t = db.taskDao().getById(taskId) ?: return@withContext
            // A bad id (an old row from before the key check) gets no photo.
            val dir = runCatching { taskPhotoDir(taskId) }.getOrNull() ?: return@withContext
            val photoId = newId()
            val dest = File(dir, "$photoId.jpg")
            jpeg.copyTo(dest, overwrite = true)
            deleteIfInCache(jpeg)
            val arr = JsonParser.parseString(t.photosJson.ifBlank { "[]" }).asJsonArray
            val obj = com.google.gson.JsonObject().apply {
                addProperty("id", photoId)
                addProperty("caption", caption)
                addProperty("url", dest.absolutePath)
            }
            arr.add(obj)
            db.taskDao().upsert(t.copy(photosJson = arr.toString(), updatedAt = nowIso()))
        }

    suspend fun deleteTaskPhoto(taskId: String, photoId: String): Unit =
        withContext(Dispatchers.IO) {
            val t = db.taskDao().getById(taskId) ?: return@withContext
            val arr = JsonParser.parseString(t.photosJson.ifBlank { "[]" }).asJsonArray
            val kept = com.google.gson.JsonArray()
            arr.forEach { el ->
                val o = el as? com.google.gson.JsonObject ?: return@forEach
                if (o.get("id")?.asString == photoId) {
                    // Delete only a file inside this task's own folder.
                    o.get("url")?.asString?.let { url ->
                        runCatching {
                            if (ShareImportRules.isInsideDir(url, taskPhotoDir(taskId))) File(url).delete()
                        }
                    }
                } else {
                    kept.add(o)
                }
            }
            db.taskDao().upsert(t.copy(photosJson = kept.toString(), updatedAt = nowIso()))
        }

    private fun deleteTaskPhotoFiles(taskId: String) {
        runCatching { taskPhotoDir(taskId).deleteRecursively() }
    }

    /** Settings → "clear photos of completed tasks": drop the image files and
     * the `photos_json` entries for done/closed tasks, keeping the task rows
     * and all other data. Returns (tasks touched, files removed, bytes freed). */
    suspend fun purgeDoneTaskPhotos(olderThanIso: String? = null): Triple<Int, Int, Long> =
        withContext(Dispatchers.IO) {
            var tasks = 0
            var files = 0
            var bytes = 0L
            val done = db.taskDao().listByStatuses(listOf("done", "closed"))
            for (t in done) {
                if (olderThanIso != null && t.updatedAt > olderThanIso) continue
                val arr = runCatching {
                    JsonParser.parseString(t.photosJson.ifBlank { "[]" }).asJsonArray
                }.getOrNull() ?: continue
                if (arr.size() == 0) continue
                // Delete only files inside this task's own folder.
                val dir = taskPhotoFolder(t.id)
                arr.forEach { el ->
                    (el as? com.google.gson.JsonObject)?.get("url")?.takeIf { it.isJsonPrimitive }?.asString?.let { path ->
                        if (dir == null || !ShareImportRules.isInsideDir(path, dir)) return@let
                        val f = File(path)
                        if (f.exists()) { bytes += f.length(); if (f.delete()) files++ }
                    }
                }
                db.taskDao().upsert(t.copy(photosJson = "[]"))
                tasks++
            }
            Triple(tasks, files, bytes)
        }

    // ---- messages (per-project / per-task notebook) -----------------

    suspend fun postMessage(projectId: String, taskId: String?, body: String) {
        db.messageDao().upsert(
            MessageEntity(
                id = newId(),
                projectId = projectId,
                taskId = taskId,
                authorId = Identity.USER_ID,
                body = body,
                mentionedUserIdsJson = "[]",
                createdAt = nowIso(),
            )
        )
    }

    suspend fun deleteMessage(id: String) = db.messageDao().deleteById(id)

    // ---- trails (org-wide) -------------------------------------------

    suspend fun createTrail(
        name: String,
        activity: String,
        points: List<Pair<Double, Double>>,
        source: String = "walked",
        projectId: String? = null,
    ): String {
        require(points.size >= 2) { "A trail needs at least two points" }
        val id = newId()
        val now = nowIso()
        db.trailDao().upsert(
            TrailEntity(
                id = id,
                organisationId = Identity.ORG_ID,
                projectId = projectId,
                name = name.trim().ifBlank { "Trail" },
                activity = activity.ifBlank { "mtb" },
                difficulty = "",
                status = "open",
                source = source,
                lengthM = Geo.lineLengthM(points),
                // Too many points make a row near the SQLite CursorWindow limit.
                geometryJson = Geo.lineStringJson(Geo.decimate(points)),
                createdAt = now,
                updatedAt = now,
            )
        )
        return id
    }

    suspend fun deleteTrail(id: String) = db.trailDao().deleteById(id)

    /** Manually attach/detach a trail to a project - the escape hatch for a
     * trail that predates the projectId field, or one that was created
     * elsewhere but genuinely belongs here too (map's "This project" scope
     * rule A). [projectId] null detaches it back to unassigned. */
    suspend fun setTrailProject(id: String, projectId: String?) {
        val t = db.trailDao().getById(id) ?: return
        db.trailDao().upsert(t.copy(projectId = projectId, updatedAt = nowIso()))
    }

    // ---- structures (org-wide) -------------------------------------

    suspend fun createStructure(req: StructureCreateRequest): String {
        val id = newId()
        val geometry = if (req.lat != null && req.lon != null) Geo.pointJson(req.lat, req.lon) else null
        val nearest =
            if (req.lat != null && req.lon != null)
                Geo.nearestTrailId(req.lat, req.lon, db.trailDao().listForOrg(Identity.ORG_ID))
            else null
        val now = nowIso()
        db.structureDao().upsert(
            StructureEntity(
                id = id,
                organisationId = Identity.ORG_ID,
                projectId = req.projectId,
                name = req.name.trim().ifBlank { "Structure" },
                structureType = req.structureType,
                status = req.status,
                geometryJson = geometry,
                nearestTrailId = nearest,
                material = req.material,
                color = req.color,
                installedOn = null,
                inspectionIntervalDays = null,
                notes = req.notes,
                createdAt = now,
                updatedAt = now,
            )
        )
        return id
    }

    /** Manually attach/detach a structure to a project - same escape hatch
     * as [setTrailProject], for the same reason. */
    suspend fun setStructureProject(id: String, projectId: String?) {
        val s = db.structureDao().getById(id) ?: return
        db.structureDao().upsert(s.copy(projectId = projectId, updatedAt = nowIso()))
    }

    suspend fun updateStructure(id: String, req: StructurePatchRequest) {
        val s = db.structureDao().getById(id) ?: return
        val movedGeom =
            if (req.lat != null && req.lon != null) Geo.pointJson(req.lat, req.lon) else s.geometryJson
        val movedNearest =
            if (req.lat != null && req.lon != null)
                Geo.nearestTrailId(req.lat, req.lon, db.trailDao().listForOrg(Identity.ORG_ID))
            else s.nearestTrailId
        db.structureDao().upsert(
            s.copy(
                name = req.name?.trim()?.ifBlank { s.name } ?: s.name,
                structureType = req.structureType ?: s.structureType,
                status = req.status ?: s.status,
                material = req.material ?: s.material,
                color = req.color ?: s.color,
                notes = req.notes ?: s.notes,
                geometryJson = movedGeom,
                nearestTrailId = movedNearest,
                updatedAt = nowIso(),
            )
        )
    }

    suspend fun deleteStructure(id: String) = db.structureDao().deleteById(id)

    // ---- structure-type taxonomy ------------------------------------

    private fun slugifyTypeKey(label: String): String =
        // Max 64 characters: a longer key would not survive a restore
        // (see isValidTypeKey).
        label.trim().lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(64).trim('_')

    suspend fun addStructureType(label: String) {
        val key = slugifyTypeKey(label)
        require(key.isNotBlank()) { "Type name can't be empty" }
        require(db.structureTypeDao().getByKey(key) == null) { "\"$label\" already exists" }
        val next = (db.structureTypeDao().maxSortOrder() ?: -1) + 1
        db.structureTypeDao().upsert(StructureTypeEntity(key, next))
    }

    /** F10 repair: adds defaults (empty table), "other" and every key used
     * by a structure that is missing from the type list. */
    suspend fun ensureStructureTypes(): Int =
        db.withTransaction { StructureTypeRepair.ensure(db) }

    /** Returns the key of the type with this name; adds it if missing. */
    suspend fun ensureStructureType(label: String): String {
        val key = slugifyTypeKey(label)
        require(key.isNotBlank()) { "Type name can't be empty" }
        if (db.structureTypeDao().getByKey(key) != null) return key
        val next = (db.structureTypeDao().maxSortOrder() ?: -1) + 1
        db.structureTypeDao().upsert(StructureTypeEntity(key, next))
        return key
    }

    /** Renaming changes the stable key too, so it cascades to every
     * structure currently using the old one. */
    suspend fun renameStructureType(oldKey: String, label: String) {
        require(oldKey != "other") { "\"Other\" can't be renamed" }
        val newKey = slugifyTypeKey(label)
        require(newKey.isNotBlank()) { "Type name can't be empty" }
        if (newKey == oldKey) return
        require(db.structureTypeDao().getByKey(newKey) == null) { "\"$label\" already exists" }
        val row = db.structureTypeDao().getByKey(oldKey) ?: return
        db.withTransaction {
            db.structureDao().renameType(oldKey, newKey, nowIso())
            db.structureTypeDao().deleteByKey(oldKey)
            db.structureTypeDao().upsert(
                StructureTypeEntity(newKey, row.sortOrder)
            )
        }
    }

    /** Its structures fall back to "other" rather than being left with a
     * type that no longer exists in the taxonomy. */
    suspend fun deleteStructureType(key: String) {
        require(key != "other") { "\"Other\" can't be deleted" }
        db.withTransaction {
            db.structureDao().renameType(key, "other", nowIso())
            db.structureTypeDao().deleteByKey(key)
        }
    }

    // ---- job-type editor ---------------------------------------------

    private suspend fun checkJobType(
        id: String?,
        label: String,
        unit: String,
        defaultCrew: Int,
        expectedRate: Double?,
    ) {
        val others = db.jobTypeDao().listAll().filter { it.id != id }.map { it.label }
        JobTypeRules.check(label, unit, defaultCrew, expectedRate, others)
            ?.let { throw IllegalArgumentException(it) }
    }

    /** Adds a job type; returns its id. Throws [IllegalArgumentException] on bad input. */
    suspend fun addJobType(label: String, unit: String, defaultCrew: Int, expectedRate: Double?): String {
        checkJobType(null, label, unit, defaultCrew, expectedRate)
        val id = newId()
        db.jobTypeDao().upsert(
            JobTypeEntity(
                id = id,
                activity = "",
                key = JobTypeRules.slug(label).ifEmpty { "custom" },
                label = label.trim(),
                unit = unit,
                defaultCrew = defaultCrew,
                expectedRate = expectedRate,
                color = JobTypeRules.colorFor(db.jobTypeDao().count()),
                sortGroup = "custom",
            )
        )
        return id
    }

    /** Existing work records keep their own unit and quantity. */
    suspend fun updateJobType(
        id: String,
        label: String,
        unit: String,
        defaultCrew: Int,
        expectedRate: Double?,
    ) {
        val row = db.jobTypeDao().getById(id) ?: throw IllegalArgumentException("Job type not found")
        checkJobType(id, label, unit, defaultCrew, expectedRate)
        db.jobTypeDao().upsert(
            row.copy(label = label.trim(), unit = unit, defaultCrew = defaultCrew, expectedRate = expectedRate)
        )
    }

    /** Its work records move to "general" (General trail work), which stays. */
    suspend fun deleteJobType(id: String) {
        require(id != JobTypeRules.GENERAL_ID) { "\"General trail work\" can't be deleted" }
        db.withTransaction {
            ensureGeneralJobType()
            db.segmentWorkDao().reassignJobType(id, JobTypeRules.GENERAL_ID, nowIso())
            db.jobTypeDao().deleteById(id)
        }
    }

    private suspend fun ensureGeneralJobType() {
        if (db.jobTypeDao().getById(JobTypeRules.GENERAL_ID) == null) {
            DefaultJobTypes.seed().firstOrNull { it.id == JobTypeRules.GENERAL_ID }
                ?.let { db.jobTypeDao().upsert(it) }
        }
    }

    // ---- inspection forms --------------------------------------------

    /**
     * Creates ([id] null) or updates a form; returns its id. An update with
     * changed fields increments `version`. Throws [IllegalArgumentException]
     * with the rule error on bad input.
     */
    suspend fun saveInspectionForm(
        id: String?,
        name: String,
        targetType: String,
        fields: List<InspectionFieldDto>,
    ): String {
        val clean = InspectionFormRules.normalize(fields)
        InspectionFormRules.check(name, targetType, clean)?.let { throw IllegalArgumentException(it) }
        val json = gson.toJson(clean)
        InspectionFormRules.checkJson(json)?.let { throw IllegalArgumentException(it) }
        val dao = db.inspectionFormDao()
        if (id == null) {
            val newFormId = newId()
            dao.upsert(
                InspectionFormEntity(newFormId, name.trim(), targetType.trim(), json, 1, true)
            )
            return newFormId
        }
        val old = dao.getById(id) ?: throw IllegalArgumentException("Form not found")
        dao.upsert(
            old.copy(
                name = name.trim(),
                targetType = targetType.trim(),
                fieldsJson = json,
                version = if (json != old.fieldsJson) old.version + 1 else old.version,
            )
        )
        return id
    }

    /** A new active form "<name> (copy)", version 1; returns its id. */
    suspend fun copyInspectionForm(id: String): String {
        val old = db.inspectionFormDao().getById(id) ?: throw IllegalArgumentException("Form not found")
        val suffix = " (copy)"
        val copy = old.copy(
            id = newId(),
            name = old.name.take(InspectionFormRules.MAX_NAME_CHARS - suffix.length).trimEnd() + suffix,
            version = 1,
            isActive = true,
        )
        db.inspectionFormDao().upsert(copy)
        return copy.id
    }

    /** A form with inspections only becomes inactive (old inspections keep their labels); else the row goes. */
    suspend fun deleteInspectionForm(id: String) {
        db.withTransaction {
            val form = db.inspectionFormDao().getById(id) ?: return@withTransaction
            if (db.inspectionDao().countForForm(id) > 0) {
                db.inspectionFormDao().upsert(form.copy(isActive = false))
            } else {
                db.inspectionFormDao().deleteById(id)
            }
        }
    }

    // ---- volunteer-hours CSV ------------------------------------------

    /** Number of work records of the project in the local date range [from]..[to]. */
    suspend fun countHoursRecords(projectId: String, from: LocalDate, to: LocalDate): Int =
        withContext(Dispatchers.Default) {
            HoursCsv.count(db.segmentWorkDao().listForProject(projectId), from, to, ZoneId.systemDefault())
        }

    /** Writes `cache/shares/hours-<project>-<from>-<to>.csv` and returns the file. */
    suspend fun exportHoursCsv(projectId: String, from: LocalDate, to: LocalDate): File {
        require(!from.isAfter(to)) { "From date is after To date" }
        return withContext(Dispatchers.IO) {
            val records = db.segmentWorkDao().listForProject(projectId)
            val jobTypes = db.jobTypeDao().listAll()
            val trails = db.trailDao().listForOrg(Identity.ORG_ID)
            val hourValue = HourValuePrefs.current()
            val dir = File(appContext.cacheDir, "shares").apply { mkdirs() }
            // The project name reads better than its id; fileName() keeps only safe chars.
            val label = db.projectDao().getById(projectId)?.name?.takeIf { it.isNotBlank() } ?: projectId
            val file = File(dir, HoursCsv.fileName(label, from, to))
            try {
                file.bufferedWriter(Charsets.UTF_8).use { w ->
                    HoursCsv.build(records, jobTypes, trails, from, to, ZoneId.systemDefault(), hourValue, w)
                }
            } catch (e: Throwable) {
                file.delete()
                throw e
            }
            file
        }
    }

    // ---- trail-condition reports (P5) ------------------------------

    suspend fun createTrailReport(
        projectId: String?,
        status: String,
        kind: String,
        severity: String,
        note: String,
        lat: Double?,
        lon: Double?,
    ): String {
        val id = newId()
        val geometry = if (lat != null && lon != null) Geo.pointJson(lat, lon) else null
        val nearest =
            if (lat != null && lon != null)
                Geo.nearestTrailId(lat, lon, db.trailDao().listForOrg(Identity.ORG_ID))
            else null
        val now = nowIso()
        db.trailReportDao().upsert(
            com.asnidev.trailkeeperoffgrid.data.local.TrailReportEntity(
                id = id,
                organisationId = Identity.ORG_ID,
                projectId = projectId,
                status = status,
                kind = kind,
                severity = severity,
                note = note.trim(),
                geometryJson = geometry,
                nearestTrailId = nearest,
                photosJson = "[]",
                reportedById = Identity.USER_ID,
                createdAt = now,
                resolvedAt = null,
                updatedAt = now,
            )
        )
        return id
    }

    suspend fun setReportResolved(id: String, resolved: Boolean) {
        val r = db.trailReportDao().getById(id) ?: return
        val now = nowIso()
        db.trailReportDao().upsert(r.copy(resolvedAt = if (resolved) now else null, updatedAt = now))
    }

    suspend fun deleteTrailReport(id: String) {
        db.trailReportDao().deleteById(id)
        deleteReportPhotoFiles(id)
    }

    // ---- report photos (local files) -------------------------------

    private fun reportPhotoDir(reportId: String): File = photoSubdir("report-$reportId")

    /** Same shape as [addTaskPhoto], for a trail-condition report. */
    suspend fun addReportPhoto(reportId: String, jpeg: File, caption: String = ""): Unit =
        withContext(Dispatchers.IO) {
            val r = db.trailReportDao().getById(reportId) ?: return@withContext
            // A bad id (an old row from before the key check) gets no photo.
            val dir = runCatching { reportPhotoDir(reportId) }.getOrNull() ?: return@withContext
            val photoId = newId()
            val dest = File(dir, "$photoId.jpg")
            jpeg.copyTo(dest, overwrite = true)
            deleteIfInCache(jpeg)
            val arr = JsonParser.parseString(r.photosJson.ifBlank { "[]" }).asJsonArray
            val obj = com.google.gson.JsonObject().apply {
                addProperty("id", photoId)
                addProperty("caption", caption)
                addProperty("url", dest.absolutePath)
            }
            arr.add(obj)
            db.trailReportDao().upsert(r.copy(photosJson = arr.toString(), updatedAt = nowIso()))
        }

    suspend fun deleteReportPhoto(reportId: String, photoId: String): Unit =
        withContext(Dispatchers.IO) {
            val r = db.trailReportDao().getById(reportId) ?: return@withContext
            val arr = JsonParser.parseString(r.photosJson.ifBlank { "[]" }).asJsonArray
            val kept = com.google.gson.JsonArray()
            arr.forEach { el ->
                val o = el as? com.google.gson.JsonObject ?: return@forEach
                if (o.get("id")?.asString == photoId) {
                    // Delete only a file inside this report's own folder.
                    o.get("url")?.asString?.let { url ->
                        runCatching {
                            if (ShareImportRules.isInsideDir(url, reportPhotoDir(reportId))) File(url).delete()
                        }
                    }
                } else {
                    kept.add(o)
                }
            }
            db.trailReportDao().upsert(r.copy(photosJson = kept.toString(), updatedAt = nowIso()))
        }

    private fun deleteReportPhotoFiles(reportId: String) {
        runCatching { reportPhotoDir(reportId).deleteRecursively() }
    }

    /** Settings → "clear photos of resolved reports": same deal as
     * [purgeDoneTaskPhotos] but for resolved trail-condition reports. */
    suspend fun purgeResolvedReportPhotos(): Triple<Int, Int, Long> =
        withContext(Dispatchers.IO) {
            var reports = 0
            var files = 0
            var bytes = 0L
            for (r in db.backupDao().trailReports().filter { it.resolvedAt != null }) {
                val arr = runCatching {
                    JsonParser.parseString(r.photosJson.ifBlank { "[]" }).asJsonArray
                }.getOrNull() ?: continue
                if (arr.size() == 0) continue
                // Delete only files inside this report's own folder.
                val dir = reportPhotoFolder(r.id)
                arr.forEach { el ->
                    (el as? com.google.gson.JsonObject)?.get("url")?.takeIf { it.isJsonPrimitive }?.asString?.let { path ->
                        if (dir == null || !ShareImportRules.isInsideDir(path, dir)) return@let
                        val f = File(path)
                        if (f.exists()) { bytes += f.length(); if (f.delete()) files++ }
                    }
                }
                db.trailReportDao().upsert(r.copy(photosJson = "[]"))
                reports++
            }
            Triple(reports, files, bytes)
        }

    // ---- inspections -----------------------------------------------

    suspend fun createInspection(req: InspectionCreateRequest): String {
        val id = newId()
        db.inspectionDao().upsert(
            InspectionEntity(
                id = id,
                projectId = req.projectId,
                structureId = req.structureId,
                formId = req.formId,
                formVersion = req.formId?.let { db.inspectionFormDao().getById(it)?.version },
                inspectorId = Identity.USER_ID,
                inspectedOn = nowIso(),
                answersJson = gson.toJson(req.answers),
                risk = req.risk,
                condition = req.condition,
                notes = req.notes,
            )
        )
        // A recorded condition writes back to the structure's status, like
        // the backend did.
        req.condition?.let { cond ->
            db.structureDao().getById(req.structureId)?.let { s ->
                if (cond.isNotBlank() && cond != s.status) {
                    db.structureDao().upsert(s.copy(status = cond, updatedAt = nowIso()))
                }
            }
        }
        return id
    }

    suspend fun updateInspection(id: String, risk: String?, condition: String?, notes: String) {
        val i = db.inspectionDao().getById(id) ?: return
        db.inspectionDao().upsert(i.copy(risk = risk, condition = condition, notes = notes.trim()))
    }

    suspend fun deleteInspection(id: String) = db.inspectionDao().deleteById(id)

    // ---- segment work + rollup -----------------------------------

    suspend fun logSegmentWork(req: SegmentWorkCreateRequest): String {
        val id = newId()
        val jt = db.jobTypeDao().getById(req.jobTypeId)
        val unit = jt?.unit ?: "hours"

        // Quantity: measured from the captured geometry, or the manual value,
        // or (for hour-unit work) the active time.
        val measured: Double? = req.geometry?.let { measureQuantity(it, unit) }
        val quantity: Double =
            when {
                measured != null -> measured
                req.quantity != null -> req.quantity
                unit == "hours" -> req.activeSeconds / 3600.0
                else -> 0.0
            }
        val source = if (measured != null) "measured" else req.quantitySource

        val (personHours, rate, vsExpected) =
            workDerived(req.activeSeconds, req.crewSize, quantity, jt?.expectedRate)

        val now = nowIso()
        db.segmentWorkDao().upsert(
            SegmentWorkEntity(
                id = id,
                projectId = req.projectId,
                jobTypeId = req.jobTypeId,
                trailId = req.trailId,
                quantity = quantity,
                unit = unit,
                quantitySource = source,
                startedAt = req.startedAt,
                endedAt = req.endedAt,
                activeSeconds = req.activeSeconds,
                crewSize = req.crewSize,
                equipmentJson = gson.toJson(req.equipment),
                notes = req.notes,
                createdById = Identity.USER_ID,
                personHours = personHours,
                rateMinPerUnit = rate,
                vsExpectedMinPerUnit = vsExpected,
                createdAt = now,
                updatedAt = now,
            )
        )
        return id
    }

    /** Edit a recorded work item. Geometry, times, equipment and creator stay. */
    suspend fun updateSegmentWork(
        id: String,
        jobTypeId: String?,
        quantity: Double,
        activeSeconds: Int,
        crewSize: Int,
        trailId: String?,
        notes: String,
    ) {
        val old = db.segmentWorkDao().getById(id) ?: return
        val jt = jobTypeId?.let { db.jobTypeDao().getById(it) }
        val unit = jt?.unit ?: old.unit
        val (personHours, rate, vsExpected) =
            workDerived(activeSeconds, crewSize, quantity, jt?.expectedRate)
        db.segmentWorkDao().upsert(
            old.copy(
                jobTypeId = jobTypeId,
                trailId = trailId,
                quantity = quantity,
                unit = unit,
                quantitySource = if (quantity != old.quantity) "manual" else old.quantitySource,
                activeSeconds = activeSeconds,
                crewSize = crewSize,
                notes = notes.trim(),
                personHours = personHours,
                rateMinPerUnit = rate,
                vsExpectedMinPerUnit = vsExpected,
                updatedAt = nowIso(),
            )
        )
    }

    suspend fun deleteSegmentWork(id: String) = db.segmentWorkDao().deleteById(id)

    private fun measureQuantity(geometry: JsonElement, unit: String): Double? {
        val obj = runCatching { geometry.asJsonObject }.getOrNull() ?: return null
        val type = obj.get("type")?.asString ?: return null
        val coords = obj.get("coordinates")?.asJsonArray ?: return null
        return when (type) {
            "LineString" -> {
                val pts = coords.mapNotNull { p ->
                    (p as? com.google.gson.JsonArray)?.let {
                        if (it.size() >= 2) it[1].asDouble to it[0].asDouble else null
                    }
                }
                val m = Geo.lineLengthM(pts)
                if (unit == "m2") null else if (unit == "km") m / 1000.0 else m
            }
            "Polygon" -> {
                val ring = coords[0].asJsonArray.mapNotNull { p ->
                    (p as? com.google.gson.JsonArray)?.let {
                        if (it.size() >= 2) it[1].asDouble to it[0].asDouble else null
                    }
                }
                Geo.polygonAreaM2(ring)
            }
            else -> null
        }
    }

    /** Client-side equivalent of the backend's
     * `GET /segment-work/rollup?group_by=job_type|trail|week`. */
    suspend fun segmentRollup(projectId: String, groupBy: String): RollupDto {
        val recs = db.segmentWorkDao().listForProject(projectId)
        val jobTypes = db.jobTypeDao().listAll().associateBy { it.id }
        val trails = db.trailDao().listForOrg(Identity.ORG_ID).associateBy { it.id }

        data class Key(val key: String, val label: String)
        fun keyOf(r: SegmentWorkEntity): Key = when (groupBy) {
            "trail" -> Key(r.trailId ?: "—", r.trailId?.let { trails[it]?.name } ?: "No trail")
            "week" -> {
                val wk = isoWeekKey(r.startedAt)
                Key(wk, wk)
            }
            else -> Key(
                r.jobTypeId ?: "—",
                r.jobTypeId?.let { jobTypes[it]?.label } ?: "(job type)",
            )
        }

        val groups = recs.groupBy { keyOf(it) }.map { (k, rs) ->
            val unit = rs.firstOrNull()?.unit ?: ""
            val totalQty = rs.sumOf { it.quantity }
            val totalPh = rs.sumOf { it.personHours }
            val totalActiveMin = rs.sumOf { it.activeSeconds } / 60.0
            val meanRate = if (totalQty > 0) totalActiveMin / totalQty else null
            val expected =
                if (groupBy == "job_type") rs.firstOrNull()?.jobTypeId?.let { jobTypes[it]?.expectedRate }
                else null
            val delta = if (meanRate != null && expected != null) meanRate - expected else null
            RollupGroupDto(
                groupKey = k.key,
                groupLabel = k.label,
                recordCount = rs.size,
                unit = unit,
                totalQuantity = round2(totalQty),
                totalPersonHours = round2(totalPh),
                meanRateMinPerUnit = meanRate?.let { round2(it) },
                expectedRate = expected,
                deltaMinPerUnit = delta?.let { round2(it) },
            )
        }.let { gs ->
            // Weeks: newest first. Other groupings: most person-hours first.
            if (groupBy == "week") gs.sortedByDescending { it.groupKey }
            else gs.sortedByDescending { it.totalPersonHours }
        }

        return RollupDto(groupBy = groupBy, groups = groups)
    }

    private fun round2(d: Double): Double = (d * 100).roundToInt() / 100.0

    // ---- tracks (recorded routes) --------------------------------

    suspend fun saveTrack(req: TrackCreateRequest): TrackDto {
        val id = newId()
        val pts = req.points.map { it.lat to it.lon }
        val lengthM = Geo.lineLengthM(pts)
        // The stored line has at most Geo.MAX_LINE_POINTS points (a larger row
        // comes near the SQLite CursorWindow limit). The sidecar keeps all points.
        val geometry = if (pts.size >= 2) Geo.lineStringJson(Geo.decimate(pts)) else null
        val now = nowIso()
        val entity = TrackEntity(
            id = id,
            projectId = req.projectId,
            name = req.name.trim().ifBlank { "Route" },
            activity = req.activity,
            source = "recorded",
            // A GPX import fills these from point times: keep the row small.
            startedAt = req.startedAt?.let { TextLimits.cap(it, TextLimits.MAX_ID_CHARS) },
            endedAt = req.endedAt?.let { TextLimits.cap(it, TextLimits.MAX_ID_CHARS) },
            movingSeconds = req.movingSeconds,
            lengthM = lengthM,
            pointCount = pts.size,
            geometryJson = geometry,
            recordedById = Identity.USER_ID,
            createdAt = now,
            updatedAt = now,
        )
        db.trackDao().upsert(entity)
        // The full point list (with elevation + time) is kept on disk so the
        // map layer's simplified LineString stays small; a GPX export reads
        // this back.
        withContext(Dispatchers.IO) {
            runCatching {
                trackFile(id)?.writeText(gson.toJson(req.points))
            }
        }
        return TrackDto(
            id = id,
            projectId = req.projectId,
            name = entity.name,
            activity = entity.activity,
            source = entity.source,
            startedAt = entity.startedAt,
            endedAt = entity.endedAt,
            movingSeconds = entity.movingSeconds,
            lengthM = entity.lengthM,
            pointCount = entity.pointCount,
            geometry = geometry?.let { JsonParser.parseString(it) },
            recordedById = entity.recordedById,
            createdAt = entity.createdAt,
            updatedAt = entity.updatedAt,
        )
    }

    /** The sidecar file `tracks/<id>.json`, or null if [id] would point
     * outside the tracks folder (an imported id such as "../photos/x"). */
    private fun trackFile(id: String): File? = runCatching {
        // A bad id ("x/../<otherId>") must not reach an other route's sidecar.
        if (!ZipSafety.isSafePathSegment(id)) return@runCatching null
        val dir = File(appContext.getExternalFilesDir(null), "tracks").apply { mkdirs() }
        ZipSafety.directChild(dir, "$id.json")
    }.getOrNull()

    /** The full recorded point list for a track (lat/lon/ele/time), read from
     * the on-disk sidecar `saveTrack` wrote. Empty for imported/older tracks. */
    fun trackPoints(id: String): List<TrackPointDto> {
        val f = trackFile(id) ?: return emptyList()
        if (!f.exists()) return emptyList()
        return runCatching {
            gson.fromJson(f.readText(), Array<TrackPointDto>::class.java).toList()
        }.getOrDefault(emptyList())
    }

    suspend fun deleteTrack(id: String) {
        db.trackDao().deleteById(id)
        withContext(Dispatchers.IO) {
            runCatching {
                trackFile(id)?.delete()
            }
        }
    }

    // ---- storage readout (Settings) ----------------------------------

    data class Storage(val dbBytes: Long, val photoBytes: Long, val trackBytes: Long) {
        val total get() = dbBytes + photoBytes + trackBytes
    }

    fun storage(): Storage = Storage(
        dbBytes = dbFileBytes(),
        photoBytes = dirBytes(File(appContext.getExternalFilesDir(null), "photos")),
        trackBytes = dirBytes(File(appContext.getExternalFilesDir(null), "tracks")),
    )

    private fun dbFileBytes(): Long {
        val f = appContext.getDatabasePath("trailkeeper_offgrid.db") ?: return 0
        var total = f.length()
        // WAL + SHM alongside it.
        listOf("-wal", "-shm").forEach { suffix ->
            File(f.path + suffix).let { if (it.exists()) total += it.length() }
        }
        return total
    }

    private fun dirBytes(dir: File): Long =
        if (!dir.exists()) 0L
        else dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    // ---- first-run seed + wipe -----------------------------------

    /** Insert the default job types the first time the table is empty, make
     * sure "general" exists, and add the default inspection forms once. */
    suspend fun seedIfEmpty() {
        db.withTransaction {
            if (db.jobTypeDao().count() == 0) {
                db.jobTypeDao().upsertAll(DefaultJobTypes.seed())
            }
            ensureGeneralJobType()
        }
        if (!FormSeedPrefs.isSeeded(appContext)) {
            db.withTransaction {
                val have = db.inspectionFormDao().listAll().map { it.id }.toSet()
                db.inspectionFormDao().upsertAll(DefaultInspectionForms.seed().filter { it.id !in have })
            }
            FormSeedPrefs.setSeeded(appContext, true)
        }
    }

    /** Danger: wipe everything (used by a future "reset app" in Settings). */
    suspend fun clear() {
        withContext(Dispatchers.IO) {
            db.clearAllTables()
            FormSeedPrefs.setSeeded(appContext, false)
            runCatching { File(appContext.getExternalFilesDir(null), "photos").deleteRecursively() }
            runCatching { File(appContext.getExternalFilesDir(null), "tracks").deleteRecursively() }
        }
    }
}

/** Derived values of a work record: person-hours, rate (min per unit) and
 * the difference to the expected rate. Rate and difference are null when the
 * quantity is 0; the difference is also null without an expected rate. */
internal fun workDerived(
    activeSeconds: Int,
    crewSize: Int,
    quantity: Double,
    expectedRate: Double?,
): Triple<Double, Double?, Double?> {
    val personHours = activeSeconds / 3600.0 * crewSize
    val rate = if (quantity > 0) activeSeconds / 60.0 / quantity else null
    val vsExpected = if (rate != null && expectedRate != null) rate - expectedRate else null
    return Triple(personHours, rate, vsExpected)
}
