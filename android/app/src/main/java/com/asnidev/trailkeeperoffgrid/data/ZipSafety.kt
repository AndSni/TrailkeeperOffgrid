package com.asnidev.trailkeeperoffgrid.data

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * Limits for reading an untrusted zip (backup restore, share import), so
 * that a crafted file cannot fill the RAM or the disk (zip bomb) or write
 * outside the staging folder (zip-slip). No Android types: unit-tested on
 * the JVM.
 */
object ZipSafety {
    /** One restore or share import at a time: each one starts with
     * [deleteStaleStaging], which would otherwise delete the staging folder
     * of a run that is still in progress (and, in replace mode, lose photos). */
    val importLock = kotlinx.coroutines.sync.Mutex()

    const val MAX_ENTRIES = 20_000
    const val MAX_TOTAL_BYTES = 4L * 1024 * 1024 * 1024
    const val DISK_MARGIN_BYTES = 200L * 1024 * 1024
    const val MAX_MANIFEST_BYTES = 64 * 1024
    const val MAX_JSON_ENTRY_BYTES = 32 * 1024 * 1024

    /** Prefixes of the staging folders in `cacheDir`. */
    const val RESTORE_PREFIX = "restore-"
    const val SHARE_IMPORT_PREFIX = "share-import-"

    /** A limit was hit. The message is for the user. */
    class LimitException(message: String) : IOException(message)

    /** Reads all of [input], but throws when it is larger than [max] bytes. */
    fun readBounded(input: InputStream, max: Int, what: String): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > max) throw LimitException("The file is not valid: $what is too large")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** Total byte limit for one staging folder: 4 GB, or the free space minus a margin. */
    fun stagingLimit(staging: File): Long =
        minOf(MAX_TOTAL_BYTES, staging.usableSpace - DISK_MARGIN_BYTES).coerceAtLeast(0L)

    /**
     * Counts the zip entries and writes photo entries into [staging] with
     * a total byte limit. [staging] must exist. Call [onEntry] once for each
     * zip entry (of any type).
     */
    class Extractor(
        staging: File,
        private val maxBytes: Long = stagingLimit(staging),
        private val maxEntries: Int = MAX_ENTRIES,
    ) {
        private val root: File = staging.canonicalFile
        var entries = 0
            private set
        var bytes = 0L
            private set
        var files = 0
            private set

        fun onEntry() {
            entries++
            if (entries > maxEntries) throw LimitException("The file has too many entries (more than $maxEntries)")
        }

        /** Writes [input] to [relPath] under the staging folder. Returns
         * false (and writes nothing) when the path resolves outside it. */
        fun extract(relPath: String, input: InputStream): Boolean {
            val out = safeChild(root, relPath) ?: return false
            out.parentFile?.mkdirs()
            out.outputStream().use { o ->
                val buf = ByteArray(8192)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    bytes += n
                    if (bytes > maxBytes) {
                        throw LimitException("The file is too large to import, or the phone storage is full")
                    }
                    o.write(buf, 0, n)
                }
            }
            files++
            return true
        }
    }

    /** True when [name] can be one path segment: not empty, not "." or "..",
     * and without '/', '\\', NUL or another control char. Primary keys become
     * folder and file names, so "x/../<otherId>" must not pass. */
    fun isSafePathSegment(name: String?): Boolean =
        !name.isNullOrEmpty() && name != "." && name != ".." &&
            name.none { it == '/' || it == '\\' || Character.isISOControl(it) }

    /** The file [name] directly inside [root], or null when [name] is blank,
     * is not one safe path segment, or resolves to an other folder. */
    fun directChild(root: File, name: String): File? = runCatching {
        if (name.isBlank() || !isSafePathSegment(name) || File(name).name != name) return@runCatching null
        val base = root.canonicalFile
        File(base, name).takeIf { it.canonicalFile.parentFile == base }
    }.getOrNull()

    /** Returns the canonical file for [relPath] under [root], or null when
     * it resolves to [root] itself or outside of it (zip-slip). */
    fun safeChild(root: File, relPath: String): File? {
        if (relPath.isEmpty()) return null
        val base = root.canonicalFile
        val out = File(base, relPath).canonicalFile
        return if (out.path.startsWith(base.path + File.separator)) out else null
    }

    /**
     * Moves every file under [from] to the same relative path under [to].
     * `cacheDir` and the external files dir can be on different file
     * systems, so a failed rename falls back to copy + delete. When
     * [overwrite] is false, a file that exists at the destination stays
     * and the staged file is skipped.
     */
    fun moveTree(from: File, to: File, overwrite: Boolean) {
        if (!to.exists() && from.renameTo(to)) return
        from.walkTopDown().filter { it.isFile }.forEach { f ->
            val dest = File(to, f.relativeTo(from).path)
            if (!overwrite && dest.exists()) return@forEach
            dest.parentFile?.mkdirs()
            if (!f.renameTo(dest)) {
                f.copyTo(dest, overwrite = overwrite)
                f.delete()
            }
        }
    }

    /**
     * Replaces [target] with the content of [staging]. The old [target] is
     * renamed to `<name>.old` first, deleted only after a successful move,
     * and put back when the move fails.
     */
    fun replaceTree(staging: File, target: File) {
        val old = File(target.parentFile, target.name + ".old")
        if (old.exists() && !old.deleteRecursively()) {
            throw IOException("Couldn't delete the old folder ${old.name}")
        }
        val hadOld = target.exists()
        if (hadOld && !target.renameTo(old)) throw IOException("Couldn't move the old ${target.name} folder aside")
        try {
            moveTree(staging, target, overwrite = true)
        } catch (e: Exception) {
            target.deleteRecursively()
            if (hadOld && !old.renameTo(target)) {
                throw IOException("Photo restore failed and the old photos stay in ${old.name}: ${e.message}", e)
            }
            throw e
        }
        if (hadOld) old.deleteRecursively()
    }

    /** Deletes staging folders that an earlier, interrupted restore or import left in [cacheDir]. */
    fun deleteStaleStaging(cacheDir: File) {
        cacheDir.listFiles()?.forEach { f ->
            if (f.isDirectory && (f.name.startsWith(RESTORE_PREFIX) || f.name.startsWith(SHARE_IMPORT_PREFIX))) {
                f.deleteRecursively()
            }
        }
    }
}
