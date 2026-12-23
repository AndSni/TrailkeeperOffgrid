package com.asnidev.trailkeeperoffgrid.data

import com.asnidev.trailkeeperoffgrid.data.ShareBundle.Scope
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.io.File
import java.time.Instant
import java.time.OffsetDateTime

/**
 * The rules of a share import, as pure functions (no Android, no database),
 * so that JVM unit tests can check them. [ShareBundle] applies them.
 *
 *  - Scope filter: an import writes only the tables of its scope. A task,
 *    route, trail or structure share writes only the one row whose id is
 *    the manifest id. A project share writes at most [MAX_ROWS_PER_TABLE]
 *    rows per table.
 *  - Newer wins: for a row whose id is already on this phone, the shared
 *    row replaces it only when its `updatedAt` is later. A future
 *    `updatedAt` counts as "now", so a wrong clock cannot win for ever.
 */
object ShareImportRules {
    const val MAX_ROWS_PER_TABLE = 10_000

    /** The share file breaks a rule. [message] is for the user. */
    class RejectedException(message: String) : Exception(message)

    enum class Action { ADD, UPDATE, KEEP }

    /** How many rows an import adds, updates and keeps. */
    class Counts {
        var added = 0
        var updated = 0
        var kept = 0

        /** Rows that were too large to write (see `fitsRow`). */
        var skipped = 0

        /** Moves one row that [count] counted as [action] to [skipped]. */
        fun skip(action: Action) {
            when (action) {
                Action.ADD -> added--
                Action.UPDATE -> updated--
                Action.KEEP -> kept--
            }
            skipped++
        }

        fun count(action: Action) {
            when (action) {
                Action.ADD -> added++
                Action.UPDATE -> updated++
                Action.KEEP -> kept++
            }
        }
    }

    /** The row tables (not the project row) that an import of [scope] writes. */
    fun tablesFor(scope: Scope): Set<String> = when (scope) {
        Scope.PROJECT -> setOf("tasks", "tracks", "trails", "structures")
        Scope.TASK -> setOf("tasks")
        Scope.ROUTE -> setOf("tracks")
        Scope.TRAIL -> setOf("trails")
        Scope.STRUCTURE -> setOf("structures")
    }

    private fun tableLabel(table: String): String = when (table) {
        "tracks" -> "routes"
        else -> table
    }

    /**
     * The rows of [table] that an import of [scope] may write. [idOf] can
     * return null (Gson does not run the constructor). Throws
     * [RejectedException] for a project share with too many rows.
     */
    fun <T> scopeRows(
        scope: Scope,
        table: String,
        rows: List<T>,
        primaryId: String?,
        idOf: (T) -> String?,
    ): List<T> {
        if (table !in tablesFor(scope)) return emptyList()
        if (scope == Scope.PROJECT) {
            if (rows.size > MAX_ROWS_PER_TABLE) {
                throw RejectedException(
                    "The share file has more than $MAX_ROWS_PER_TABLE ${tableLabel(table)}. The app cannot import it.",
                )
            }
            return rows.distinctBy(idOf)
        }
        if (primaryId.isNullOrEmpty()) return emptyList()
        return rows.filter { idOf(it) == primaryId }.take(1)
    }

    /** An ISO-8601 time, or null when [s] is not one. */
    fun parseTime(s: String?): Instant? {
        if (s.isNullOrBlank()) return null
        return runCatching { Instant.parse(s) }.getOrNull()
            ?: runCatching { OffsetDateTime.parse(s).toInstant() }.getOrNull()
    }

    /** [updatedAt], or [now] when it is later than [now]. A value that is not
     * a time stays as it is. */
    fun clampUpdatedAt(updatedAt: String, now: Instant): String {
        val t = parseTime(updatedAt) ?: return updatedAt
        return if (t.isAfter(now)) now.toString() else updatedAt
    }

    /**
     * Newer wins. [localUpdatedAt] null means that the id is not on this
     * phone (ADD). The shared row replaces the local row (UPDATE) only when
     * its time, clamped to [now], is later. A shared row without a valid
     * time never replaces a local row.
     */
    fun decide(incomingUpdatedAt: String?, localUpdatedAt: String?, now: Instant): Action {
        if (localUpdatedAt == null) return Action.ADD
        val incoming = parseTime(incomingUpdatedAt)?.let { if (it.isAfter(now)) now else it }
            ?: return Action.KEEP
        val local = parseTime(localUpdatedAt) ?: return Action.UPDATE
        return if (incoming.isAfter(local)) Action.UPDATE else Action.KEEP
    }

    /** True when [id] can be the photo folder name of a task. A name that
     * starts with "report-" is the folder of a trail report, so it is refused. */
    fun isSafeDirName(id: String?): Boolean =
        !id.isNullOrBlank() && id != "." && id != ".." &&
            !id.startsWith("report-", ignoreCase = true) &&
            id.none { it == '/' || it == '\\' || it == '\u0000' }

    /** True when [path] resolves (canonical path) to a file inside [dir]. */
    fun isInsideDir(path: String, dir: File): Boolean =
        runCatching {
            File(path).canonicalPath.startsWith(dir.canonicalPath + File.separator)
        }.getOrDefault(false)

    /** The `url` of a photo entry, or null. */
    private fun photoUrl(el: JsonElement): String? =
        (el as? JsonObject)?.get("url")?.takeIf { it.isJsonPrimitive }?.asString

    private fun photoArray(json: String): JsonArray? =
        runCatching { JsonParser.parseString(json.ifBlank { "[]" }) as? JsonArray }.getOrNull()

    /**
     * The entries of [photosJson] whose `url` is inside [ownDir] (the photo
     * folder of the item). An imported url can point to the files of an
     * other item; a later photo delete would then delete that file. Bad JSON
     * gives "[]".
     */
    fun ownPhotos(photosJson: String, ownDir: File): String {
        val arr = photoArray(photosJson) ?: return "[]"
        val kept = JsonArray()
        arr.forEach { el -> if (photoUrl(el)?.let { isInsideDir(it, ownDir) } == true) kept.add(el) }
        return kept.toString()
    }

    /**
     * [local] photo entries plus the [incoming] entries that are not in
     * [local] (same `id` or same file name). For a newer-wins UPDATE, so
     * that the local photos stay. An entry that makes the result longer
     * than [TextLimits.MAX_PHOTOS_JSON_CHARS] is not added.
     */
    fun mergePhotos(local: String, incoming: String): String {
        val out = photoArray(local) ?: JsonArray()
        if (out.toString().length > TextLimits.MAX_PHOTOS_JSON_CHARS) return local
        val ids = HashSet<String>()
        val names = HashSet<String>()
        fun remember(el: JsonElement) {
            (el as? JsonObject)?.get("id")?.takeIf { it.isJsonPrimitive }?.asString
                ?.takeIf { it.isNotEmpty() }?.let(ids::add)
            photoUrl(el)?.let { File(it).name }?.takeIf { it.isNotEmpty() }?.let(names::add)
        }
        out.forEach(::remember)
        var length = out.toString().length
        photoArray(incoming)?.forEach { el ->
            val o = el as? JsonObject ?: return@forEach
            val id = o.get("id")?.takeIf { it.isJsonPrimitive }?.asString.orEmpty()
            val name = photoUrl(o)?.let { File(it).name }.orEmpty()
            if ((id.isNotEmpty() && id in ids) || (name.isNotEmpty() && name in names)) return@forEach
            val add = o.toString().length + 1
            if (length + add > TextLimits.MAX_PHOTOS_JSON_CHARS) return@forEach
            out.add(o)
            length += add
            remember(o)
        }
        return out.toString()
    }

    /** The result message of an import. */
    fun describe(scope: Scope, counts: Counts, projectKept: Boolean): String {
        val what = when (scope) {
            Scope.PROJECT -> "Project"
            Scope.TASK -> "Task"
            Scope.ROUTE -> "Route"
            Scope.TRAIL -> "Trail"
            Scope.STRUCTURE -> "Structure"
        }
        return buildString {
            append("$what imported. Added: ${counts.added}. Updated: ${counts.updated}. Kept: ${counts.kept}.")
            if (counts.kept > 0) append(" Kept means that the copy on this phone is the same or newer.")
            if (projectKept) append(" The project details on this phone did not change.")
            if (counts.skipped > 0) append(" Skipped (too large): ${counts.skipped}.")
        }
    }
}
