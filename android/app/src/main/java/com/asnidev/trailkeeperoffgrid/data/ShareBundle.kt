package com.asnidev.trailkeeperoffgrid.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.asnidev.trailkeeperoffgrid.data.local.ProjectEntity
import com.asnidev.trailkeeperoffgrid.data.local.StructureEntity
import com.asnidev.trailkeeperoffgrid.data.local.StructureTypeEntity
import com.asnidev.trailkeeperoffgrid.data.local.TaskEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrackEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailkeeperDb
import com.asnidev.trailkeeperoffgrid.data.local.fitsRow
import com.asnidev.trailkeeperoffgrid.data.local.sanitized
import com.google.gson.Gson
import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import java.io.BufferedInputStream
import java.io.File
import java.time.Instant
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Device-to-device sharing of one project, task, route, trail or structure —
 * a smaller, scoped sibling of [Backup]'s whole-workspace zip. Still just a
 * zip of JSON tables (+ referenced photos) written with [ZipOutputStream],
 * but built into this app's own cache dir and handed to the OS share sheet
 * (Bluetooth, Quick Share, messaging apps, ...) instead of a SAF-picked
 * destination — there's no backend and no custom transport here, the
 * phone's existing share targets are the transport.
 *
 * The parent project (when the shared thing has one) always rides along in
 * the bundle so the receiving device gets a complete, valid row, but it's
 * only *applied* automatically when that project already exists locally (a
 * re-share/update of something already linked). Otherwise [import] needs a
 * [ProjectDecision] first — attach to one of this device's existing
 * projects, or create the sender's project fresh — surfaced by the
 * ui.share.ImportScreen built on [peek].
 */
object ShareBundle {
    const val MIME = "application/vnd.trailkeeper.share+zip"
    const val EXTENSION = "tkshare"
    private const val APP_MARKER = "trailkeeper-offgrid"
    private const val BUNDLE_TYPE = "share"
    private const val SCHEMA = 1

    private val pretty: Gson = GsonBuilder().setPrettyPrinting().create()
    private val plain = Gson()

    enum class Scope { PROJECT, TASK, ROUTE, TRAIL, STRUCTURE }

    data class Result(val ok: Boolean, val detail: String, val file: File? = null)

    // ---- export ----------------------------------------------------------

    suspend fun exportProject(context: Context, projectId: String): Result = withContext(Dispatchers.IO) {
        val db = TrailkeeperDb.db
        val project = db.projectDao().getById(projectId)
            ?: return@withContext Result(false, "Project not found")
        val tasks = db.taskDao().listForProject(projectId)
        val trails = db.trailDao().listForProject(projectId)
        val structures = db.structureDao().listForProject(projectId)
        val tracks = db.trackDao().listForProject(projectId)
        val types = structureTypesFor(structures)

        val tables = LinkedHashMap<String, String>()
        tables["projects"] = pretty.toJson(listOf(project))
        if (tasks.isNotEmpty()) tables["tasks"] = pretty.toJson(tasks)
        if (trails.isNotEmpty()) tables["trails"] = pretty.toJson(trails)
        if (structures.isNotEmpty()) tables["structures"] = pretty.toJson(structures)
        if (tracks.isNotEmpty()) tables["tracks"] = pretty.toJson(tracks)
        if (types.isNotEmpty()) tables["structure_types"] = pretty.toJson(types)

        write(
            context, Scope.PROJECT, project.id, project.name, tables,
            photoUrls = tasks.flatMap { photoUrls(it.id, it.photosJson) }.toSet(),
        )
    }

    suspend fun exportTask(context: Context, taskId: String): Result = withContext(Dispatchers.IO) {
        val db = TrailkeeperDb.db
        val task = db.taskDao().getById(taskId) ?: return@withContext Result(false, "Task not found")
        val project = db.projectDao().getById(task.projectId)

        val tables = LinkedHashMap<String, String>()
        tables["tasks"] = pretty.toJson(listOf(task))
        if (project != null) tables["projects"] = pretty.toJson(listOf(project))

        write(context, Scope.TASK, task.id, task.title, tables, photoUrls = photoUrls(task.id, task.photosJson).toSet())
    }

    suspend fun exportRoute(context: Context, trackId: String): Result = withContext(Dispatchers.IO) {
        val db = TrailkeeperDb.db
        val track = db.trackDao().getById(trackId) ?: return@withContext Result(false, "Route not found")
        val project = db.projectDao().getById(track.projectId)

        val tables = LinkedHashMap<String, String>()
        tables["tracks"] = pretty.toJson(listOf(track))
        if (project != null) tables["projects"] = pretty.toJson(listOf(project))

        write(context, Scope.ROUTE, track.id, track.name, tables, photoUrls = emptySet())
    }

    suspend fun exportTrail(context: Context, trailId: String): Result = withContext(Dispatchers.IO) {
        val db = TrailkeeperDb.db
        val trail = db.trailDao().getById(trailId) ?: return@withContext Result(false, "Trail not found")
        val project = trail.projectId?.let { db.projectDao().getById(it) }

        val tables = LinkedHashMap<String, String>()
        tables["trails"] = pretty.toJson(listOf(trail))
        if (project != null) tables["projects"] = pretty.toJson(listOf(project))

        write(context, Scope.TRAIL, trail.id, trail.name, tables, photoUrls = emptySet())
    }

    suspend fun exportStructure(context: Context, structureId: String): Result = withContext(Dispatchers.IO) {
        val db = TrailkeeperDb.db
        val structure = db.structureDao().getById(structureId)
            ?: return@withContext Result(false, "Structure not found")
        val project = structure.projectId?.let { db.projectDao().getById(it) }
        val type = db.structureTypeDao().getByKey(structure.structureType)

        val tables = LinkedHashMap<String, String>()
        tables["structures"] = pretty.toJson(listOf(structure))
        if (project != null) tables["projects"] = pretty.toJson(listOf(project))
        if (type != null) tables["structure_types"] = pretty.toJson(listOf(type))

        write(context, Scope.STRUCTURE, structure.id, structure.name, tables, photoUrls = emptySet())
    }

    private suspend fun structureTypesFor(structures: List<StructureEntity>): List<StructureTypeEntity> {
        val dao = TrailkeeperDb.db.structureTypeDao()
        val found = ArrayList<StructureTypeEntity>()
        for (key in structures.map { it.structureType }.distinct()) dao.getByKey(key)?.let { found.add(it) }
        return found
    }

    /** Extracts the `url` of every photo entry in a `photosJson` column
     * (`[{id, caption, url}]`) that lives inside the task's own photo folder
     * (photos/<taskId>/). A bad task id gives no urls. */
    private fun photoUrls(taskId: String, photosJson: String): List<String> {
        val dir = LocalStore.taskPhotoFolder(taskId) ?: return emptyList()
        return runCatching {
            JsonParser.parseString(photosJson).asJsonArray
                .mapNotNull { it.asJsonObject.get("url")?.asString }
                .filter { ShareImportRules.isInsideDir(it, dir) }
        }.getOrDefault(emptyList())
    }

    private fun safeFileName(scope: Scope, name: String): String {
        val base = name.trim().ifBlank { "share" }
            .replace(Regex("[^A-Za-z0-9 _-]"), "").trim().replace(' ', '_').ifBlank { "share" }
        return "${scope.name.lowercase()}-$base.$EXTENSION"
    }

    private fun write(
        context: Context,
        scope: Scope,
        primaryId: String,
        primaryName: String,
        tables: Map<String, String>,
        photoUrls: Set<String>,
    ): Result {
        val dir = File(context.cacheDir, "shares").apply { mkdirs() }
        val file = File(dir, safeFileName(scope, primaryName))
        return try {
            ZipOutputStream(file.outputStream().buffered()).use { zip ->
                fun put(name: String, body: String) {
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(body.toByteArray())
                    zip.closeEntry()
                }
                put(
                    "manifest.json",
                    pretty.toJson(
                        mapOf(
                            "app" to APP_MARKER,
                            "bundleType" to BUNDLE_TYPE,
                            "scope" to scope.name.lowercase(),
                            "schema" to SCHEMA,
                            "exportedAt" to Instant.now().toString(),
                            "exportedBy" to Identity.rawDisplayName(),
                            "primaryId" to primaryId,
                            "primaryName" to primaryName,
                        )
                    ),
                )
                for ((table, json) in tables) put("data/$table.json", json)

                val photoRoot = File(context.getExternalFilesDir(null), "photos")
                for (url in photoUrls) {
                    val f = File(url)
                    if (!f.isFile) continue
                    val rel = runCatching { f.relativeTo(photoRoot) }.getOrNull() ?: continue
                    zip.putNextEntry(ZipEntry("photos/${rel.path}"))
                    f.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            Result(true, "Bundle written", file)
        } catch (e: Exception) {
            Result(false, e.message ?: "Share export failed")
        }
    }

    // ---- import ------------------------------------------------------------

    sealed class ProjectDecision {
        data class UseExisting(val projectId: String) : ProjectDecision()
        data object CreateNew : ProjectDecision()
    }

    data class Preview(
        val scope: Scope,
        val primaryName: String,
        val exportedBy: String,
        val project: ProjectEntity?,
        val projectExistsLocally: Boolean,
        /** Rows that are new on this phone. */
        val added: Int = 0,
        /** Rows that are newer than the copy on this phone and replace it. */
        val updated: Int = 0,
        /** Rows whose copy on this phone is the same or newer. */
        val kept: Int = 0,
        /** Set when the file breaks a rule. The import is then not possible. */
        val problem: String? = null,
    ) {
        val needsProjectDecision: Boolean
            get() = scope != Scope.PROJECT && project != null && !projectExistsLocally
    }

    private data class Parsed(
        val manifest: Map<String, Any?>,
        val scope: Scope,
        val tables: Map<String, String>,
    )

    /** The table files that an import reads. Other `data/` entries are skipped. */
    private val TABLES = setOf("projects", "tasks", "tracks", "trails", "structures", "structure_types")

    /**
     * Streams the bundle with the limits of [ZipSafety]. With [staging] set,
     * photos go to that folder (zip-slip and size checks). With [staging]
     * null (peek), the manifest and the tables are read, and the read stops
     * at the first photo (the export writes the photos last). Returns null
     * for a file that is not one of our bundles. Throws on a limit, I/O or
     * zip error.
     */
    private fun read(context: Context, src: Uri, staging: File?): Parsed? {
        val tables = HashMap<String, String>()
        var manifestJson: String? = null
        context.contentResolver.openInputStream(src)?.use { raw ->
            ZipInputStream(BufferedInputStream(raw)).use { zip ->
                val extractor = staging?.let { ZipSafety.Extractor(it) }
                var entries = 0
                var e = zip.nextEntry
                // Peek does not read photos.
                while (e != null && !(staging == null && e.name.startsWith("photos/"))) {
                    if (extractor != null) {
                        extractor.onEntry()
                    } else if (++entries > ZipSafety.MAX_ENTRIES) {
                        throw ZipSafety.LimitException("The file has too many entries")
                    }
                    val name = e.name
                    when {
                        name == "manifest.json" -> manifestJson =
                            ZipSafety.readBounded(zip, ZipSafety.MAX_MANIFEST_BYTES, name).toString(Charsets.UTF_8)
                        name.startsWith("data/") && name.endsWith(".json") -> {
                            val table = name.removePrefix("data/").removeSuffix(".json")
                            if (table in TABLES) {
                                tables[table] = ZipSafety.readBounded(zip, ZipSafety.MAX_JSON_ENTRY_BYTES, name)
                                    .toString(Charsets.UTF_8)
                            }
                        }
                        // Zip-slip: the extractor rejects an entry that resolves outside staging.
                        name.startsWith("photos/") && !e.isDirectory && extractor != null ->
                            extractor.extract(name.removePrefix("photos/"), zip)
                    }
                    zip.closeEntry()
                    e = zip.nextEntry
                }
            }
        } ?: return null

        val mj = manifestJson ?: return null
        @Suppress("UNCHECKED_CAST")
        val manifest = runCatching { plain.fromJson(mj, Map::class.java) as Map<String, Any?> }.getOrNull()
            ?: return null
        if (manifest["app"] != APP_MARKER || manifest["bundleType"] != BUNDLE_TYPE) return null
        val scope = (manifest["scope"] as? String)?.let {
            runCatching { Scope.valueOf(it.uppercase()) }.getOrNull()
        } ?: return null

        return Parsed(manifest, scope, tables)
    }

    /** Reads just enough to show the "Import share" screen — never touches
     * the database except to check whether an embedded parent project id
     * is already known locally. Returns null for anything that isn't one
     * of our own bundles (wrong app marker, corrupt zip, random file that
     * matched the fallback `.tkshare` intent-filter). */
    suspend fun peek(context: Context, src: Uri): Preview? = withContext(Dispatchers.IO) {
        peekInner(context, src)
    }

    // runCatching also catches OutOfMemoryError: a bad file shows "not a share file".
    private suspend fun peekInner(context: Context, src: Uri): Preview? = runCatching {
        val p = read(context, src, staging = null) ?: return null
        val nowInstant = Instant.now()
        val now = nowInstant.toString()
        val project = embeddedProject(p, now)
        val existsLocally = project?.let { TrailkeeperDb.db.projectDao().getById(it.id) != null } ?: true
        val preview = Preview(
            scope = p.scope,
            primaryName = p.manifest["primaryName"] as? String ?: "",
            exportedBy = p.manifest["exportedBy"] as? String ?: "",
            project = project,
            projectExistsLocally = existsLocally,
        )
        try {
            val rows = scopedRows(p, now)
            val counts = ShareImportRules.Counts()
            plan(TrailkeeperDb.db, rows, nowInstant, counts)
            preview.copy(added = counts.added, updated = counts.updated, kept = counts.kept)
        } catch (e: ShareImportRules.RejectedException) {
            preview.copy(problem = e.message)
        }
    }.getOrNull()

    /** The project row of the bundle. For a project share, only the row
     * whose id is the manifest id. */
    private fun embeddedProject(p: Parsed, now: String): ProjectEntity? {
        val rows = p.tables["projects"]?.let { list<ProjectEntity>(it) } ?: return null
        val primaryId = p.manifest["primaryId"] as? String
        val candidates = if (p.scope == Scope.PROJECT) rows.filter { it.id == primaryId } else rows
        return candidates.firstNotNullOfOrNull { it.sanitized(now) }
    }

    /** The rows of the bundle that the scope allows, sanitized. */
    private class Scoped(
        val tasks: List<TaskEntity>,
        val tracks: List<TrackEntity>,
        val trails: List<TrailEntity>,
        val structures: List<StructureEntity>,
    ) {
        val isEmpty: Boolean
            get() = tasks.isEmpty() && tracks.isEmpty() && trails.isEmpty() && structures.isEmpty()
    }

    /** Applies [ShareImportRules.scopeRows] to each table, then sanitizes.
     * Throws [ShareImportRules.RejectedException]. */
    private fun scopedRows(p: Parsed, now: String): Scoped {
        val primaryId = p.manifest["primaryId"] as? String
        fun json(table: String): String? = if (table in ShareImportRules.tablesFor(p.scope)) p.tables[table] else null
        // Old share files can miss fields (Gson gives null): sanitize every
        // row before use. See Mappers.kt `sanitized`.
        val s = Scoped(
            tasks = json("tasks")?.let { j ->
                ShareImportRules.scopeRows(p.scope, "tasks", list<TaskEntity>(j), primaryId) { it.id }
                    .mapNotNull { it.sanitized(now) }
            }.orEmpty(),
            tracks = json("tracks")?.let { j ->
                ShareImportRules.scopeRows(p.scope, "tracks", list<TrackEntity>(j), primaryId) { it.id }
                    .mapNotNull { it.sanitized(now) }
            }.orEmpty(),
            trails = json("trails")?.let { j ->
                ShareImportRules.scopeRows(p.scope, "trails", list<TrailEntity>(j), primaryId) { it.id }
                    .mapNotNull { it.sanitized(now) }
            }.orEmpty(),
            structures = json("structures")?.let { j ->
                ShareImportRules.scopeRows(p.scope, "structures", list<StructureEntity>(j), primaryId) { it.id }
                    .mapNotNull { it.sanitized(now) }
            }.orEmpty(),
        )
        if (p.scope != Scope.PROJECT && s.isEmpty) {
            throw ShareImportRules.RejectedException("The share file does not contain the shared item.")
        }
        return s
    }

    /** The rows to write (new rows and newer rows), with a future updatedAt
     * clamped to [now]. Counts every decision in [counts]. */
    private suspend fun plan(db: TrailkeeperDb, rows: Scoped, now: Instant, counts: ShareImportRules.Counts): Scoped {
        suspend fun <T> pick(list: List<T>, id: (T) -> String, updatedAt: (T) -> String, local: suspend (String) -> String?): List<T> =
            list.filter { r ->
                val action = ShareImportRules.decide(updatedAt(r), local(id(r)), now)
                counts.count(action)
                action != ShareImportRules.Action.KEEP
            }
        fun clamp(v: String) = ShareImportRules.clampUpdatedAt(v, now)
        return Scoped(
            tasks = pick(rows.tasks, { it.id }, { it.updatedAt }) { db.taskDao().getById(it)?.updatedAt }
                .map { it.copy(updatedAt = clamp(it.updatedAt)) },
            tracks = pick(rows.tracks, { it.id }, { it.updatedAt }) { db.trackDao().getById(it)?.updatedAt }
                .map { it.copy(updatedAt = clamp(it.updatedAt)) },
            trails = pick(rows.trails, { it.id }, { it.updatedAt }) { db.trailDao().getById(it)?.updatedAt }
                .map { it.copy(updatedAt = clamp(it.updatedAt)) },
            structures = pick(rows.structures, { it.id }, { it.updatedAt }) { db.structureDao().getById(it)?.updatedAt }
                .map { it.copy(updatedAt = clamp(it.updatedAt)) },
        )
    }

    /** Applies the bundle. [decision] is required exactly when a prior
     * [peek] reported [Preview.needsProjectDecision] — ignored otherwise. */
    suspend fun import(context: Context, src: Uri, decision: ProjectDecision?): Result =
        ZipSafety.importLock.withLock { importLocked(context, src, decision) }

    private suspend fun importLocked(context: Context, src: Uri, decision: ProjectDecision?): Result =
        withContext(Dispatchers.IO) {
            val db = TrailkeeperDb.db
            val filesDir = context.getExternalFilesDir(null)
                ?: return@withContext Result(false, "Storage is not available")
            runCatching { ZipSafety.deleteStaleStaging(context.cacheDir) }
            val staging = File(context.cacheDir, ZipSafety.SHARE_IMPORT_PREFIX + UUID.randomUUID()).canonicalFile
            try {
                if (!staging.mkdirs()) return@withContext Result(false, "Couldn't create a temporary folder")
                val p = read(context, src, staging)
                    ?: return@withContext Result(false, "Not a Trailkeeper Offgrid share file")
                val nowInstant = Instant.now()
                val now = nowInstant.toString()
                val embeddedProject = embeddedProject(p, now)
                val localProject = embeddedProject?.let { db.projectDao().getById(it.id) }
                val scoped = scopedRows(p, now)

                // The project row is written only when it is not on this phone.
                val targetProjectId: String?
                val importProjectRow: Boolean
                when {
                    p.scope == Scope.PROJECT -> {
                        if (embeddedProject == null) {
                            return@withContext Result(false, "The share file does not contain the project.")
                        }
                        targetProjectId = embeddedProject.id
                        importProjectRow = localProject == null
                    }
                    embeddedProject == null -> {
                        targetProjectId = null
                        importProjectRow = false
                    }
                    localProject != null -> {
                        targetProjectId = embeddedProject.id
                        importProjectRow = false
                    }
                    decision is ProjectDecision.UseExisting -> {
                        targetProjectId = decision.projectId
                        importProjectRow = false
                    }
                    decision is ProjectDecision.CreateNew -> {
                        targetProjectId = embeddedProject.id
                        importProjectRow = true
                    }
                    else -> return@withContext Result(false, "Choose a project first")
                }

                val photoRoot = File(filesDir, "photos").canonicalFile
                val counts = ShareImportRules.Counts()
                val importedTaskIds = db.withTransaction {
                    if (importProjectRow && embeddedProject != null) {
                        db.projectDao().upsert(
                            embeddedProject.copy(
                                updatedAt = ShareImportRules.clampUpdatedAt(embeddedProject.updatedAt, nowInstant),
                            ),
                        )
                    }
                    val w = plan(db, scoped, nowInstant, counts)
                    val pid = targetProjectId
                    // Keep only the photo entries inside the task's own folder.
                    // UPDATE: keep the local photo entries too (merge).
                    // Gson can escape a char to 6 chars, so the output of
                    // ownPhotos is capped again. A row that is then too large
                    // for the CursorWindow is skipped (fitsRow).
                    val tasks = w.tasks.mapNotNull { t ->
                        val own = if (ShareImportRules.isSafeDirName(t.id)) {
                            TextLimits.capPhotosJson(ShareImportRules.ownPhotos(t.photosJson, File(photoRoot, t.id)))
                        } else {
                            "[]"
                        }
                        val local = db.taskDao().getById(t.id)
                        val photos = if (local != null) ShareImportRules.mergePhotos(local.photosJson, own) else own
                        val row = t.copy(projectId = pid ?: t.projectId, photosJson = photos)
                        if (row.fitsRow()) {
                            row
                        } else {
                            counts.skip(if (local != null) ShareImportRules.Action.UPDATE else ShareImportRules.Action.ADD)
                            null
                        }
                    }
                    db.taskDao().upsertAll(tasks)
                    db.trackDao().upsertAll(if (pid != null) w.tracks.map { it.copy(projectId = pid) } else w.tracks)
                    db.trailDao().upsertAll(if (pid != null) w.trails.map { it.copy(projectId = pid) } else w.trails)
                    db.structureDao().upsertAll(
                        if (pid != null) w.structures.map { it.copy(projectId = pid) } else w.structures,
                    )
                    // The share's own type rows are not copied (they could reorder
                    // or flood the user's list). The repair adds only the types
                    // that the imported structures use, at the end of the list.
                    StructureTypeRepair.ensure(db)
                    tasks.map { it.id }
                }

                // The DB is committed. Move only the staged photos of the
                // imported tasks (photos/<taskId>/...) into photos/.
                // Merge: a file that already exists there is never overwritten.
                try {
                    for (id in importedTaskIds) {
                        if (!ShareImportRules.isSafeDirName(id)) continue
                        val dir = File(staging, id).canonicalFile
                        if (dir.parentFile != staging || !dir.isDirectory) continue
                        ZipSafety.moveTree(dir, File(photoRoot, id), overwrite = false)
                    }
                } catch (e: Exception) {
                    return@withContext Result(
                        false,
                        "Data imported, but the photos failed: ${e.message ?: "unknown error"}",
                    )
                }

                val projectKept = p.scope == Scope.PROJECT && !importProjectRow
                Result(true, ShareImportRules.describe(p.scope, counts, projectKept))
            } catch (e: CancellationException) {
                throw e
            } catch (e: ShareImportRules.RejectedException) {
                Result(false, e.message ?: "Import failed")
            } catch (e: OutOfMemoryError) {
                Result(false, "The share file is too large to import on this phone")
            } catch (e: Throwable) {
                Result(false, e.message ?: "Import failed")
            } finally {
                runCatching { staging.deleteRecursively() }
            }
        }

    // Array<T>::class.java for a reified T (the same trick Backup.kt uses)
    // was observed on-device to hand Gson a type it resolves to raw
    // LinkedTreeMap elements instead of T - TypeToken.getParameterized is
    // the documented, reliable way to deserialize a generic List<T>.
    // filterNotNull: a `null` element in the JSON array is dropped.
    private inline fun <reified T> list(json: String): List<T> {
        val type = com.google.gson.reflect.TypeToken.getParameterized(List::class.java, T::class.java).type
        val parsed: List<T?>? = plain.fromJson(json, type)
        return parsed.orEmpty().filterNotNull()
    }
}
