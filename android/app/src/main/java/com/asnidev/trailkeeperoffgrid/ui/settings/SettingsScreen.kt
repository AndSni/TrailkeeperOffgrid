package com.asnidev.trailkeeperoffgrid.ui.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.asnidev.trailkeeperoffgrid.data.HourValueRules
import com.asnidev.trailkeeperoffgrid.BuildConfig
import com.asnidev.trailkeeperoffgrid.data.OfflineEstimate
import com.asnidev.trailkeeperoffgrid.data.OfflineMaps
import com.asnidev.trailkeeperoffgrid.data.ThemePrefs
import com.asnidev.trailkeeperoffgrid.ui.theme.ACCENT_SWATCHES
import androidx.activity.compose.BackHandler

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    initialOfflineMaps: Boolean = false,
    vm: SettingsViewModel = viewModel(),
) {
    // Remembered before the sub-screen branches, so Back from a sub-screen
    // returns to the same place in the list.
    val listState = rememberLazyListState()
    var browsingCountries by rememberSaveable { mutableStateOf(initialOfflineMaps) }
    if (browsingCountries) {
        BackHandler { browsingCountries = false }
        OfflineMapsScreen(vm = vm, onBack = { browsingCountries = false })
        return
    }
    var editingTypes by rememberSaveable { mutableStateOf(false) }
    if (editingTypes) {
        BackHandler { editingTypes = false }
        StructureTypesScreen(vm = vm, onBack = { editingTypes = false })
        return
    }
    var editingJobTypes by rememberSaveable { mutableStateOf(false) }
    if (editingJobTypes) {
        BackHandler { editingJobTypes = false }
        JobTypesScreen(vm = vm, onBack = { editingJobTypes = false })
        return
    }
    var editingForms by rememberSaveable { mutableStateOf(false) }
    if (editingForms) {
        InspectionFormsScreen(
            vm = vm,
            onBack = { editingForms = false },
        )
        return
    }
    var showingDevOptions by rememberSaveable { mutableStateOf(false) }
    if (showingDevOptions) {
        BackHandler { showingDevOptions = false }
        DeveloperOptionsScreen(onBack = { showingDevOptions = false })
        return
    }

    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsState()

    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            state = listState,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { ProfileCard(vm) }
            item { AppearanceCard(vm) }
            item { OfflineMapsCard(vm, onBrowseAll = { browsingCountries = true }) }
            item { MapScopeCard(vm) }
            item { StructureTypesCard(onManage = { editingTypes = true }) }
            item { JobTypesCard(onManage = { editingJobTypes = true }) }
            item { InspectionFormsCard(onManage = { editingForms = true }) }
            item { VolunteerHoursCard(vm) }
            item { RemindersCard(vm) }
            item { BackupCard(vm) }
            item { StorageCard(vm) }
            item { DeveloperOptionsCard(onOpen = { showingDevOptions = true }) }
            item { AboutCard() }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun ProfileCard(vm: SettingsViewModel) {
    val stored by vm.displayName.collectAsState()
    var name by rememberSaveable(stored) { mutableStateOf(stored) }
    SectionCard("Your name") {
        Text(
            "Optional. Used as the author on exported files (GPX, reports) and " +
                "when you hand data to someone else. Leave blank to be “Me”.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = name,
            onValueChange = { name = it },
            label = { Text("Display name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        val dirty = name.trim() != stored.trim()
        Button(onClick = { vm.saveDisplayName(name) }, enabled = dirty) { Text("Save") }
    }
}

@Composable
private fun AppearanceCard(vm: SettingsViewModel) {
    val mode by vm.themeMode.collectAsState()
    val accent by vm.themeAccent.collectAsState()

    SectionCard("Appearance") {
        Text("Theme", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ThemePrefs.Mode.entries.forEach { m ->
                FilterChip(
                    selected = mode == m,
                    onClick = { vm.setThemeMode(m) },
                    label = { Text(m.name.lowercase().replaceFirstChar { it.uppercase() }) },
                )
            }
        }
        Text("Accent color", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ACCENT_SWATCHES.forEach { a ->
                val selected = a.key == accent
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(a.swatch)
                        .border(
                            width = if (selected) 3.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.outline,
                            shape = CircleShape,
                        )
                        .clickable { vm.setThemeAccent(a.key) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = a.label,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineMapsCard(vm: SettingsViewModel, onBrowseAll: () -> Unit) {
    val downloaded by vm.downloadedRegions.collectAsState()
    val regionsLoaded by vm.regionsLoaded.collectAsState()
    val downloads by vm.downloads.collectAsState()
    val countries by vm.countries.collectAsState()
    var confirmDelete by remember { mutableStateOf<OfflineMaps.DownloadedRegion?>(null) }
    var confirmGroup by remember { mutableStateOf<StoredEntry.Group<OfflineMaps.DownloadedRegion>?>(null) }
    var expandedGroups by rememberSaveable { mutableStateOf(emptySet<String>()) }
    val countryOfLeaf = remember(countries) {
        buildMap {
            for (c in countries) if (c.regions.isNotEmpty()) for (l in c.allLeaves()) put(l.name, c.name)
        }
    }
    val entries = remember(downloaded, countryOfLeaf) { groupStoredByCountry(downloaded, { it.name }, countryOfLeaf) }

    confirmGroup?.let { g ->
        AlertDialog(
            onDismissRequest = { confirmGroup = null },
            title = { Text("Delete all ${g.items.size} maps of ${g.country}?") },
            text = { Text("The maps are removed from this phone. To get them again, you must download them again while you have signal.") },
            confirmButton = {
                TextButton(onClick = { confirmGroup = null; g.items.forEach { vm.deleteRegion(it.id, it.name) } }) { Text("Delete all") }
            },
            dismissButton = { TextButton(onClick = { confirmGroup = null }) { Text("Keep") } },
        )
    }

    confirmDelete?.let { r ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete \"${r.name}\"?") },
            text = { Text("The map is removed from this phone. To get it again, you must download it again while you have signal.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = null; vm.deleteRegion(r.id, r.name) }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Keep") } },
        )
    }

    SectionCard("Offline maps") {
        Text(
            "Download a country, a region of a large country, or an area that " +
                "you choose on the map, while you have signal. Zoom 4–14.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (downloaded.isEmpty()) {
            Text(
                if (regionsLoaded) "No maps downloaded yet." else "Loading saved maps…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Text("Downloaded", style = MaterialTheme.typography.labelLarge)
            entries.forEach { entry ->
                when (entry) {
                    is StoredEntry.Single -> StoredRow(vm, entry.item, entry.item.name, downloads) { confirmDelete = entry.item }
                    is StoredEntry.Group -> StoredGroup(
                        vm = vm,
                        country = entry.country,
                        items = entry.items,
                        downloads = downloads,
                        expanded = entry.country in expandedGroups,
                        onToggle = {
                            expandedGroups = if (entry.country in expandedGroups) expandedGroups - entry.country
                            else expandedGroups + entry.country
                        },
                        onDeleteRegion = { confirmDelete = it },
                        onDeleteAll = { confirmGroup = entry },
                    )
                }
            }
        }

        OutlinedButton(onClick = onBrowseAll, modifier = Modifier.fillMaxWidth()) {
            Text("Browse all countries →")
        }
    }
}

/** One stored region with Resume, Delete or the running download. */
@Composable
private fun StoredRow(
    vm: SettingsViewModel,
    r: OfflineMaps.DownloadedRegion,
    label: String,
    downloads: Map<String, RegionDownloadUi>,
    onDelete: () -> Unit,
) {
    val key = vm.keyFor(r)
    val active = downloads.values.firstOrNull { it.running && it.regionId == r.id }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.bodyMedium)
                if (active == null) {
                    Text(
                        if (r.complete) humanBytes(r.sizeBytes) else pausedText(r),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (active == null) {
                if (!r.complete) TextButton(onClick = { vm.resumeRegion(r) }) { Text("Resume") }
                TextButton(onClick = onDelete) { Text("Delete") }
            }
        }
        if (active != null) {
            ActiveDownload(active, onPause = { vm.pauseDownload(key) }, onCancel = { vm.cancelDownload(key) })
        }
    }
}

/** The stored regions of one country as one row that expands to the region rows. */
@Composable
private fun StoredGroup(
    vm: SettingsViewModel,
    country: String,
    items: List<OfflineMaps.DownloadedRegion>,
    downloads: Map<String, RegionDownloadUi>,
    expanded: Boolean,
    onToggle: () -> Unit,
    onDeleteRegion: (OfflineMaps.DownloadedRegion) -> Unit,
    onDeleteAll: () -> Unit,
) {
    val running = items.any { r -> downloads.values.any { it.running && it.regionId == r.id } }
    val paused = items.count { r -> !r.complete && downloads.values.none { it.running && it.regionId == r.id } }
    val summary = buildString {
        append("${items.size} regions · ${humanBytes(items.sumOf { it.sizeBytes })}")
        if (paused > 0) append(" · $paused paused")
        if (running) append(" · downloading")
    }
    val angle by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(
                    onClickLabel = if (expanded) "Hide regions of $country" else "Show regions of $country",
                    role = Role.Button,
                    onClick = onToggle,
                )
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                Text(country, style = MaterialTheme.typography.bodyMedium)
                Text(
                    summary,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.rotate(angle),
            )
        }
        if (expanded) {
            Column(Modifier.padding(start = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                items.forEach { r ->
                    StoredRow(vm, r, shortRegionName(country, r.name), downloads) { onDeleteRegion(r) }
                }
                // Hidden while a region of this country downloads or its
                // "Download all" queue runs: stop that first.
                val queue by vm.queue.collectAsState()
                if (!running && queue?.countryName != country) {
                    TextButton(
                        onClick = onDeleteAll,
                        modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Delete all maps of $country" },
                    ) { Text("Delete all") }
                }
            }
        }
    }
}

/** One downloadable region — a quick-preset or a country — reused by
 * [OfflineMapsCard] and [OfflineMapsScreen]. [saved] is the complete stored
 * region, [paused] an incomplete one (paused, failed or app restarted). */
@Composable
fun RegionRow(
    preset: OfflineMaps.Preset,
    downloading: RegionDownloadUi?,
    saved: OfflineMaps.DownloadedRegion?,
    paused: OfflineMaps.DownloadedRegion?,
    onDownload: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    title: String = preset.name,
    /** Set for an entry that has regions: the row then opens them. */
    onOpen: (() -> Unit)? = null,
    /** For an entry with regions: how many of its regions are saved. */
    savedCount: Int = 0,
    /** For an entry with regions: text while a "Download all" queue runs for it. */
    queueText: String? = null,
) {
    val running = downloading?.running == true
    val estimate = remember(preset) { preset.estimate }
    val opens = onOpen != null && preset.regions.isNotEmpty()
    Column(
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = if (opens) Modifier.clickable(onClickLabel = "Show regions of ${preset.name}", role = Role.Button, onClick = onOpen!!) else Modifier,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.heightIn(min = 48.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (saved == null && !running && paused == null) {
                    Text(
                        if (preset.regions.isNotEmpty()) {
                            val n = preset.allLeaves().size
                            queueText ?: if (savedCount > 0) "$savedCount of $n regions saved" else "$n regions"
                        } else if (estimate.tooLarge) "Too large for one download"
                        else OfflineEstimate.formatApprox(estimate.bytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            when {
                saved != null -> Text("saved", color = MaterialTheme.colorScheme.primary)
                running -> {}
                paused != null -> {}
                opens -> Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                else -> OutlinedButton(
                    onClick = onDownload,
                    enabled = preset.downloadable,
                    modifier = Modifier.heightIn(min = 48.dp).semantics { contentDescription = "Download $title" },
                ) { Text("Download") }
            }
        }
        if (saved == null && downloading != null && running) {
            ActiveDownload(downloading, onPause = onPause, onCancel = onCancel)
        } else if (saved == null && paused != null) {
            Text(
                pausedText(paused),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row {
                OutlinedButton(onClick = onResume) { Text("Resume") }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = onDelete) { Text("Delete") }
            }
        }
        downloading?.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
        }
    }
}

/** Progress, "77.7 MB of ≈ 1.2 GB · 5 %", and Pause / Cancel (cancel asks first). */
@Composable
fun ActiveDownload(ui: RegionDownloadUi, onPause: () -> Unit, onCancel: () -> Unit) {
    var confirm by rememberSaveable { mutableStateOf(false) }
    val pct = (ui.fraction * 100).toInt()
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LinearProgressIndicator(
            progress = { ui.fraction },
            modifier = Modifier.fillMaxWidth(),
        )
        val total = ui.projectedTotal?.let { " of " + OfflineEstimate.formatApprox(it) } ?: ""
        Text(
            humanBytes(ui.bytes) + total + " · $pct %",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row {
            OutlinedButton(onClick = onPause) { Text("Pause") }
            Spacer(Modifier.width(8.dp))
            TextButton(onClick = { confirm = true }) { Text("Cancel") }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Cancel download?") },
            text = { Text("The download stops and the part already saved is deleted.") },
            confirmButton = {
                TextButton(onClick = { confirm = false; onCancel() }) { Text("Cancel download") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Keep going") } },
        )
    }
}

@Composable
private fun MapScopeCard(vm: SettingsViewModel) {
    val storedRadius by vm.mapScopeRadiusM.collectAsState()
    var radiusText by rememberSaveable(storedRadius) { mutableStateOf(storedRadius.toInt().toString()) }
    val parsedRadius = radiusText.toDoubleOrNull()
    val radiusValid =
        parsedRadius != null && parsedRadius >= com.asnidev.trailkeeperoffgrid.data.MapScopePrefs.MIN_RADIUS_M &&
            parsedRadius <= com.asnidev.trailkeeperoffgrid.data.MapScopePrefs.MAX_RADIUS_M
    val radiusDirty = radiusValid && parsedRadius != storedRadius

    val storedMarker by vm.markerRadiusDp.collectAsState()
    var markerText by rememberSaveable(storedMarker) { mutableStateOf(storedMarker.toInt().toString()) }
    val parsedMarker = markerText.toDoubleOrNull()
    val markerValid =
        parsedMarker != null && parsedMarker >= com.asnidev.trailkeeperoffgrid.data.MapDisplayPrefs.MIN_MARKER_RADIUS_DP &&
            parsedMarker <= com.asnidev.trailkeeperoffgrid.data.MapDisplayPrefs.MAX_MARKER_RADIUS_DP
    val markerDirty = markerValid && parsedMarker != storedMarker

    SectionCard("Map") {
        Text(
            "Marker size — how big task/structure/report dots are on the map. " +
                "Bigger is easier to tap.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = markerText,
            onValueChange = { markerText = it.filter { c -> c.isDigit() } },
            label = { Text("Marker size (dp)") },
            singleLine = true,
            isError = markerText.isNotBlank() && !markerValid,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { parsedMarker?.let(vm::setMarkerRadiusDp) }, enabled = markerDirty) { Text("Save") }

        Text(
            "This-project scope — on a project's map, \"This project\" dims " +
                "trails/structures that weren't created here and aren't within " +
                "this distance of one of this project's own trails or recorded " +
                "routes. Tune it to how dense the trail network is where you work.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = radiusText,
            onValueChange = { radiusText = it.filter { c -> c.isDigit() } },
            label = { Text("Radius (metres)") },
            singleLine = true,
            isError = radiusText.isNotBlank() && !radiusValid,
            modifier = Modifier.fillMaxWidth(),
        )
        Button(onClick = { parsedRadius?.let(vm::setMapScopeRadiusM) }, enabled = radiusDirty) { Text("Save") }
    }
}

@Composable
private fun StorageCard(vm: SettingsViewModel) {
    val s by vm.storage.collectAsState()
    val busy by vm.busy.collectAsState()
    SectionCard("Storage & cleanup") {
        StorageRow("Database", s.dbBytes)
        StorageRow("Task photos", s.photoBytes)
        StorageRow("Recorded tracks", s.trackBytes)
        StorageRow("Offline map tiles", s.tileBytes)
        StorageRow("Total", s.total, bold = true)
        Spacer(Modifier.width(0.dp))
        Text(
            "Clearing photos of completed tasks removes the images only — the " +
                "tasks, notes, work logs and history stay.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = { vm.purgeCompletedTaskPhotos() }, enabled = !busy) {
            if (busy) CircularProgressIndicator(Modifier.width(16.dp))
            else Text("Clear photos of completed tasks")
        }
        OutlinedButton(onClick = { vm.purgeResolvedReportPhotos() }, enabled = !busy) {
            if (busy) CircularProgressIndicator(Modifier.width(16.dp))
            else Text("Clear photos of resolved reports")
        }
    }
}

@Composable
private fun StorageRow(label: String, bytes: Long, bold: Boolean = false) {
    Row(Modifier.fillMaxWidth()) {
        Text(
            label,
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        )
        Text(
            humanBytes(bytes),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun BackupCard(vm: SettingsViewModel) {
    val last by vm.lastBackup.collectAsState()
    val busy by vm.busy.collectAsState()
    var pendingRestore by remember { mutableStateOf<android.net.Uri?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> uri?.let(vm::exportBackup) }

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> pendingRestore = uri }

    val projects by vm.projects.collectAsState()
    var pendingGpx by remember { mutableStateOf<android.net.Uri?>(null) }
    val gpxExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> uri?.let(vm::exportGpx) }
    val gpxImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            if (projects.size == 1) vm.importGpx(uri, projects.first().id)
            else pendingGpx = uri
        }
    }

    SectionCard("Backup & restore") {
        Text(
            "Everything is on this phone only. Export a backup zip regularly " +
                "(data + photos) and keep it somewhere safe — it is also how you " +
                "move to a new phone.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "Last backup: " + (last?.take(10) ?: "never"),
            style = MaterialTheme.typography.labelMedium,
            color = if (last == null) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { exportLauncher.launch("trailkeeper-offgrid-backup.zip") },
                enabled = !busy,
            ) { Text("Export backup") }
            OutlinedButton(
                onClick = { restoreLauncher.launch(arrayOf("application/zip", "*/*")) },
                enabled = !busy,
            ) { Text("Restore") }
        }

        Text(
            "GPX — hand routes and trails to another app or phone. This import " +
                "brings in both routes and trails from the file; to import only " +
                "one kind, use the Import GPX button on that project's Route or " +
                "Trails tab instead.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { gpxExportLauncher.launch("trailkeeper-offgrid-gpx.zip") },
                enabled = !busy,
            ) { Text("Export GPX") }
            OutlinedButton(
                onClick = { gpxImportLauncher.launch(arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*")) },
                enabled = !busy && projects.isNotEmpty(),
            ) { Text("Import GPX (routes & trails)") }
        }
        if (projects.isEmpty()) {
            Text(
                "Create a project first to import GPX into.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    }

    pendingGpx?.let { uri ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingGpx = null },
            title = { Text("Import GPX into which project?") },
            text = {
                Column {
                    projects.forEach { p ->
                        TextButton(onClick = {
                            vm.importGpx(uri, p.id); pendingGpx = null
                        }) { Text(p.name) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { pendingGpx = null }) { Text("Cancel") } },
        )
    }

    pendingRestore?.let { uri ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("Restore backup") },
            text = {
                Text(
                    "“Merge” adds/updates rows from the backup and keeps what you " +
                        "have. “Replace” wipes this app's data first. Photos are " +
                        "restored either way.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    vm.restoreBackup(uri, replace = false); pendingRestore = null
                }) { Text("Merge") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        vm.restoreBackup(uri, replace = true); pendingRestore = null
                    }) { Text("Replace") }
                    TextButton(onClick = { pendingRestore = null }) { Text("Cancel") }
                }
            },
        )
    }
}

@Composable
private fun StructureTypesCard(onManage: () -> Unit) {
    SectionCard("Structure types") {
        Text(
            "Culvert, bridge, boardwalk and the rest of the picklist shown when " +
                "adding or editing a structure. Add, rename or remove types here.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onManage) {
            Text("Manage structure types")
        }
    }
}

@Composable
private fun JobTypesCard(onManage: () -> Unit) {
    SectionCard("Job types") {
        Text(
            "The kinds of work you time on the Work tab. Set the unit, the usual " +
                "crew size and the expected rate for each.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onManage) { Text("Manage job types") }
    }
}

@Composable
private fun InspectionFormsCard(onManage: () -> Unit) {
    SectionCard("Inspection forms") {
        Text(
            "The checklists you fill in when you inspect a structure. Add, " +
                "edit or copy a form.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onManage) { Text("Manage inspection forms") }
    }
}

@Composable
private fun VolunteerHoursCard(vm: SettingsViewModel) {
    val stored by vm.hourValue.collectAsState()
    var amount by rememberSaveable(stored) {
        mutableStateOf(stored?.amount?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: "")
    }
    var currency by rememberSaveable(stored) { mutableStateOf(stored?.currency ?: "") }
    var amountError by rememberSaveable { mutableStateOf<String?>(null) }
    var currencyError by rememberSaveable { mutableStateOf<String?>(null) }
    SectionCard("Volunteer hours") {
        Text(
            "Optional. Used only in the hours CSV.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = amount,
            onValueChange = { v -> amount = v.filter { it.isDigit() || it == '.' || it == ',' }.take(12); amountError = null },
            label = { Text("Value of one volunteer hour") },
            singleLine = true,
            isError = amountError != null,
            supportingText = amountError?.let { e -> { Text(e) } },
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = currency,
            onValueChange = { v -> currency = v.filter { !it.isISOControl() }.take(8); currencyError = null },
            label = { Text("Currency") },
            singleLine = true,
            isError = currencyError != null,
            supportingText = currencyError?.let { e -> { Text(e) } },
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val parsed = amount.trim().replace(',', '.').toDoubleOrNull()
                amountError = if (parsed == null) "Enter the value as a number" else HourValueRules.checkAmount(parsed)
                currencyError = HourValueRules.checkCurrency(currency)
                if (amountError == null && currencyError == null) {
                    vm.saveHourValue(amount, currency) { currencyError = it }
                }
            }) { Text("Save") }
            OutlinedButton(
                enabled = stored != null || amount.isNotEmpty() || currency.isNotEmpty(),
                onClick = {
                    vm.clearHourValue()
                    amount = ""; currency = ""; amountError = null; currencyError = null
                },
            ) { Text("Clear") }
        }
    }
}

@Composable
private fun DeveloperOptionsCard(onOpen: () -> Unit) {
    SectionCard("Developer options") {
        Text(
            "Live GPS position, fix accuracy, and per-satellite signal - for " +
                "debugging poor-connection reports in the field.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = onOpen) {
            Text("Open developer options")
        }
    }
}

@Composable
private fun RemindersCard(vm: SettingsViewModel) {
    val on by vm.remindersEnabled.collectAsState()
    SectionCard("Reminders") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Inspection due & overdue tasks", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "A daily on-device check. Notifies when a structure passes its " +
                        "inspection interval, or a high/urgent task stays open too long.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            androidx.compose.material3.Switch(checked = on, onCheckedChange = { vm.setReminders(it) })
        }
        OutlinedButton(onClick = { vm.checkRemindersNow() }, enabled = on) { Text("Check now") }
    }
}

@Composable
private fun AboutCard() {
    val context = LocalContext.current
    SectionCard("About") {
        Text("Trailkeeper Offgrid ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        Text(
            "Single-user and fully offline. All your data lives on this phone — " +
                "back it up (export) regularly. No account, no server.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            "A note from the developer",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            "Trailkeeper Offgrid exists to help volunteer trail crews, non-profit " +
                "land trusts, and everyone else keeping trails open without a " +
                "budget for expensive software. It's free, it's open source, and " +
                "it always will be — no accounts, no subscriptions, no ads, and " +
                "your data never leaves your phone.\n\n" +
                "It's built and maintained by a single independent developer in " +
                "their spare time, not a company. If it saves you time out on the " +
                "trail and you'd like to help keep it going, a small donation " +
                "goes a long way — but there's never any obligation. Thank you " +
                "for using it, and for the work you do maintaining trails.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedButton(onClick = { openUrl(context, KOFI_URL) }) { Text("Support on Ko-fi") }

        // The "Appropriate Legal Notices" of GPL-3.0 section 0, with the
        // attribution that NOTICE (section 7(b) additional terms) requires
        // every fork to keep.
        Text(
            "License",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            "Copyright © 2026 AndSni. Free software under the GNU GPL version 3 " +
                "only, with additional attribution terms (see NOTICE in the source " +
                "code). There is no warranty.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { openUrl(context, SOURCE_URL) }) { Text("Source code") }
            TextButton(onClick = { openUrl(context, ISSUES_URL) }) { Text("Feedback") }
        }
    }
}

private const val KOFI_URL = "https://ko-fi.com/asnidev"
private const val SOURCE_URL = "https://github.com/AndSni/TrailkeeperOffgrid"
private const val ISSUES_URL = "https://github.com/AndSni/TrailkeeperOffgrid/issues"

/** Opens [url] in a browser. Shows a short message when the phone has no
 * app that can open a link (no crash). */
private fun openUrl(context: android.content.Context, url: String) {
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    } catch (_: android.content.ActivityNotFoundException) {
        android.widget.Toast.makeText(context, url, android.widget.Toast.LENGTH_LONG).show()
    }
}
