package com.asnidev.trailkeeperoffgrid.ui.settings

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.asnidev.trailkeeperoffgrid.data.Backup
import com.asnidev.trailkeeperoffgrid.data.HourValue
import com.asnidev.trailkeeperoffgrid.data.HourValuePrefs
import com.asnidev.trailkeeperoffgrid.data.Identity
import com.asnidev.trailkeeperoffgrid.data.LocalStore
import com.asnidev.trailkeeperoffgrid.data.MapDisplayPrefs
import com.asnidev.trailkeeperoffgrid.data.MapScopePrefs
import com.asnidev.trailkeeperoffgrid.data.OfflineEstimate
import com.asnidev.trailkeeperoffgrid.data.OfflineMaps
import com.asnidev.trailkeeperoffgrid.data.Reminders
import com.asnidev.trailkeeperoffgrid.data.ThemePrefs
import com.asnidev.trailkeeperoffgrid.data.local.InspectionFormEntity
import com.asnidev.trailkeeperoffgrid.data.local.JobTypeEntity
import com.asnidev.trailkeeperoffgrid.data.local.ProjectEntity
import com.asnidev.trailkeeperoffgrid.data.local.StructureTypeEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailkeeperDb
import com.asnidev.trailkeeperoffgrid.model.InspectionFieldDto
import kotlinx.coroutines.Job
import org.maplibre.android.geometry.LatLngBounds
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Shortest time between two progress updates of the download UI. */
private const val MAX_AREA_NAME = 80
private const val PROGRESS_UI_MS = 500L

data class RegionDownloadUi(
    val completed: Long = 0,
    val required: Long = 0,
    val bytes: Long = 0,
    val running: Boolean = true,
    val error: String? = null,
    /** Offline-store id of the region once it exists. */
    val regionId: Long? = null,
    /** Fixed size estimate shown as the total, see OfflineEstimate. */
    val fallbackBytes: Long? = null,
) {
    val fraction: Float
        get() = if (required > 0) (completed.toFloat() / required).coerceIn(0f, 1f) else 0f

    val projectedTotal: Long?
        get() = OfflineEstimate.displayTotal(bytes, fallbackBytes)
}

/** "Paused · 34 % · 120 MB" for a region that is not complete. */
fun pausedText(r: OfflineMaps.DownloadedRegion): String {
    val pct = if (r.requiredResources > 0)
        (r.completedResources * 100 / r.requiredResources).coerceIn(0, 99) else 0
    return "Paused · $pct % · ${humanBytes(r.sizeBytes)}"
}

/** "Download all" progress: leaf [index] of [count] (1-based) of one country. */
data class QueueUi(
    val countryId: String,
    val countryName: String,
    val index: Int,
    val count: Int,
    val currentName: String,
    /** True after "Stop after this region": the queue ends when the current region ends. */
    val stopping: Boolean = false,
)

data class StorageUi(
    val dbBytes: Long = 0,
    val photoBytes: Long = 0,
    val trackBytes: Long = 0,
    val tileBytes: Long = 0,
) {
    val total get() = dbBytes + photoBytes + trackBytes + tileBytes
}

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx get() = getApplication<Application>()

    val displayName: StateFlow<String> =
        Identity.displayNameFlow()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), Identity.rawDisplayName())

    val quickPresets = MutableStateFlow<List<OfflineMaps.Preset>>(emptyList())
    val countries = MutableStateFlow<List<OfflineMaps.Preset>>(emptyList())
    val downloadedRegions = MutableStateFlow<List<OfflineMaps.DownloadedRegion>>(emptyList())
    /** False until the first [refreshRegions] finishes, so the UI does not say "none" too early. */
    val regionsLoaded = MutableStateFlow(false)

    private val _queue = MutableStateFlow<QueueUi?>(null)
    /** The running "Download all" queue, or null. In memory only. */
    val queue: StateFlow<QueueUi?> = _queue.asStateFlow()

    /** preset id -> live download state */
    val downloads = MutableStateFlow<Map<String, RegionDownloadUi>>(emptyMap())

    val storage = MutableStateFlow(StorageUi())

    val remindersEnabled: StateFlow<Boolean> =
        Reminders.enabledFlow(ctx)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    val themeMode: StateFlow<ThemePrefs.Mode> =
        ThemePrefs.modeFlow()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemePrefs.mode())

    val themeAccent: StateFlow<String> =
        ThemePrefs.accentFlow()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ThemePrefs.accent())

    val mapScopeRadiusM: StateFlow<Double> =
        MapScopePrefs.radiusMFlow()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MapScopePrefs.radiusM())

    val markerRadiusDp: StateFlow<Double> =
        MapDisplayPrefs.markerRadiusDpFlow()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MapDisplayPrefs.markerRadiusDp())

    val lastBackup: StateFlow<String?> =
        Backup.lastBackupFlow(ctx)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val projects: StateFlow<List<ProjectEntity>> =
        TrailkeeperDb.db.projectDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val structureTypes: StateFlow<List<StructureTypeEntity>> =
        TrailkeeperDb.db.structureTypeDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val jobTypes: StateFlow<List<JobTypeEntity>> =
        TrailkeeperDb.db.jobTypeDao().observeAll()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Active inspection forms only (deleted-but-used forms stay hidden). */
    val inspectionForms: StateFlow<List<InspectionFormEntity>> =
        TrailkeeperDb.db.inspectionFormDao().observeAll()
            .map { list -> list.filter { it.isActive } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Null when the user has set no value for a volunteer hour. */
    val hourValue: StateFlow<HourValue?> =
        HourValuePrefs.flow()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message.asStateFlow()

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy.asStateFlow()

    init {
        viewModelScope.launch {
            quickPresets.value = OfflineMaps.quickPresets(ctx)
            countries.value = OfflineMaps.countries(ctx)
        }
        refreshRegions()
        refreshStorage()
    }

    fun saveDisplayName(name: String) {
        viewModelScope.launch { Identity.setDisplayName(name) }
    }

    fun setThemeMode(mode: ThemePrefs.Mode) {
        viewModelScope.launch { ThemePrefs.setMode(mode) }
    }

    fun setThemeAccent(key: String) {
        viewModelScope.launch { ThemePrefs.setAccent(key) }
    }

    fun setMapScopeRadiusM(meters: Double) {
        viewModelScope.launch { MapScopePrefs.setRadiusM(meters) }
    }

    fun setMarkerRadiusDp(dp: Double) {
        viewModelScope.launch { MapDisplayPrefs.setMarkerRadiusDp(dp) }
    }

    fun refreshRegions() {
        viewModelScope.launch {
            downloadedRegions.value = runCatching { OfflineMaps.downloaded(ctx) }.getOrDefault(emptyList())
            regionsLoaded.value = true
        }
    }

    fun refreshStorage() {
        viewModelScope.launch {
            val s = LocalStore.storage()
            val tiles = runCatching { OfflineMaps.totalBytes(ctx) }.getOrDefault(0L)
            storage.value = StorageUi(s.dbBytes, s.photoBytes, s.trackBytes, tiles)
        }
    }

    private val jobs = HashMap<String, Job>()
    private var queueJob: Job? = null
    private var queueStop = false

    /** Key of the [downloads] entry for a stored region: the preset id, else the region id. */
    fun keyFor(r: OfflineMaps.DownloadedRegion): String =
        downloads.value.entries.firstOrNull { it.value.regionId == r.id }?.key
            ?: OfflineMaps.leavesOf(quickPresets.value + countries.value).firstOrNull { it.name == r.name }?.id ?: "region:${r.id}"

    fun downloadPreset(preset: OfflineMaps.Preset) {
        val est = preset.estimate
        if (preset.regions.isNotEmpty()) {
            _message.value = "Choose a region of ${preset.name} to download."
            return
        }
        if (est.tooLarge) {
            _message.value = "That area is too large to download in one go — try a smaller region."
            return
        }
        launchDownload(
            preset.id, preset.name, est.bytes,
            OfflineMaps.download(ctx, preset.name, preset.bounds),
        )
    }

    /** Leaves of [country] that are not saved complete (matched by name), in list order. */
    fun remainingLeaves(country: OfflineMaps.Preset): List<OfflineMaps.Preset> {
        val done = downloadedRegions.value.filter { it.complete }.map { it.name }.toSet()
        return country.allLeaves().filter { it.name !in done }
    }

    /** Free bytes of the app storage, 0 when unknown. */
    fun freeBytes(): Long =
        runCatching { android.os.StatFs(ctx.filesDir.path).availableBytes }.getOrDefault(0L)

    /**
     * Downloads all missing regions of [country] one after another. Paused
     * regions resume. The queue stops on Pause, Cancel, [stopQueue], a failure
     * or the tile limit; saved regions stay. Calling it again continues.
     */
    fun downloadAll(country: OfflineMaps.Preset) {
        if (queueJob?.isActive == true || jobs.values.any { it.isActive }) {
            _message.value = "Another map download is running. Pause or cancel it first."
            return
        }
        queueStop = false
        queueJob = viewModelScope.launch {
            try {
                var stored = runCatching { OfflineMaps.downloaded(ctx) }.getOrDefault(emptyList())
                downloadedRegions.value = stored
                val todo = remainingLeaves(country)
                if (todo.isEmpty()) {
                    _message.value = "All regions of ${country.name} are saved."
                    return@launch
                }
                var allSaved = true
                for ((i, leaf) in todo.withIndex()) {
                    if (queueStop) { allSaved = false; break }
                    _queue.value = QueueUi(country.id, country.name, i + 1, todo.size, leaf.name)
                    stored = runCatching { OfflineMaps.downloaded(ctx) }.getOrDefault(stored)
                    downloadedRegions.value = stored
                    if (stored.any { it.complete && it.name == leaf.name }) continue
                    val paused = stored.firstOrNull { it.name == leaf.name && !it.complete }
                    val started = if (paused != null) {
                        resumeRegion(paused)
                        jobs[keyFor(paused)]
                    } else {
                        downloadPreset(leaf)
                        jobs[leaf.id]
                    }
                    if (started == null) { allSaved = false; break }
                    started.join()
                    stored = runCatching { OfflineMaps.downloaded(ctx) }.getOrDefault(stored)
                    downloadedRegions.value = stored
                    if (queueStop || stored.none { it.complete && it.name == leaf.name }) {
                        allSaved = false
                        break
                    }
                }
                if (allSaved) _message.value = "All regions of ${country.name} are saved."
            } finally {
                _queue.value = null
                queueJob = null
            }
        }
    }

    /** Stops the "Download all" queue after the current region; it does not touch that region. */
    fun stopQueue() {
        queueStop = true
        _queue.value = _queue.value?.copy(stopping = true)
    }

    /**
     * Downloads a user-chosen box. The key is "area:<name>"; the name is made
     * unique among stored regions and presets. Returns true when it started.
     */
    fun downloadArea(name: String, west: Double, south: Double, east: Double, north: Double): Boolean {
        if (!west.isFinite() || !south.isFinite() || !east.isFinite() || !north.isFinite()) return false
        if (west >= east || south >= north) return false
        val est = OfflineEstimate.estimate(west, south, east, north)
        if (est.tooLarge) {
            _message.value = "That area is too large to download in one go — zoom in."
            return false
        }
        val taken = downloadedRegions.value.map { it.name }.toSet() +
            OfflineMaps.leavesOf(quickPresets.value + countries.value).map { it.name }
        // No control characters (a pasted newline) and a sane length: the name
        // goes into the region metadata and every list row.
        val base = name.filterNot { it.isISOControl() }.trim().take(MAX_AREA_NAME).trim().ifBlank { return false }
        var unique = base
        var n = 2
        while (unique in taken || "area:$unique" in downloads.value) unique = "$base ($n)".also { n++ }
        return launchDownload(
            "area:$unique", unique, est.bytes,
            OfflineMaps.download(ctx, unique, LatLngBounds.from(north, east, south, west)),
        )
    }

    /** Continues a paused or incomplete region. MapLibre keeps the finished tiles. */
    fun resumeRegion(r: OfflineMaps.DownloadedRegion) {
        // Same number as before the download when the region is a known country.
        val fallback = OfflineMaps.leavesOf(quickPresets.value + countries.value).firstOrNull { it.name == r.name }?.estimate?.bytes
            ?: if (r.requiredResources > 0) OfflineEstimate.bytesForResources(r.requiredResources) else null
        launchDownload(
            keyFor(r), r.name, fallback, OfflineMaps.resume(ctx, r.id),
            RegionDownloadUi(r.completedResources, r.requiredResources, r.sizeBytes, regionId = r.id, fallbackBytes = fallback),
        )
    }

    private fun launchDownload(
        key: String,
        name: String,
        fallback: Long?,
        flow: Flow<OfflineMaps.Event>,
        initial: RegionDownloadUi = RegionDownloadUi(fallbackBytes = fallback),
    ): Boolean {
        if (jobs.values.any { it.isActive }) {
            _message.value = "Another map download is running. Pause or cancel it first."
            return false
        }
        downloads.update { it + (key to initial) }
        val job = viewModelScope.launch {
            // MapLibre reports progress after every resource (hundreds per
            // second). One UI update per report re-laid out the whole Settings
            // screen and blocked the main thread (ANR), so progress is limited
            // to one update per PROGRESS_UI_MS. Other events pass at once.
            var lastProgressUi = 0L
            try {
                flow.collect { ev ->
                    val cur = downloads.value[key] ?: initial
                    when (ev) {
                        is OfflineMaps.Event.Created -> {
                            downloads.update { it + (key to cur.copy(regionId = ev.id)) }
                            refreshRegions()
                        }
                        is OfflineMaps.Event.Progress -> {
                            val now = android.os.SystemClock.uptimeMillis()
                            if (now - lastProgressUi >= PROGRESS_UI_MS || ev.completed >= ev.required) {
                                lastProgressUi = now
                                downloads.update {
                                    it + (key to cur.copy(
                                        completed = ev.completed, required = ev.required,
                                        bytes = ev.bytes, running = true, error = null,
                                    ))
                                }
                            }
                        }
                        OfflineMaps.Event.Complete -> {
                            downloads.update { it - key }
                            _message.value = "\"$name\" saved for offline use."
                            refreshRegions(); refreshStorage()
                        }
                        is OfflineMaps.Event.Retrying -> {
                            val text = "Slow network. Retrying\u2026 (${ev.message.take(60)})"
                            if (cur.error != text) {
                                downloads.update { it + (key to cur.copy(running = true, error = text)) }
                            }
                        }
                        is OfflineMaps.Event.Failed -> {
                            downloads.update { it + (key to cur.copy(running = false, error = ev.message)) }
                            _message.value = "Download failed: ${ev.message}"
                            refreshRegions(); refreshStorage()
                        }
                        is OfflineMaps.Event.TileLimit -> {
                            downloads.update { it + (key to cur.copy(running = false, error = "area too large")) }
                            _message.value = "That area is too large to download in one go — try a smaller region."
                            refreshRegions(); refreshStorage()
                        }
                    }
                }
            } finally {
                jobs.remove(key)
            }
        }
        jobs[key] = job
        return true
    }

    /** Stops the download and keeps the region; it shows as paused and can resume. */
    fun pauseDownload(key: String) {
        stopQueue()
        val job = jobs[key]
        viewModelScope.launch {
            job?.cancelAndJoin()
            downloads.update { it - key }
            refreshRegions(); refreshStorage()
        }
    }

    /** Stops the download and deletes the region (the UI asks first). */
    fun cancelDownload(key: String) {
        stopQueue()
        val job = jobs[key]
        viewModelScope.launch {
            job?.cancelAndJoin()
            // Read the id after the job ends: a Created event can arrive
            // while the job stops.
            val id = downloads.value[key]?.regionId
            downloads.update { it - key }
            if (id != null) OfflineMaps.delete(ctx, id)
            _message.value = "Download cancelled."
            refreshRegions(); refreshStorage()
        }
    }

    fun deleteRegion(id: Long, name: String) {
        viewModelScope.launch {
            OfflineMaps.delete(ctx, id)
            _message.value = "Deleted \"$name\"."
            refreshRegions(); refreshStorage()
        }
    }

    fun purgeResolvedReportPhotos() {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val (reports, files, bytes) = LocalStore.purgeResolvedReportPhotos()
            _busy.value = false
            _message.value =
                if (files == 0) "No photos on resolved reports to clear."
                else "Cleared $files photo(s) from $reports resolved report(s), freed ${humanBytes(bytes)}. Report data kept."
            refreshStorage()
        }
    }

    fun purgeCompletedTaskPhotos() {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val (tasks, files, bytes) = LocalStore.purgeDoneTaskPhotos()
            _busy.value = false
            _message.value =
                if (files == 0) "No photos on completed tasks to clear."
                else "Cleared $files photo(s) from $tasks completed task(s), freed ${humanBytes(bytes)}. Task data kept."
            refreshStorage()
        }
    }

    fun setReminders(on: Boolean) {
        viewModelScope.launch { Reminders.setEnabled(ctx, on) }
    }

    fun checkRemindersNow() {
        Reminders.runNow(ctx)
        _message.value = "Checking for inspection-due and overdue tasks…"
    }

    fun exportBackup(dest: Uri) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val r = Backup.exportWorkspace(ctx, dest)
            _busy.value = false
            _message.value = if (r.ok) "Backup saved." else "Backup failed: ${r.detail}"
        }
    }

    fun restoreBackup(src: Uri, replace: Boolean) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val r = Backup.importWorkspace(ctx, src, replace)
            _busy.value = false
            _message.value =
                if (r.ok) "Restored. ${r.detail}" else "Restore failed: ${r.detail}"
            refreshStorage()
        }
    }

    fun exportGpx(dest: Uri) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val r = Backup.exportGpxBundle(ctx, dest, Identity.displayName())
            _busy.value = false
            _message.value = if (r.ok) "GPX exported: ${r.detail}" else "GPX export failed: ${r.detail}"
        }
    }

    fun importGpx(src: Uri, projectId: String) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            val r = Backup.importGpx(ctx, src, projectId)
            _busy.value = false
            _message.value = if (r.ok) r.detail else "GPX import failed: ${r.detail}"
        }
    }

    fun addStructureType(label: String) {
        viewModelScope.launch {
            runCatching { LocalStore.addStructureType(label) }
                .onFailure { e -> _message.value = e.message ?: "Couldn't add the type" }
        }
    }

    fun renameStructureType(key: String, label: String) {
        viewModelScope.launch {
            runCatching { LocalStore.renameStructureType(key, label) }
                .onFailure { e -> _message.value = e.message ?: "Couldn't rename the type" }
        }
    }

    fun deleteStructureType(key: String) {
        viewModelScope.launch {
            runCatching { LocalStore.deleteStructureType(key) }
                .onFailure { e -> _message.value = e.message ?: "Couldn't delete the type" }
        }
    }

    /** Saves the hour value. Returns an error text, or null on success (via [onResult]). */
    fun saveHourValue(amountText: String, currency: String, onResult: (String?) -> Unit) {
        val amount = amountText.trim().replace(',', '.').toDoubleOrNull()
        if (amount == null) {
            onResult("Enter the value as a number")
            return
        }
        viewModelScope.launch {
            val err = runCatching { HourValuePrefs.set(amount, currency) }
                .exceptionOrNull()?.let { it.message ?: "Couldn't save the value" }
            if (err == null) _message.value = "Hour value saved"
            onResult(err)
        }
    }

    fun clearHourValue() {
        viewModelScope.launch {
            runCatching { HourValuePrefs.clear() }
                .onFailure { e -> _message.value = e.message ?: "Couldn't clear the value" }
        }
    }

    /** [onResult] gets an error text, or null on success. */
    fun saveJobType(
        id: String?, label: String, unit: String, crew: Int, rate: Double?,
        onResult: (String?) -> Unit,
    ) {
        viewModelScope.launch {
            val err = runCatching {
                if (id == null) LocalStore.addJobType(label, unit, crew, rate)
                else LocalStore.updateJobType(id, label, unit, crew, rate)
            }.exceptionOrNull()?.let { it.message ?: "Couldn't save the job type" }
            onResult(err)
        }
    }

    fun deleteJobType(id: String) {
        viewModelScope.launch {
            runCatching { LocalStore.deleteJobType(id) }
                .onFailure { e -> _message.value = e.message ?: "Couldn't delete the job type" }
        }
    }

    /** [onResult] gets an error text, or null on success. */
    fun saveInspectionForm(
        id: String?, name: String, targetType: String, fields: List<InspectionFieldDto>,
        onResult: (String?) -> Unit,
    ) {
        viewModelScope.launch {
            val err = runCatching { LocalStore.saveInspectionForm(id, name, targetType, fields) }
                .exceptionOrNull()?.let { it.message ?: "Couldn't save the form" }
            onResult(err)
        }
    }

    fun copyInspectionForm(id: String) {
        viewModelScope.launch {
            runCatching { LocalStore.copyInspectionForm(id) }
                .onFailure { e -> _message.value = e.message ?: "Couldn't copy the form" }
        }
    }

    fun deleteInspectionForm(id: String) {
        viewModelScope.launch {
            runCatching { LocalStore.deleteInspectionForm(id) }
                .onFailure { e -> _message.value = e.message ?: "Couldn't delete the form" }
        }
    }

    fun clearMessage() { _message.value = null }
}

fun humanBytes(b: Long): String {
    if (b < 1024) return "$b B"
    val kb = b / 1024.0
    if (kb < 1024) return "%.0f KB".format(kb)
    val mb = kb / 1024.0
    if (mb < 1024) return "%.1f MB".format(mb)
    return "%.2f GB".format(mb / 1024.0)
}
