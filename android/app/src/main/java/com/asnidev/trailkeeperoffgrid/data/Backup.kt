package com.asnidev.trailkeeperoffgrid.data

import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import com.asnidev.trailkeeperoffgrid.data.local.InspectionEntity
import com.asnidev.trailkeeperoffgrid.data.local.InspectionFormEntity
import com.asnidev.trailkeeperoffgrid.data.local.JobTypeEntity
import com.asnidev.trailkeeperoffgrid.data.local.MessageEntity
import com.asnidev.trailkeeperoffgrid.data.local.NotificationEntity
import com.asnidev.trailkeeperoffgrid.data.local.ProjectEntity
import com.asnidev.trailkeeperoffgrid.data.local.ProjectMemberEntity
import com.asnidev.trailkeeperoffgrid.data.local.SegmentWorkEntity
import com.asnidev.trailkeeperoffgrid.data.local.StructureEntity
import com.asnidev.trailkeeperoffgrid.data.local.StructureTypeEntity
import com.asnidev.trailkeeperoffgrid.data.local.TaskEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrackEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailReportEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailkeeperDb
import com.asnidev.trailkeeperoffgrid.data.local.WorkLogEntity
import com.asnidev.trailkeeperoffgrid.data.local.fitsRow
import com.asnidev.trailkeeperoffgrid.data.local.sanitized
import com.asnidev.trailkeeperoffgrid.model.TrackCreateRequest
import com.asnidev.trailkeeperoffgrid.model.TrackPointDto
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import java.io.BufferedInputStream
import java.io.File
import java.time.Instant
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private val Context.backupStore by preferencesDataStore(name = "trailkeeper_offgrid_backup")
private val LAST_BACKUP = stringPreferencesKey("last_backup_iso")

/**
 * The backup story for an app with no server. [exportWorkspace] writes a
 * single `.zip` (to a user-picked SAF location) holding every Room table as
 * a JSON array, GeoJSON copies of the map layers, and the task-photo files.
 * [importWorkspace] reads one back — merge (upsert) or replace (wipe first).
 *
 * This zip is also the only way to move data between phones.
 */
object Backup {
    private val pretty: Gson = GsonBuilder().setPrettyPrinting().create()
    private val plain = Gson()
    private const val SCHEMA = 1

    data class Result(val ok: Boolean, val detail: String)

    fun lastBackupFlow(context: Context) = context.backupStore.data.map { it[LAST_BACKUP] }

    suspend fun lastBackup(context: Context): String? =
        context.backupStore.data.first()[LAST_BACKUP]

    private suspend fun markBackedUp(context: Context) {
        context.backupStore.edit { it[LAST_BACKUP] = Instant.now().toString() }
    }

    suspend fun exportWorkspace(context: Context, dest: Uri): Result = withContext(Dispatchers.IO) {
        val b = TrailkeeperDb.db.backupDao()
        try {
            context.contentResolver.openOutputStream(dest)?.use { raw ->
                ZipOutputStream(raw.buffered()).use { zip ->
                    fun put(name: String, body: String) {
                        zip.putNextEntry(ZipEntry(name))
                        zip.write(body.toByteArray())
                        zip.closeEntry()
                    }

                    val projects = b.projects()
                    val trails = b.trails()
                    val tasks = b.tasks()
                    val structures = b.structures()
                    val tracks = b.tracks()

                    put(
                        "manifest.json",
                        pretty.toJson(
                            mapOf(
                                "app" to "trailkeeper-offgrid",
                                "schema" to SCHEMA,
                                "exportedAt" to Instant.now().toString(),
                                "displayName" to Identity.rawDisplayName(),
                                "counts" to mapOf(
                                    "projects" to projects.size,
                                    "trails" to trails.size,
                                    "tasks" to tasks.size,
                                    "structures" to structures.size,
                                    "tracks" to tracks.size,
                                ),
                            )
                        ),
                    )

                    put("data/projects.json", pretty.toJson(projects))
                    put("data/trails.json", pretty.toJson(trails))
                    put("data/tasks.json", pretty.toJson(tasks))
                    put("data/work_logs.json", pretty.toJson(b.workLogs()))
                    put("data/project_members.json", pretty.toJson(b.members()))
                    put("data/messages.json", pretty.toJson(b.messages()))
                    put("data/notifications.json", pretty.toJson(b.notifications()))
                    put("data/job_types.json", pretty.toJson(b.jobTypes()))
                    put("data/segment_work.json", pretty.toJson(b.segmentWork()))
                    put("data/structures.json", pretty.toJson(structures))
                    put("data/inspection_forms.json", pretty.toJson(b.inspectionForms()))
                    put("data/inspections.json", pretty.toJson(b.inspections()))
                    put("data/tracks.json", pretty.toJson(tracks))
                    put("data/trail_reports.json", pretty.toJson(b.trailReports()))
                    put("data/structure_types.json", pretty.toJson(b.structureTypes()))

                    put("geojson/trails.geojson", featureCollection(trails.mapNotNull { it.geometryJson }))
                    put("geojson/tasks.geojson", featureCollection(tasks.mapNotNull { it.geometryJson }))
                    put("geojson/structures.geojson", featureCollection(structures.mapNotNull { it.geometryJson }))
                    put("geojson/tracks.geojson", featureCollection(tracks.mapNotNull { it.geometryJson }))

                    val photoRoot = File(context.getExternalFilesDir(null), "photos")
                    if (photoRoot.isDirectory) {
                        photoRoot.walkTopDown().filter { it.isFile }.forEach { f ->
                            zip.putNextEntry(ZipEntry("photos/" + f.relativeTo(photoRoot).path))
                            f.inputStream().use { it.copyTo(zip) }
                            zip.closeEntry()
                        }
                    }
                }
            } ?: return@withContext Result(false, "Couldn't open the destination file")
            markBackedUp(context)
            Result(true, "Backup written")
        } catch (e: Exception) {
            Result(false, e.message ?: "Export failed")
        }
    }

    /** The table files that a restore reads. Other `data/` entries are skipped. */
    private val TABLES = setOf(
        "projects", "trails", "tasks", "work_logs", "project_members", "messages", "notifications",
        "job_types", "segment_work", "structures", "inspection_forms", "inspections", "tracks", "trail_reports",
        "structure_types",
    )

    /**
     * Restore order, so that a failure before the DB commit changes nothing:
     *  1. Stream the zip. Known JSON tables go to memory (each one limited by
     *     [ZipSafety.MAX_JSON_ENTRY_BYTES]). Each photo goes straight to a
     *     staging folder `cacheDir/restore-<uuid>/` (no full photo in RAM),
     *     with the entry-count, total-size and zip-slip checks of [ZipSafety].
     *  2. Parse and sanitize all tables (old files can miss fields).
     *  3. Write the DB in one transaction (replace: wipe first).
     *  4. Only after the commit: move staging into `photos/` (replace: the
     *     old `photos/` is kept as `photos.old` until the move succeeds).
     * The staging folder is always deleted at the end.
     */
    suspend fun importWorkspace(context: Context, src: Uri, replace: Boolean): Result =
        ZipSafety.importLock.withLock { importWorkspaceLocked(context, src, replace) }

    private suspend fun importWorkspaceLocked(context: Context, src: Uri, replace: Boolean): Result =
        withContext(Dispatchers.IO) {
            val db = TrailkeeperDb.db
            val filesDir = context.getExternalFilesDir(null)
                ?: return@withContext Result(false, "Storage is not available")
            val photoRoot = File(filesDir, "photos").canonicalFile
            runCatching { ZipSafety.deleteStaleStaging(context.cacheDir) }
            val staging = File(context.cacheDir, ZipSafety.RESTORE_PREFIX + UUID.randomUUID()).canonicalFile
            try {
                if (!staging.mkdirs()) return@withContext Result(false, "Couldn't create a temporary folder")
                val json = HashMap<String, String>()
                context.contentResolver.openInputStream(src)?.use { raw ->
                    ZipInputStream(BufferedInputStream(raw)).use { zip ->
                        val extractor = ZipSafety.Extractor(staging)
                        var e: ZipEntry? = zip.nextEntry
                        while (e != null) {
                            extractor.onEntry()
                            val name = e.name
                            when {
                                name.startsWith("data/") && name.endsWith(".json") -> {
                                    val table = name.removePrefix("data/").removeSuffix(".json")
                                    if (table in TABLES) {
                                        json[table] = ZipSafety.readBounded(zip, ZipSafety.MAX_JSON_ENTRY_BYTES, name)
                                            .toString(Charsets.UTF_8)
                                    }
                                }
                                // Zip-slip: the extractor rejects an entry that resolves outside staging.
                                name.startsWith("photos/") && !e.isDirectory ->
                                    extractor.extract(name.removePrefix("photos/"), zip)
                            }
                            zip.closeEntry()
                            e = zip.nextEntry
                        }
                    }
                } ?: return@withContext Result(false, "Couldn't open the backup file")

                if (json.isEmpty()) return@withContext Result(false, "Not a Trailkeeper Offgrid backup")

                // Parse + sanitize before the transaction: a bad file fails here,
                // with the DB and photos/ not touched.
                val now = Instant.now().toString()
                val projects = json["projects"]?.let { list<ProjectEntity>(it).mapNotNull { r -> r.sanitized(now) } }
                val trails = json["trails"]?.let { list<TrailEntity>(it).mapNotNull { r -> r.sanitized(now) } }
                // Photo entries must point inside the item's own folder (see
                // ShareImportRules.ownPhotos). Report folders are "report-<id>".
                val tasks = json["tasks"]?.let {
                    list<TaskEntity>(it).mapNotNull { r -> r.sanitized(now) }.mapNotNull { t ->
                        t.copy(photosJson = ownPhotos(t.photosJson, photoRoot, t.id)).takeIf { r -> r.fitsRow() }
                    }
                }
                val workLogs = json["work_logs"]?.let { list<WorkLogEntity>(it).mapNotNull { r -> r.sanitized(now) } }
                val members = json["project_members"]?.let { list<ProjectMemberEntity>(it).mapNotNull { r -> r.sanitized() } }
                val messages = json["messages"]?.let { list<MessageEntity>(it).mapNotNull { r -> r.sanitized(now) } }
                val notifications = json["notifications"]?.let { list<NotificationEntity>(it).mapNotNull { r -> r.sanitized(now) } }
                val jobTypes = json["job_types"]?.let { list<JobTypeEntity>(it).mapNotNull { r -> r.sanitized() } }
                val segmentWork = json["segment_work"]?.let { list<SegmentWorkEntity>(it).mapNotNull { r -> r.sanitized(now) } }
                val structures = json["structures"]?.let { list<StructureEntity>(it).mapNotNull { r -> r.sanitized(now) } }
                val forms = json["inspection_forms"]?.let { list<InspectionFormEntity>(it).mapNotNull { r -> r.sanitized() } }
                val inspections = json["inspections"]?.let { list<InspectionEntity>(it).mapNotNull { r -> r.sanitized(now) } }
                val tracks = json["tracks"]?.let { list<TrackEntity>(it).mapNotNull { r -> r.sanitized(now) } }
                val reports = json["trail_reports"]?.let {
                    list<TrailReportEntity>(it).mapNotNull { r -> r.sanitized(now) }.mapNotNull { r ->
                        r.copy(photosJson = ownPhotos(r.photosJson, photoRoot, "report-" + r.id)).takeIf { x -> x.fitsRow() }
                    }
                }
                val structureTypes = json["structure_types"]?.let {
                    list<StructureTypeEntity>(it).mapNotNull { r -> r.sanitized() }.distinctBy { r -> r.key }
                }

                db.withTransaction {
                    if (replace) db.clearAllTables()
                    projects?.let { db.projectDao().upsertAll(it) }
                    trails?.let { db.trailDao().upsertAll(it) }
                    tasks?.let { db.taskDao().upsertAll(it) }
                    workLogs?.let { db.workLogDao().upsertAll(it) }
                    members?.let { db.projectMemberDao().upsertAll(it) }
                    messages?.let { db.messageDao().upsertAll(it) }
                    notifications?.let { db.notificationDao().upsertAll(it) }
                    jobTypes?.let { db.jobTypeDao().upsertAll(it) }
                    segmentWork?.let { db.segmentWorkDao().upsertAll(it) }
                    structures?.let { db.structureDao().upsertAll(it) }
                    forms?.let { db.inspectionFormDao().upsertAll(it) }
                    inspections?.let { db.inspectionDao().upsertAll(it) }
                    tracks?.let { db.trackDao().upsertAll(it) }
                    reports?.let { db.trailReportDao().upsertAll(it) }
                    structureTypes?.let { db.structureTypeDao().upsertAll(it) }
                    // F10: old backups have no structure_types file. Refill the
                    // defaults, "other" and every key used by a structure.
                    StructureTypeRepair.ensure(db)
                }

                // The DB is committed. Now put the staged photos into place.
                try {
                    if (replace) ZipSafety.replaceTree(staging, photoRoot)
                    else ZipSafety.moveTree(staging, photoRoot, overwrite = true)
                } catch (e: Exception) {
                    return@withContext Result(
                        false,
                        "Data restored, but the photos failed: ${e.message ?: "unknown error"}",
                    )
                }
                Result(true, "Restored ${json.size} data files")
            } catch (e: CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                Result(false, "The backup file is too large to restore on this phone")
            } catch (e: Exception) {
                Result(false, e.message ?: "Restore failed")
            } finally {
                runCatching { staging.deleteRecursively() }
            }
        }

    /** [photosJson] with only the entries inside `photos/<dirName>/`; "[]"
     * when [dirName] cannot be one folder below [photoRoot]. Capped again:
     * Gson can escape a char to 6 chars, so the output can be longer. */
    private fun ownPhotos(photosJson: String, photoRoot: File, dirName: String): String {
        val dir = File(photoRoot, dirName)
        val ok = runCatching { dir.canonicalFile.parentFile == photoRoot }.getOrDefault(false)
        return if (ok) TextLimits.capPhotosJson(ShareImportRules.ownPhotos(photosJson, dir)) else "[]"
    }

    // TypeToken.getParameterized, not Array<T>::class.java: the array-class
    // trick was found on-device to hand Gson a type it resolves to raw
    // LinkedTreeMap elements instead of T (see ShareBundle.kt), which made
    // every restore fail with a ClassCastException.
    // filterNotNull: a `null` element in the JSON array is dropped.
    private inline fun <reified T> list(json: String): List<T> {
        val type = com.google.gson.reflect.TypeToken.getParameterized(List::class.java, T::class.java).type
        val parsed: List<T?>? = plain.fromJson(json, type)
        return parsed.orEmpty().filterNotNull()
    }

    // ---- GPX (routes & trails) -------------------------------------

    suspend fun exportGpxBundle(context: Context, dest: Uri, author: String): Result =
        withContext(Dispatchers.IO) {
            val b = TrailkeeperDb.db.backupDao()
            try {
                val segs = ArrayList<Pair<String, Gpx.Segment>>()
                for (t in b.tracks()) {
                    val pts = LocalStore.trackPoints(t.id).ifEmpty {
                        Geo.lineLatLon(t.geometryJson).map { (la, lo) -> TrackPointDto(la, lo) }
                    }
                    if (pts.isEmpty()) continue
                    segs.add(
                        safeName(t.name, "route", segs) to
                            Gpx.Segment(t.name, Gpx.Kind.TRACK, pts.map { Gpx.Pt(it.lat, it.lon, it.ele, it.t) })
                    )
                }
                for (tr in b.trails()) {
                    val pts = Geo.lineLatLon(tr.geometryJson)
                    if (pts.size < 2) continue
                    segs.add(
                        safeName(tr.name, "trail", segs) to
                            Gpx.Segment(tr.name, Gpx.Kind.ROUTE, pts.map { (la, lo) -> Gpx.Pt(la, lo, null, null) })
                    )
                }
                if (segs.isEmpty()) return@withContext Result(false, "No routes or trails to export")

                context.contentResolver.openOutputStream(dest)?.use { raw ->
                    ZipOutputStream(raw.buffered()).use { zip ->
                        for ((fname, seg) in segs) {
                            zip.putNextEntry(ZipEntry("$fname.gpx"))
                            zip.write(Gpx.document(listOf(seg), author).toByteArray())
                            zip.closeEntry()
                        }
                    }
                } ?: return@withContext Result(false, "Couldn't open the destination file")
                Result(true, "${segs.size} GPX file(s) written")
            } catch (e: Exception) {
                Result(false, e.message ?: "GPX export failed")
            }
        }

    /**
     * [forceKind], when set, imports every segment in the file as that kind
     * regardless of whether it was written as `<trk>` or `<rte>` — real-world
     * GPX exports (Strava, Garmin, AllTrails, this app's own track recorder)
     * are almost always `<trk>` no matter what the line conceptually is, so
     * filtering by tag (the previous behaviour) made "import as trail" fail
     * on nearly every real file. Left `null` (the generic Settings import),
     * each segment keeps using its own tag as before.
     */
    suspend fun importGpx(
        context: Context,
        src: Uri,
        projectId: String,
        forceKind: Gpx.Kind? = null,
    ): Result =
        withContext(Dispatchers.IO) {
            try {
                // A limited read: a very large file must not fill the memory.
                val xml = try {
                    context.contentResolver.openInputStream(src)?.use {
                        ZipSafety.readBounded(it, MAX_GPX_BYTES, "the GPX file").toString(Charsets.UTF_8)
                    } ?: return@withContext Result(false, "Couldn't open the file")
                } catch (e: ZipSafety.LimitException) {
                    return@withContext Result(false, "The GPX file is larger than 50 MB. The app cannot import it.")
                }
                val segments = Gpx.parse(xml)
                if (segments.isEmpty()) return@withContext Result(false, "No <trk> or <rte> found")
                if (segments.size > Gpx.MAX_SEGMENTS) return@withContext Result(false, Gpx.TOO_MANY_SEGMENTS_MESSAGE)

                var tracks = 0
                var trails = 0
                for (s in segments) {
                    if (s.points.size < 2) continue
                    when (forceKind ?: s.kind) {
                        Gpx.Kind.TRACK -> {
                            LocalStore.saveTrack(
                                TrackCreateRequest(
                                    projectId = projectId,
                                    name = s.name,
                                    activity = "mtb",
                                    startedAt = s.points.firstOrNull()?.time,
                                    endedAt = s.points.lastOrNull()?.time,
                                    movingSeconds = 0,
                                    points = s.points.map { TrackPointDto(it.lat, it.lon, it.ele, it.time) },
                                )
                            )
                            tracks++
                        }
                        Gpx.Kind.ROUTE -> {
                            LocalStore.createTrail(
                                s.name, "mtb",
                                s.points.map { it.lat to it.lon },
                                source = "imported",
                                projectId = projectId,
                            )
                            trails++
                        }
                    }
                }
                if (tracks + trails == 0) {
                    return@withContext Result(false, "The GPX file has no line with two or more valid points.")
                }
                Result(true, "Imported $tracks route(s) and $trails trail(s)")
            } catch (e: OutOfMemoryError) {
                Result(false, "The GPX file is too large to import on this phone.")
            } catch (e: Exception) {
                Result(false, e.message ?: "GPX import failed")
            }
        }

    /** The largest GPX file that [importGpx] reads. */
    private const val MAX_GPX_BYTES = 50 * 1024 * 1024

    private fun safeName(name: String, fallback: String, taken: List<Pair<String, *>>): String {
        val base = name.trim().ifBlank { fallback }
            .replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(' ', '_').ifBlank { fallback }
        var n = base
        var i = 2
        val used = taken.map { it.first }.toSet()
        while (n in used) { n = "${base}_$i"; i++ }
        return n
    }

    private fun featureCollection(geoms: List<String>): String =
        """{"type":"FeatureCollection","features":[""" +
            geoms.joinToString(",") { """{"type":"Feature","geometry":$it,"properties":{}}""" } +
            "]}"
}
