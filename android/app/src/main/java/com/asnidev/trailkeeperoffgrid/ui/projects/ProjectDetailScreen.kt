package com.asnidev.trailkeeperoffgrid.ui.projects

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.filled.Close
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import java.io.File
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Photo
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.asnidev.trailkeeperoffgrid.model.StructurePatchRequest
import com.asnidev.trailkeeperoffgrid.ui.common.PointPickerScreen
import com.asnidev.trailkeeperoffgrid.ui.map.MapFocus
import com.asnidev.trailkeeperoffgrid.ui.map.MapGeo
import com.asnidev.trailkeeperoffgrid.ui.structures.ColorPicker
import com.asnidev.trailkeeperoffgrid.ui.map.ProjectMap
import com.asnidev.trailkeeperoffgrid.ui.segments.SegmentWorkTab
import com.asnidev.trailkeeperoffgrid.ui.segments.SegmentWorkViewModel
import com.asnidev.trailkeeperoffgrid.ui.record.RouteTab
import com.asnidev.trailkeeperoffgrid.ui.structures.StructuresTab
import com.asnidev.trailkeeperoffgrid.ui.structures.StructuresViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.asnidev.trailkeeperoffgrid.data.Backup
import com.asnidev.trailkeeperoffgrid.data.Gpx
import com.asnidev.trailkeeperoffgrid.data.LocalStore
import com.asnidev.trailkeeperoffgrid.data.ShareBundle
import com.asnidev.trailkeeperoffgrid.data.local.StructureEntity
import com.asnidev.trailkeeperoffgrid.data.local.TaskEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrackEntity
import com.asnidev.trailkeeperoffgrid.location.freshLocation
import com.asnidev.trailkeeperoffgrid.ui.share.launchShare
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import com.asnidev.trailkeeperoffgrid.data.SortList
import com.asnidev.trailkeeperoffgrid.ui.common.OfflineMapBanner
import com.asnidev.trailkeeperoffgrid.ui.common.ScrollToSaved
import com.asnidev.trailkeeperoffgrid.ui.common.SortMenuButton
import com.asnidev.trailkeeperoffgrid.ui.common.rememberListSort
import com.asnidev.trailkeeperoffgrid.ui.common.sortedBy
import kotlinx.coroutines.flow.Flow
import com.google.gson.JsonParser
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.asnidev.trailkeeperoffgrid.ui.common.ScrollToTopOnSortChange
import androidx.activity.compose.BackHandler

private val PRIORITIES = listOf("low", "medium", "high", "urgent")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectDetailScreen(
    projectId: String,
    projectName: String,
    onBack: () -> Unit,
    onOpenOfflineMaps: () -> Unit,
) {
    val vm: ProjectDetailViewModel =
        viewModel(
            key = "project-$projectId",
            factory = viewModelFactory { initializer { ProjectDetailViewModel(projectId) } },
        )
    val workVm: SegmentWorkViewModel =
        viewModel(
            key = "segwork-$projectId",
            factory = viewModelFactory { initializer { SegmentWorkViewModel(projectId) } },
        )
    val structuresVm: StructuresViewModel =
        viewModel(
            key = "structures-$projectId",
            factory = viewModelFactory { initializer { StructuresViewModel(projectId) } },
        )
    val s by vm.state.collectAsStateWithLifecycle()
    val structures by structuresVm.structures.collectAsStateWithLifecycle()
    val tracks by
        remember(projectId) {
            com.asnidev.trailkeeperoffgrid.data.local.TrailkeeperDb.db
                .trackDao()
                .observeForProject(projectId)
        }
            .collectAsStateWithLifecycle(initialValue = emptyList())
    val reports by
        remember {
            com.asnidev.trailkeeperoffgrid.data.local.TrailkeeperDb.db
                .trailReportDao()
                .observeForOrg(com.asnidev.trailkeeperoffgrid.data.Identity.ORG_ID)
        }
            .collectAsStateWithLifecycle(initialValue = emptyList())
    val commentCounts by vm.taskCommentCounts.collectAsStateWithLifecycle()
    val unreadCommentTasks by vm.unreadCommentTasks.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showAdd by rememberSaveable { mutableStateOf(false) }
    // Hoisted: the tabs are a `when` block that drops composable state, and
    // the scroll to a saved item must survive a tab change.
    val taskListState = rememberLazyListState()
    val trailListState = rememberLazyListState()
    var showAllAssets by rememberSaveable { mutableStateOf(false) }

    // Trails/structures are org-wide; this frames the map to the project's
    // working area and dims assets outside it (unless "All assets" is on).
    val scopeRadiusM by
        com.asnidev.trailkeeperoffgrid.data.MapScopePrefs.radiusMFlow()
            .collectAsStateWithLifecycle(initialValue = com.asnidev.trailkeeperoffgrid.data.MapScopePrefs.radiusM())
    val mapScope =
        remember(s.trails, s.tasks, structures, tracks, scopeRadiusM) {
            MapGeo.projectScope(projectId, s.trails, s.tasks, structures, tracks, scopeRadiusM)
        }

    // Selected entity for the detail bottom-sheet: Pair(kind, id).
    var selected by remember { mutableStateOf<Pair<String, String>?>(null) }
    var mapFocus by remember { mutableStateOf<MapFocus?>(null) }
    var editingTask by remember { mutableStateOf<TaskEntity?>(null) }
    var movingTask by remember { mutableStateOf<TaskEntity?>(null) }
    var movingStructure by remember { mutableStateOf<StructureEntity?>(null) }
    var notingTask by remember { mutableStateOf<TaskEntity?>(null) }

    // Points, and lines (trails, recorded routes): before, only points worked.
    fun geomLatLon(json: String?): Pair<Double, Double>? =
        com.asnidev.trailkeeperoffgrid.ui.map.geometryFocusPoint(json)

    fun focusOnMap(json: String?) {
        geomLatLon(json)?.let { (lat, lon) ->
            mapFocus = MapFocus(lat, lon, System.currentTimeMillis())
            tab = 1 // Map
        }
    }

    val context = LocalContext.current

    // The "Show on map" buttons: tell the user when the item has no valid
    // location (no geometry, or a bad lat/lon from an old import).
    fun showOnMap(json: String?) {
        if (geomLatLon(json) == null) {
            Toast.makeText(context, "This item has no valid location on the map.", Toast.LENGTH_LONG).show()
        } else {
            focusOnMap(json)
        }
    }
    val scope = rememberCoroutineScope()
    var hasLocation by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val requestLocation =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
            hasLocation = it
        }
    val requestNotifications =
        rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    // Tab order: 0 Tasks · 1 Map · 2 Route · 3 Trails · 4 Work · 5 Structures
    LaunchedEffect(tab) {
        if (tab in intArrayOf(1, 2, 3, 4, 5) && !hasLocation) {
            requestLocation.launch(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if ((tab == 2 || tab == 3) && android.os.Build.VERSION.SDK_INT >= 33) {
            requestNotifications.launch("android.permission.POST_NOTIFICATIONS")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(projectName, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { scope.launchShare(context) { ShareBundle.exportProject(context, projectId) } }) {
                        Icon(Icons.Default.Share, contentDescription = "Share project")
                    }
                },
            )
        },
        floatingActionButton = {
            if (tab == 0) {
                FloatingActionButton(onClick = { showAdd = true }) {
                    Icon(Icons.Default.Add, contentDescription = "New task")
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OfflineMapBanner(onDownload = onOpenOfflineMaps)
            if (s.syncing) LinearProgressIndicator(Modifier.fillMaxWidth())
            s.error?.let {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        it,
                        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                }
            }

            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Tasks") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Map") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Route") })
                Tab(selected = tab == 3, onClick = { tab = 3 }, text = { Text("Trails") })
                Tab(selected = tab == 4, onClick = { tab = 4 }, text = { Text("Work") })
                Tab(selected = tab == 5, onClick = { tab = 5 }, text = { Text("Structures") })
            }

            Box(Modifier.fillMaxSize()) {
                val moveTask = movingTask
                val moveStructure = movingStructure
                val noteTask = notingTask
                when {
                    !s.loaded -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    noteTask != null -> {
                        val rows by
                            remember(noteTask.id) { vm.taskThread(noteTask.id) }
                                .collectAsStateWithLifecycle(initialValue = emptyList())
                        BackHandler { notingTask = null }
                        TaskNotesScreen(
                            taskTitle = noteTask.title,
                            notes = rows,
                            onSend = { vm.postMessage(it, taskId = noteTask.id) },
                            onDelete = vm::deleteMessage,
                            onBack = { notingTask = null },
                        )
                    }
                    moveTask != null ->
                        PointPickerScreen(
                            title = "Move \"${moveTask.title}\"",
                            hasLocation = hasLocation,
                            initial = geomLatLon(moveTask.geometryJson),
                            trails = s.trails,
                            tracks = tracks,
                            onDone = { lat, lon ->
                                vm.moveTask(moveTask.id, lat, lon)
                                movingTask = null
                            },
                            onCancel = { movingTask = null },
                        )
                    moveStructure != null ->
                        PointPickerScreen(
                            title = "Move \"${moveStructure.name}\"",
                            hasLocation = hasLocation,
                            initial = geomLatLon(moveStructure.geometryJson),
                            trails = s.trails,
                            tracks = tracks,
                            onDone = { lat, lon ->
                                structuresVm.moveStructure(moveStructure.id, lat, lon)
                                movingStructure = null
                            },
                            onCancel = { movingStructure = null },
                        )
                    tab == 0 ->
                        TaskList(
                            s.tasks,
                            listState = taskListState,
                            savedTaskIds = vm.savedTaskId,
                            commentCounts = commentCounts,
                            unreadTasks = unreadCommentTasks,
                            onSetStatus = vm::setStatus,
                            onOpen = { t -> selected = "task" to t.id; focusOnMap(t.geometryJson) },
                        )
                    tab == 1 -> {
                        val showAll = showAllAssets || mapScope.bounds == null
                        Box(Modifier.fillMaxSize()) {
                            ProjectMap(
                                trails = s.trails,
                                tasks = s.tasks,
                                structures = structures,
                                tracks = tracks,
                                reports = reports,
                                hasLocationPermission = hasLocation,
                                modifier = Modifier.fillMaxSize(),
                                focus = mapFocus,
                                projectTrailIds = mapScope.trailIds,
                                projectStructureIds = mapScope.structureIds,
                                projectBounds = mapScope.bounds,
                                showAllAssets = showAll,
                                onFeatureTap = { kind, id -> selected = kind to id },
                            )
                            if (mapScope.bounds != null) {
                                AssetScopeToggle(
                                    showAll = showAllAssets,
                                    onChange = { showAllAssets = it },
                                    modifier =
                                        Modifier.align(Alignment.TopCenter).padding(top = 8.dp),
                                )
                            }
                        }
                    }
                    tab == 2 ->
                        RouteTab(
                            projectId = projectId,
                            activity = s.project?.activity ?: "mtb",
                            hasLocation = hasLocation,
                        )
                    tab == 3 ->
                        TrailList(
                            s.trails,
                            listState = trailListState,
                            savedTrailIds = vm.savedTrailId,
                            projectId = projectId,
                            hasLocation = hasLocation,
                            onSaveWalkedTrail = { name -> vm.saveWalkedTrail(name, s.project?.activity ?: "mtb") },
                            onOpen = { tr -> selected = "trail" to tr.id; focusOnMap(tr.geometryJson) },
                            onDelete = { tr -> vm.deleteTrail(tr.id) },
                        )
                    tab == 4 -> SegmentWorkTab(workVm, s.trails, hasLocation)
                    else -> StructuresTab(structuresVm, hasLocation, trails = s.trails, tracks = tracks)
                }
            }
        }
    }

    if (showAdd) {
        AddTaskDialog(
            onDismiss = { showAdd = false },
            onCreate = { title, priority, files ->
                showAdd = false
                scope.launch {
                    val loc = if (hasLocation) freshLocation(context) else null
                    vm.addTask(title, priority, loc?.latitude, loc?.longitude, files)
                }
            },
        )
    }

    val sel = selected
    if (sel != null) {
        val (kind, id) = sel
        val task = if (kind == "task") s.tasks.firstOrNull { it.id == id } else null
        val trail = if (kind == "trail") s.trails.firstOrNull { it.id == id } else null
        val structure = if (kind == "structure") structures.firstOrNull { it.id == id } else null
        val track = if (kind == "track") tracks.firstOrNull { it.id == id } else null
        val report = if (kind == "report") reports.firstOrNull { it.id == id } else null
        if (task == null && trail == null && structure == null && track == null && report == null) {
            selected = null
        } else {
            ModalBottomSheet(
                onDismissRequest = { selected = null },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(top = 4.dp, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    when {
                        task != null ->
                            TaskDetailBody(
                                task = task,
                                onShowOnMap = { showOnMap(task.geometryJson); selected = null },
                                onEdit = { editingTask = task; selected = null },
                                onToggleDone = {
                                    vm.setStatus(task.id, if (task.status == "done") "open" else "done")
                                },
                                onMove = { movingTask = task; selected = null },
                                onOpenNotes = {
                                    vm.markTaskCommentsRead(task.id)
                                    notingTask = task
                                    selected = null
                                },
                                onUploadPhoto = { file -> vm.uploadTaskPhoto(task.id, file) },
                                onDeletePhoto = { photoId -> vm.deleteTaskPhoto(task.id, photoId) },
                            )
                        structure != null ->
                            StructureDetailBody(
                                structure = structure,
                                inThisProject = structure.projectId == projectId,
                                onShowOnMap = { showOnMap(structure.geometryJson); selected = null },
                                onPatch = { structuresVm.patchStructure(structure.id, it) },
                                onMove = { movingStructure = structure; selected = null },
                                onToggleProject = {
                                    structuresVm.setStructureProject(
                                        structure.id,
                                        structure.projectId != projectId,
                                    )
                                },
                                onDelete = { structuresVm.deleteStructure(structure.id); selected = null },
                            )
                        trail != null -> {
                            val inThisProject = trail.projectId == projectId
                            Text(trail.name, style = MaterialTheme.typography.titleLarge)
                            Text(
                                "${trail.activity} · ${trail.status.replace('_', ' ')} · ${km(trail.lengthM)}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { showOnMap(trail.geometryJson); selected = null }) {
                                    Text("Show on map")
                                }
                                OutlinedButton(onClick = { vm.setTrailProject(trail.id, !inThisProject) }) {
                                    Text(if (inThisProject) "Remove from this project" else "Add to this project")
                                }
                            }
                        }
                        track != null -> {
                            Text(track.name, style = MaterialTheme.typography.titleLarge)
                            Text(
                                "${km(track.lengthM)} · ${track.pointCount} points · ${track.source}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            OutlinedButton(onClick = { showOnMap(track.geometryJson); selected = null }) {
                                Text("Show on map")
                            }
                        }
                        report != null ->
                            ReportDetailBody(
                                report = report,
                                onShowOnMap = { showOnMap(report.geometryJson); selected = null },
                                onToggleResolved = { vm.setReportResolved(report.id, report.resolvedAt == null) },
                                onDelete = { vm.deleteTrailReport(report.id); selected = null },
                                onUploadPhoto = { file -> vm.uploadReportPhoto(report.id, file) },
                                onDeletePhoto = { photoId -> vm.deleteReportPhoto(report.id, photoId) },
                            )
                    }
                }
            }
        }
    }

    editingTask?.let { t ->
        EditTaskDialog(
            task = t,
            onDismiss = { editingTask = null },
            onSave = { title, desc, priority ->
                vm.editTask(t.id, title, desc, priority)
                editingTask = null
            },
            onDelete = {
                vm.deleteTask(t.id) {
                    editingTask = null
                    selected = null
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TaskDetailBody(
    task: TaskEntity,
    onShowOnMap: () -> Unit,
    onEdit: () -> Unit,
    onToggleDone: () -> Unit,
    onMove: () -> Unit,
    onOpenNotes: () -> Unit,
    onUploadPhoto: (java.io.File) -> Unit,
    onDeletePhoto: (String) -> Unit,
) {
    var viewingPhoto by remember { mutableStateOf<String?>(null) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PriorityTag(task.priority)
        Text(task.title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(start = 8.dp))
    }
    Text(
        task.status.replace('_', ' ') + if (task.geometryJson == null) " · no location" else "",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    com.asnidev.trailkeeperoffgrid.data.Coordinates.pointFromGeoJson(task.geometryJson)?.let { (lat, lon) ->
        com.asnidev.trailkeeperoffgrid.ui.common.CoordinatesRow(lat, lon)
    }
    if (task.description.isNotBlank()) Text(task.description, style = MaterialTheme.typography.bodyMedium)
    TaskPhotoStrip(
        photosJson = task.photosJson,
        photoDir = remember(task.id) { LocalStore.taskPhotoFolder(task.id) },
        onUpload = onUploadPhoto,
        onDelete = onDeletePhoto,
        onOpen = { viewingPhoto = it },
    )
    viewingPhoto?.let { url -> PhotoViewerDialog(url = url, onClose = { viewingPhoto = null }) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onEdit) { Text("Edit") }
        OutlinedButton(onClick = onOpenNotes) { Text("Notes") }
        OutlinedButton(onClick = onToggleDone) {
            Text(if (task.status == "done") "Reopen" else "Mark done")
        }
        OutlinedButton(onClick = onMove) { Text(if (task.geometryJson == null) "Set location" else "Move") }
        if (task.geometryJson != null) OutlinedButton(onClick = onShowOnMap) { Text("Show on map") }
    }
}

@Composable
private fun TaskNotesScreen(
    taskTitle: String,
    notes: List<MessageRow>,
    onSend: (String) -> Unit,
    onDelete: (String) -> Unit,
    onBack: () -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Surface(tonalElevation = 2.dp) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(
                    taskTitle,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        NotesTab(notes = notes, onSend = onSend, onDelete = onDelete)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StructureDetailBody(
    structure: StructureEntity,
    inThisProject: Boolean,
    onShowOnMap: () -> Unit,
    onPatch: (StructurePatchRequest) -> Unit,
    onMove: () -> Unit,
    onToggleProject: () -> Unit,
    onDelete: () -> Unit,
) {
    val statuses = listOf("good", "monitor", "needs_repair", "failed", "decommissioned")
    var confirmDelete by remember { mutableStateOf(false) }
    var name by remember(structure.id) { mutableStateOf(structure.name) }

    OutlinedTextField(
        value = name,
        onValueChange = { name = it },
        label = { Text("Name") },
        singleLine = true,
        trailingIcon = {
            if (name.isNotBlank() && name != structure.name) {
                TextButton(onClick = { onPatch(StructurePatchRequest(name = name.trim())) }) {
                    Text("Rename")
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
    )
    Text(
        structure.structureType.replace('_', ' ') +
            (if (structure.material.isNotBlank()) " · ${structure.material}" else ""),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (structure.notes.isNotBlank()) Text(structure.notes, style = MaterialTheme.typography.bodyMedium)
    com.asnidev.trailkeeperoffgrid.data.Coordinates.pointFromGeoJson(structure.geometryJson)?.let { (lat, lon) ->
        com.asnidev.trailkeeperoffgrid.ui.common.CoordinatesRow(lat, lon)
    }
    Text("Status", style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        statuses.forEach { st ->
            FilterChip(
                selected = structure.status == st,
                onClick = { onPatch(StructurePatchRequest(status = st)) },
                label = { Text(st.replace('_', ' ')) },
            )
        }
    }
    Text("Marker colour", style = MaterialTheme.typography.labelLarge)
    ColorPicker(selected = structure.color, onSelect = { onPatch(StructurePatchRequest(color = it)) })
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onMove) {
            Text(if (structure.geometryJson == null) "Set location" else "Move")
        }
        if (structure.geometryJson != null) OutlinedButton(onClick = onShowOnMap) { Text("Show on map") }
        OutlinedButton(onClick = onToggleProject) {
            Text(if (inThisProject) "Remove from this project" else "Add to this project")
        }
        Button(
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error
            ),
            onClick = { confirmDelete = true },
        ) { Text("Delete") }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete structure?") },
            text = { Text("\"${structure.name}\" and its inspections will be removed.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportDetailBody(
    report: com.asnidev.trailkeeperoffgrid.data.local.TrailReportEntity,
    onShowOnMap: () -> Unit,
    onToggleResolved: () -> Unit,
    onDelete: () -> Unit,
    onUploadPhoto: (java.io.File) -> Unit,
    onDeletePhoto: (String) -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    var viewingPhoto by remember { mutableStateOf<String?>(null) }
    val resolved = report.resolvedAt != null
    val accent = when (report.status) {
        "passable" -> Color(0xFF4C6B3C)
        "caution" -> Color(0xFFD6A64B)
        else -> Color(0xFFB23B3B)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Surface(color = accent, shape = androidx.compose.foundation.shape.RoundedCornerShape(4.dp)) {
            Text(
                report.status.uppercase(),
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Text(
            "${com.asnidev.trailkeeperoffgrid.data.TrailReports.label(report.kind)} · ${report.severity}",
            style = MaterialTheme.typography.titleLarge,
        )
    }
    Text(
        report.createdAt.take(10) + if (resolved) " · resolved" else "",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (report.note.isNotBlank()) Text(report.note, style = MaterialTheme.typography.bodyMedium)
    com.asnidev.trailkeeperoffgrid.data.Coordinates.pointFromGeoJson(report.geometryJson)?.let { (lat, lon) ->
        com.asnidev.trailkeeperoffgrid.ui.common.CoordinatesRow(lat, lon)
    }
    TaskPhotoStrip(
        photosJson = report.photosJson,
        photoDir = remember(report.id) { LocalStore.reportPhotoFolder(report.id) },
        onUpload = onUploadPhoto,
        onDelete = onDeletePhoto,
        onOpen = { viewingPhoto = it },
    )
    viewingPhoto?.let { url -> PhotoViewerDialog(url = url, onClose = { viewingPhoto = null }) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onToggleResolved) { Text(if (resolved) "Reopen" else "Mark resolved") }
        if (report.geometryJson != null) OutlinedButton(onClick = onShowOnMap) { Text("Show on map") }
        Button(
            colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.error
            ),
            onClick = { confirmDelete = true },
        ) { Text("Delete") }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this report?") },
            text = { Text("${com.asnidev.trailkeeperoffgrid.data.TrailReports.label(report.kind)} · ${report.status}") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditTaskDialog(
    task: TaskEntity,
    onDismiss: () -> Unit,
    onSave: (String, String, String) -> Unit,
    onDelete: () -> Unit,
) {
    var title by remember { mutableStateOf(task.title) }
    var desc by remember { mutableStateOf(task.description) }
    var priority by remember { mutableStateOf(task.priority) }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit task") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = desc,
                    onValueChange = { desc = it },
                    label = { Text("Description") },
                    maxLines = 4,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRIORITIES.forEach { p ->
                        FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(p) })
                    }
                }
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = { confirmDelete = true },
                ) { Text("Delete task") }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = { onSave(title, desc, priority) }) {
                Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete \"${task.title}\"?") },
            text = { Text("Its photos and notes are deleted too. You cannot undo this.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TaskList(
    tasks: List<TaskEntity>,
    commentCounts: Map<String, Int>,
    unreadTasks: Set<String>,
    onSetStatus: (String, String) -> Unit,
    onOpen: (TaskEntity) -> Unit,
    listState: LazyListState,
    savedTaskIds: Flow<String>,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (sort, setSort) = rememberListSort(SortList.TASKS)
    val sortedTasks =
        remember(tasks, sort) {
            tasks.sortedBy(sort, { it.id }, { it.title }, { it.createdAt }, { it.updatedAt })
        }
    ScrollToSaved(listState, sortedTasks, { it.id }, savedTaskIds)
    ScrollToTopOnSortChange(listState, sort)
    if (tasks.isEmpty()) {
        EmptyHint("No tasks in this project yet. Tap + to add one.")
        return
    }
    Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            "Tasks (${tasks.size})",
            style = MaterialTheme.typography.titleSmall,
            modifier = Modifier.weight(1f),
        )
        SortMenuButton(sort, setSort)
    }
    LazyColumn(
        Modifier.fillMaxWidth().weight(1f),
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(sortedTasks, key = { it.id }) { t ->
            val photos = jsonArraySize(t.photosJson)
            val comments = commentCounts[t.id] ?: 0
            val unread = t.id in unreadTasks
            val commentTint =
                if (unread) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            val done = t.status == "done"
            val statusColor =
                if (done) MaterialTheme.colorScheme.onSurfaceVariant else priorityColor(t.priority)
            Card(onClick = { onOpen(t) }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Row 1: urgency
                    PriorityTag(t.priority)
                    // Row 2: title
                    Text(
                        t.title,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // Row 3: status/photo/comment (left) · mark done (right)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Row(
                            Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                buildString {
                                    append(t.status.replace('_', ' '))
                                    if (t.taskType.isNotBlank()) append(" · ${t.taskType}")
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (done) null else FontWeight.Bold,
                                color = statusColor,
                            )
                            if (photos > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Photo,
                                        contentDescription = "Photos",
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        " $photos",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (comments > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Comment,
                                        contentDescription = if (unread) "Unread comments" else "Comments",
                                        modifier = Modifier.size(16.dp),
                                        tint = commentTint,
                                    )
                                    Text(
                                        " $comments",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = if (unread) FontWeight.Bold else null,
                                        color = commentTint,
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { scope.launchShare(context) { ShareBundle.exportTask(context, t.id) } }) {
                            Icon(Icons.Default.Share, contentDescription = "Share task", modifier = Modifier.size(18.dp))
                        }
                        if (done) {
                            TextButton(onClick = { onSetStatus(t.id, "open") }) { Text("Reopen") }
                        } else {
                            TextButton(onClick = { onSetStatus(t.id, "done") }) { Text("Mark done") }
                        }
                    }
                    if (t.description.isNotBlank()) {
                        Text(
                            t.description,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TrailList(
    trails: List<TrailEntity>,
    projectId: String,
    hasLocation: Boolean,
    onSaveWalkedTrail: (String) -> Unit,
    onOpen: (TrailEntity) -> Unit,
    onDelete: (TrailEntity) -> Unit,
    listState: LazyListState,
    savedTrailIds: Flow<String>,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (sort, setSort) = rememberListSort(SortList.TRAILS)
    val sortedTrails =
        remember(trails, sort) {
            trails.sortedBy(sort, { it.id }, { it.name }, { it.createdAt }, { it.updatedAt })
        }
    // 3 fixed items come first: the walk card, the GPX button, the sort row.
    ScrollToSaved(listState, sortedTrails, { it.id }, savedTrailIds, headerCount = 3)
    // The sort row is item 2.
    ScrollToTopOnSortChange(listState, sort, index = 2)
    var pendingDelete by remember { mutableStateOf<TrailEntity?>(null) }
    val gpxImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val r = Backup.importGpx(context, uri, projectId, forceKind = Gpx.Kind.ROUTE)
                Toast.makeText(context, r.detail, Toast.LENGTH_LONG).show()
            }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        state = listState,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item { WalkTrailCard(projectId, hasLocation, onSaveWalkedTrail) }
        item {
            OutlinedButton(
                onClick = {
                    gpxImportLauncher.launch(
                        arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*")
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Import GPX (trails only)") }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Trails (${trails.size})",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                )
                SortMenuButton(sort, setSort)
            }
        }
        if (trails.isEmpty()) {
            item {
                Text(
                    "No trails yet. Record one by walking it, or import a GPX file.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(sortedTrails, key = { it.id }) { tr ->
            // Hold for 1s -> delete confirm; a short tap opens it. Same shape
            // as the project-card gesture in ProjectListScreen.
            Card(
                modifier = Modifier.fillMaxWidth().pointerInput(tr.id) {
                    awaitEachGesture {
                        awaitFirstDown()
                        var released = false
                        val heldFull =
                            withTimeoutOrNull(1_000L) {
                                released = waitForUpOrCancellation() != null
                                true
                            } == null
                        when {
                            heldFull -> {
                                pendingDelete = tr
                                waitForUpOrCancellation()
                            }
                            released -> onOpen(tr)
                        }
                    }
                },
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(tr.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        IconButton(onClick = { scope.launchShare(context) { ShareBundle.exportTrail(context, tr.id) } }) {
                            Icon(Icons.Default.Share, contentDescription = "Share trail", modifier = Modifier.size(18.dp))
                        }
                    }
                    Text(
                        "${tr.activity} · ${tr.status.replace('_', ' ')} · ${km(tr.lengthM)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }

    pendingDelete?.let { tr ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete this trail?") },
            text = { Text("${tr.name} — this can't be undone.") },
            confirmButton = {
                TextButton(onClick = { onDelete(tr); pendingDelete = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WalkTrailCard(projectId: String, hasLocation: Boolean, onSave: (String) -> Unit) {
    val context = LocalContext.current
    val rec by com.asnidev.trailkeeperoffgrid.record.TrackRecorder.state.collectAsStateWithLifecycle()
    var name by remember { mutableStateOf("") }
    val phase = rec.phase

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Record a trail by walking it", style = MaterialTheme.typography.titleSmall)
            when (phase) {
                com.asnidev.trailkeeperoffgrid.record.RecPhase.IDLE ->
                    Button(
                        enabled = hasLocation,
                        onClick = {
                            com.asnidev.trailkeeperoffgrid.record.TrackRecordingService.start(context, projectId)
                        },
                    ) { Text(if (hasLocation) "＋ Start recording" else "Location permission needed") }

                com.asnidev.trailkeeperoffgrid.record.RecPhase.RECORDING,
                com.asnidev.trailkeeperoffgrid.record.RecPhase.PAUSED -> {
                    Text(
                        "%.2f km · %d points%s".format(
                            rec.distanceM / 1000.0,
                            rec.points.size,
                            if (phase == com.asnidev.trailkeeperoffgrid.record.RecPhase.PAUSED) " · paused" else "",
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (phase == com.asnidev.trailkeeperoffgrid.record.RecPhase.RECORDING) {
                            OutlinedButton(onClick = {
                                com.asnidev.trailkeeperoffgrid.record.TrackRecordingService.pause(context)
                            }) { Text("Pause") }
                        } else {
                            Button(onClick = {
                                com.asnidev.trailkeeperoffgrid.record.TrackRecordingService.resume(context)
                            }) { Text("Resume") }
                        }
                        OutlinedButton(onClick = {
                            com.asnidev.trailkeeperoffgrid.record.TrackRecordingService.stop(context)
                        }) { Text("Stop") }
                    }
                }

                com.asnidev.trailkeeperoffgrid.record.RecPhase.STOPPED -> {
                    Text(
                        "%.2f km · %d points".format(rec.distanceM / 1000.0, rec.points.size),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Trail name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = name.isNotBlank() && rec.points.size >= 2,
                            onClick = { onSave(name); name = "" },
                        ) { Text("Save as trail") }
                        OutlinedButton(onClick = {
                            com.asnidev.trailkeeperoffgrid.record.TrackRecorder.reset(); name = ""
                        }) { Text("Discard") }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddTaskDialog(onDismiss: () -> Unit, onCreate: (String, String, List<File>) -> Unit) {
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var priority by rememberSaveable { mutableStateOf("medium") }
    var photoPaths by rememberSaveable { mutableStateOf<List<String>>(emptyList()) }
    val capture = rememberPhotoCapture(onFile = { photoPaths = photoPaths + it.absolutePath })

    fun discardAll() {
        photoPaths.forEach { deleteCacheFile(context, File(it)) }
        photoPaths = emptyList()
    }

    AlertDialog(
        onDismissRequest = {
            discardAll()
            onDismiss()
        },
        properties = DialogProperties(dismissOnClickOutside = photoPaths.isEmpty()),
        title = { Text("New task") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Title") },
                    singleLine = true,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRIORITIES.forEach { p ->
                        FilterChip(
                            selected = priority == p,
                            onClick = { priority = p },
                            label = { Text(p) },
                        )
                    }
                }
                Text("Photos (${photoPaths.size})", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    OutlinedButton(onClick = capture.takePhoto, enabled = !capture.working) {
                        Text("Take photo")
                    }
                    OutlinedButton(onClick = capture.pickPhoto, enabled = !capture.working) {
                        Text("Gallery")
                    }
                }
                if (capture.working) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Preparing photo...", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (photoPaths.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(photoPaths, key = { it }) { path ->
                            Box(Modifier.size(64.dp)) {
                                AsyncImage(
                                    model = File(path),
                                    contentDescription = "Photo for the new task",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)),
                                )
                                // 40 dp touch area in the top-right corner, icon in the corner.
                                Box(
                                    modifier = Modifier.align(Alignment.TopEnd).size(40.dp)
                                        .clickable(onClickLabel = "Remove photo") {
                                            deleteCacheFile(context, File(path))
                                            photoPaths = photoPaths - path
                                        },
                                    contentAlignment = Alignment.TopEnd,
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Remove photo",
                                        modifier =
                                            Modifier.padding(4.dp).size(22.dp)
                                                .background(
                                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
                                                    CircleShape,
                                                )
                                                .padding(3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onCreate(title, priority, photoPaths.map { File(it) }) },
                enabled = title.isNotBlank() && !capture.working,
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(
                onClick = {
                    discardAll()
                    onDismiss()
                }
            ) {
                Text("Cancel")
            }
        },
    )
}

@Composable
private fun AssetScopeToggle(
    showAll: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
        shadowElevation = 2.dp,
    ) {
        Row(Modifier.padding(3.dp)) {
            ScopeSegment("This project", selected = !showAll) { onChange(false) }
            ScopeSegment("All assets", selected = showAll) { onChange(true) }
        }
    }
}

@Composable
private fun ScopeSegment(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color =
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surface,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color =
                if (selected) MaterialTheme.colorScheme.onPrimary
                else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun priorityColor(priority: String): Color =
    when (priority) {
        "urgent" -> MaterialTheme.colorScheme.error
        "high" -> Color(0xFFD6A64B)
        "low" -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> MaterialTheme.colorScheme.primary
    }

@Composable
private fun PriorityTag(priority: String) {
    val color = priorityColor(priority)
    Surface(color = color, shape = RoundedCornerShape(4.dp)) {
        Text(
            priority.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun EmptyHint(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun jsonArraySize(json: String): Int =
    runCatching { JsonParser.parseString(json).asJsonArray.size() }.getOrDefault(0)

private fun km(m: Double): String =
    if (m < 950) "${m.roundToInt()} m" else "${(m / 100).roundToInt() / 10.0} km"

@Composable
private fun NotesTab(
    notes: List<MessageRow>,
    onSend: (String) -> Unit,
    onDelete: (String) -> Unit = {},
) {
    var draft by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(notes.size) {
        if (notes.isNotEmpty()) listState.animateScrollToItem(notes.lastIndex)
    }

    Column(Modifier.fillMaxSize().imePadding()) {
        if (notes.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text(
                    "No notes yet.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(notes, key = { it.id }) { m -> MessageBubble(m, onDelete = { onDelete(m.id) }) }
            }
        }

        Surface(tonalElevation = 2.dp) {
            Row(
                Modifier.fillMaxWidth().padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Note") },
                    maxLines = 4,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions =
                        KeyboardActions(
                            onSend = {
                                onSend(draft)
                                draft = ""
                            }
                        ),
                )
                IconButton(
                    onClick = {
                        onSend(draft)
                        draft = ""
                    },
                    enabled = draft.isNotBlank(),
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(m: MessageRow, onDelete: () -> Unit) {
    val bg =
        if (m.mine) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant
    var confirm by remember { mutableStateOf(false) }
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${m.authorName} · ${formatTime(m.createdAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (m.mine) {
                TextButton(onClick = { confirm = true }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                    Text("Delete", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Surface(color = bg, shape = RoundedCornerShape(10.dp)) {
            Text(m.body, Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Delete note?") },
            confirmButton = { TextButton(onClick = { confirm = false; onDelete() }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } },
        )
    }
}

private fun formatTime(iso: String): String =
    runCatching {
            java.time.Instant.parse(iso)
                .atZone(java.time.ZoneId.systemDefault())
                .format(java.time.format.DateTimeFormatter.ofPattern("d MMM HH:mm"))
        }
        .getOrDefault(iso.take(16).replace('T', ' '))
