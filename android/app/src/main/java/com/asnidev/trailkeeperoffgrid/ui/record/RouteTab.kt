package com.asnidev.trailkeeperoffgrid.ui.record

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.draw.rotate
import com.asnidev.trailkeeperoffgrid.data.Backup
import com.asnidev.trailkeeperoffgrid.data.Geo
import com.asnidev.trailkeeperoffgrid.data.Gpx
import com.asnidev.trailkeeperoffgrid.data.Identity
import com.asnidev.trailkeeperoffgrid.data.LocalStore
import com.asnidev.trailkeeperoffgrid.data.ShareBundle
import com.asnidev.trailkeeperoffgrid.data.TrailReports
import com.asnidev.trailkeeperoffgrid.data.local.TrackEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailReportEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailkeeperDb
import com.asnidev.trailkeeperoffgrid.ui.projects.PhotoViewerDialog
import com.asnidev.trailkeeperoffgrid.ui.projects.TaskPhotoStrip
import com.asnidev.trailkeeperoffgrid.record.RecPhase
import com.asnidev.trailkeeperoffgrid.record.RecPoint
import com.asnidev.trailkeeperoffgrid.record.TrackRecorder
import com.asnidev.trailkeeperoffgrid.record.TrackRecordingService
import com.asnidev.trailkeeperoffgrid.location.freshLocation
import com.asnidev.trailkeeperoffgrid.ui.share.launchShare
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.asnidev.trailkeeperoffgrid.data.SortList
import com.asnidev.trailkeeperoffgrid.ui.common.SortMenuButton
import com.asnidev.trailkeeperoffgrid.ui.common.rememberListSort
import com.asnidev.trailkeeperoffgrid.ui.common.sortedBy
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import com.asnidev.trailkeeperoffgrid.ui.common.ScrollToTopOnSortChange
import androidx.compose.foundation.lazy.rememberLazyListState

private val PRIORITIES = listOf("low", "medium", "high", "urgent")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RouteTab(projectId: String, activity: String, hasLocation: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val rec by TrackRecorder.state.collectAsStateWithLifecycle()
    val allTracks by remember(projectId) {
        TrailkeeperDb.db.trackDao().observeForProject(projectId)
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val allReports by remember {
        TrailkeeperDb.db.trailReportDao().observeForOrg(Identity.ORG_ID)
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val (trackSort, setTrackSort) = rememberListSort(SortList.ROUTES)
    val (reportSort, setReportSort) = rememberListSort(SortList.REPORTS)
    val listState = rememberLazyListState()
    val tracks = remember(allTracks, trackSort) {
        allTracks.sortedBy(trackSort, { it.id }, { it.name }, { it.createdAt }, { it.updatedAt })
    }
    val reports = remember(allReports, reportSort, projectId) {
        allReports.filter { it.projectId == projectId }
            .sortedBy(reportSort, { it.id }, { TrailReports.label(it.kind) }, { it.createdAt }, { it.updatedAt })
    }

    // Fixed items: record card, report button, GPX button, divider (0-3).
    // The reports header is item 4 (when there are reports); the routes header
    // follows the reports, their divider included.
    val reportsHeader = 4
    val routesHeader = if (reports.isEmpty()) 4 else 4 + 1 + reports.size + 1
    ScrollToTopOnSortChange(listState, reportSort, index = reportsHeader)
    ScrollToTopOnSortChange(listState, trackSort, index = routesHeader)

    var message by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var showMark by remember { mutableStateOf(false) }
    var showReport by remember { mutableStateOf(false) }
    var pendingDeleteReport by remember { mutableStateOf<TrailReportEntity?>(null) }
    var pendingDeleteTrack by remember { mutableStateOf<TrackEntity?>(null) }
    var name by remember { mutableStateOf("") }

    val gpxImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val r = Backup.importGpx(context, uri, projectId, forceKind = Gpx.Kind.TRACK)
                message = r.detail
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        message?.let {
            Surface(color = MaterialTheme.colorScheme.errorContainer, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(it, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer)
                    TextButton(onClick = { message = null }) { Text("Dismiss") }
                }
            }
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        when (rec.phase) {
                            RecPhase.IDLE ->
                                Button(
                                    onClick = { TrackRecordingService.start(context, projectId) },
                                    enabled = hasLocation,
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text(if (hasLocation) "Start recording" else "Location permission needed") }

                            RecPhase.RECORDING, RecPhase.PAUSED -> {
                                Text(
                                    fmtDuration(rec.movingMillis),
                                    style = MaterialTheme.typography.displaySmall,
                                    fontFamily = FontFamily.Monospace,
                                )
                                Text(
                                    "${fmtKm(rec.distanceM)} · ${rec.pointCount} points" +
                                        if (rec.phase == RecPhase.PAUSED) " · paused" else "",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                TrackBackRow(rec.points)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (rec.phase == RecPhase.RECORDING) {
                                        OutlinedButton(onClick = { TrackRecordingService.pause(context) }) { Text("Pause") }
                                    } else {
                                        Button(onClick = { TrackRecordingService.resume(context) }) { Text("Resume") }
                                    }
                                    OutlinedButton(onClick = { TrackRecordingService.stop(context) }) { Text("Stop") }
                                    OutlinedButton(onClick = { showMark = true }) { Text("Mark spot") }
                                }
                            }

                            RecPhase.STOPPED -> {
                                Text("Recorded route", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${fmtKm(rec.distanceM)} · ${fmtDuration(rec.movingMillis)} · ${rec.pointCount} points",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedTextField(
                                    value = name,
                                    onValueChange = { name = it },
                                    label = { Text("Name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        enabled = !saving && rec.pointCount >= 2,
                                        onClick = {
                                            saving = true
                                            scope.launch {
                                                runCatching { TrackRecorder.save(name, activity) }
                                                    .onFailure { e -> message = e.message ?: "Couldn't save the route" }
                                                name = ""
                                                saving = false
                                            }
                                        },
                                    ) {
                                        if (saving) CircularProgressIndicator(Modifier.size(16.dp)) else Text("Save route")
                                    }
                                    OutlinedButton(enabled = !saving, onClick = { TrackRecorder.reset(); name = "" }) {
                                        Text("Discard")
                                    }
                                }
                                if (rec.pointCount < 2) {
                                    Text(
                                        "Too few GPS points to save.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = { showReport = true },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Report a trail condition") }
            }

            item {
                OutlinedButton(
                    onClick = {
                        gpxImportLauncher.launch(
                            arrayOf("application/gpx+xml", "application/xml", "text/xml", "*/*")
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { Text("Import GPX (routes only)") }
            }

            item { HorizontalDivider() }

            if (reports.isNotEmpty()) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Condition reports (${reports.count { it.resolvedAt == null }} open)",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        SortMenuButton(reportSort, setReportSort)
                    }
                }
                items(reports, key = { it.id }) { r ->
                    ReportCard(
                        r = r,
                        onToggle = { scope.launch { LocalStore.setReportResolved(r.id, r.resolvedAt == null) } },
                        onDelete = { pendingDeleteReport = r },
                    )
                }
                item { HorizontalDivider() }
            }

            if (tracks.isEmpty()) {
                item {
                    Text(
                        "No routes recorded for this project yet.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Routes (${tracks.size})",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        SortMenuButton(trackSort, setTrackSort)
                    }
                }
                items(tracks, key = { it.id }) { t ->
                    TrackCard(t, onLongPressDelete = { pendingDeleteTrack = t })
                }
            }
        }
    }

    if (showReport) {
        ReportConditionDialog(
            onDismiss = { showReport = false },
            onSubmit = { status, kind, severity, note ->
                showReport = false
                scope.launch {
                    val loc = freshLocation(context)
                    runCatching {
                        LocalStore.createTrailReport(
                            projectId, status, kind, severity, note,
                            loc?.latitude, loc?.longitude,
                        )
                    }.onFailure { e -> message = e.message ?: "Couldn't save the report" }
                    if (loc == null) message = "Saved, but without a location (no GPS fix)."
                }
            },
        )
    }

    pendingDeleteReport?.let { r ->
        AlertDialog(
            onDismissRequest = { pendingDeleteReport = null },
            title = { Text("Delete this report?") },
            text = { Text("${TrailReports.label(r.kind)} · ${r.status}") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { LocalStore.deleteTrailReport(r.id) }
                    pendingDeleteReport = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDeleteReport = null }) { Text("Cancel") } },
        )
    }

    pendingDeleteTrack?.let { t ->
        AlertDialog(
            onDismissRequest = { pendingDeleteTrack = null },
            title = { Text("Delete this route?") },
            text = { Text("${t.name} — this can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch { LocalStore.deleteTrack(t.id) }
                    pendingDeleteTrack = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { pendingDeleteTrack = null }) { Text("Cancel") } },
        )
    }

    if (showMark) {
        MarkSpotDialog(
            onDismiss = { showMark = false },
            onMark = { title, priority ->
                showMark = false
                scope.launch {
                    val loc = freshLocation(context)
                    if (loc == null) {
                        message = "No GPS fix yet — try again in a moment."
                    } else {
                        runCatching {
                            LocalStore.createTaskAt(projectId, title, priority, loc.latitude, loc.longitude)
                        }.onFailure { e -> message = e.message ?: "Couldn't create the task" }
                    }
                }
            },
        )
    }
}

/** While a route is being recorded, [TrackRecorder] already receives a live
 * GPS fix every couple of seconds — its last point IS the current position,
 * so "track back to the start" is just the distance/bearing from the last
 * point to the first, recomputed on every new fix. No extra location
 * plumbing needed. */
@Composable
private fun TrackBackRow(points: List<RecPoint>) {
    val start = points.firstOrNull() ?: return
    val here = points.lastOrNull() ?: return
    if (start === here) return
    val distance = Geo.haversineM(here.lat, here.lon, start.lat, start.lon)
    if (distance < 3) return // at the start already
    val bearing = Geo.bearingDeg(here.lat, here.lon, start.lat, start.lon)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(
            Icons.Filled.ArrowUpward,
            contentDescription = null,
            modifier = Modifier.size(16.dp).rotate(bearing.toFloat()),
            tint = MaterialTheme.colorScheme.primary,
        )
        Text(
            "Track back: ${fmtKm(distance)} · ${Geo.cardinal(bearing)} (${bearing.toInt()}°) to start",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

@Composable
private fun TrackCard(t: TrackEntity, onLongPressDelete: () -> Unit) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var backInfo by remember(t.id) { mutableStateOf<String?>(null) }
    var checking by remember(t.id) { mutableStateOf(false) }

    Card(
        Modifier.fillMaxWidth().pointerInput(t.id) {
            awaitEachGesture {
                awaitFirstDown()
                val heldFull =
                    withTimeoutOrNull(1_000L) {
                        waitForUpOrCancellation()
                        true
                    } == null
                if (heldFull) {
                    onLongPressDelete()
                    waitForUpOrCancellation()
                }
            }
        },
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SourceTag(t.source)
                    Text(t.name, style = MaterialTheme.typography.titleMedium)
                }
                IconButton(onClick = { scope.launchShare(context) { ShareBundle.exportRoute(context, t.id) } }) {
                    Icon(Icons.Default.Share, contentDescription = "Share route", modifier = Modifier.size(18.dp))
                }
            }
            Text(
                "${fmtKm(t.lengthM)} · ${t.pointCount} points" +
                    (t.startedAt?.let { " · ${it.take(10)}" } ?: ""),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            backInfo?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            TextButton(
                enabled = !checking,
                onClick = {
                    checking = true
                    scope.launch {
                        val start = LocalStore.trackPoints(t.id).firstOrNull()?.let { it.lat to it.lon }
                            ?: Geo.lineLatLon(t.geometryJson).firstOrNull()
                        val loc = freshLocation(context)
                        backInfo = when {
                            start == null -> "No start point saved for this route."
                            loc == null -> "No GPS fix yet — try again in a moment."
                            else -> {
                                val d = Geo.haversineM(loc.latitude, loc.longitude, start.first, start.second)
                                val b = Geo.bearingDeg(loc.latitude, loc.longitude, start.first, start.second)
                                "${fmtKm(d)} · ${Geo.cardinal(b)} (${b.toInt()}°) to this route's start"
                            }
                        }
                        checking = false
                    }
                },
            ) { Text(if (checking) "Checking…" else "Bearing to start") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MarkSpotDialog(onDismiss: () -> Unit, onMark: (String, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf("medium") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mark spot as task") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    "Creates a task at your current location.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PRIORITIES.forEach { p ->
                        FilterChip(selected = priority == p, onClick = { priority = p }, label = { Text(p) })
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = { onMark(title.trim(), priority) }) { Text("Mark") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ReportCard(
    r: TrailReportEntity,
    onToggle: () -> Unit,
    onDelete: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var viewingPhoto by remember { mutableStateOf<String?>(null) }
    val resolved = r.resolvedAt != null
    val accent = when (r.status) {
        "passable" -> Color(0xFF4C6B3C)
        "caution" -> Color(0xFFD6A64B)
        else -> Color(0xFFB23B3B)
    }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(color = accent, shape = RoundedCornerShape(4.dp)) {
                    Text(
                        r.status.uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
                Text(
                    "${TrailReports.label(r.kind)} · ${r.severity}",
                    style = MaterialTheme.typography.titleSmall,
                )
            }
            if (r.note.isNotBlank()) {
                Text(r.note, style = MaterialTheme.typography.bodySmall)
            }
            com.asnidev.trailkeeperoffgrid.data.Coordinates.pointFromGeoJson(r.geometryJson)?.let { (lat, lon) ->
                com.asnidev.trailkeeperoffgrid.ui.common.CoordinatesRow(lat, lon)
            }
            Text(
                r.createdAt.take(10) + if (resolved) " · resolved" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            TaskPhotoStrip(
                photosJson = r.photosJson,
                photoDir = remember(r.id) { LocalStore.reportPhotoFolder(r.id) },
                onUpload = { file -> scope.launch { LocalStore.addReportPhoto(r.id, file) } },
                onDelete = { photoId -> scope.launch { LocalStore.deleteReportPhoto(r.id, photoId) } },
                onOpen = { viewingPhoto = it },
            )
            viewingPhoto?.let { url -> PhotoViewerDialog(url = url, onClose = { viewingPhoto = null }) }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onToggle) { Text(if (resolved) "Reopen" else "Mark resolved") }
                TextButton(onClick = onDelete) { Text("Delete") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportConditionDialog(
    onDismiss: () -> Unit,
    onSubmit: (status: String, kind: String, severity: String, note: String) -> Unit,
) {
    var status by remember { mutableStateOf("caution") }
    var kind by remember { mutableStateOf(TrailReports.KINDS.first()) }
    var severity by remember { mutableStateOf("medium") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Trail condition") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Logged at your current location.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Passability", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrailReports.STATUSES.forEach { s ->
                        FilterChip(selected = status == s, onClick = { status = s }, label = { Text(s) })
                    }
                }
                Text("What", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrailReports.KINDS.forEach { k ->
                        FilterChip(selected = kind == k, onClick = { kind = k }, label = { Text(TrailReports.label(k)) })
                    }
                }
                Text("Severity", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TrailReports.SEVERITIES.forEach { s ->
                        FilterChip(selected = severity == s, onClick = { severity = s }, label = { Text(s) })
                    }
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Note (optional)") },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSubmit(status, kind, severity, note.trim()) }) { Text("Save report") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun SourceTag(source: String) {
    val color = if (source == "imported") Color(0xFF2F6D7A) else Color(0xFF4C6B3C)
    Surface(color = color, shape = RoundedCornerShape(4.dp)) {
        Text(
            source.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

private fun fmtDuration(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    val sec = s % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

private fun fmtKm(m: Double): String =
    if (m < 1000) "${m.toInt()} m" else "%.2f km".format(m / 1000.0)
