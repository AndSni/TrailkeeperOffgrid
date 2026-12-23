package com.asnidev.trailkeeperoffgrid.ui.structures

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asnidev.trailkeeperoffgrid.data.AnswerLine
import com.asnidev.trailkeeperoffgrid.data.InspectionAnswers
import androidx.compose.foundation.text.KeyboardOptions
import com.asnidev.trailkeeperoffgrid.data.ShareBundle
import com.asnidev.trailkeeperoffgrid.data.SortList
import com.asnidev.trailkeeperoffgrid.ui.common.ScrollToSaved
import com.asnidev.trailkeeperoffgrid.ui.common.SortMenuButton
import com.asnidev.trailkeeperoffgrid.ui.common.rememberListSort
import com.asnidev.trailkeeperoffgrid.ui.common.sortedBy
import com.asnidev.trailkeeperoffgrid.data.local.InspectionEntity
import com.asnidev.trailkeeperoffgrid.data.local.InspectionFormEntity
import com.asnidev.trailkeeperoffgrid.data.local.StructureEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrackEntity
import com.asnidev.trailkeeperoffgrid.data.local.TrailEntity
import com.asnidev.trailkeeperoffgrid.model.StructurePatchRequest
import com.asnidev.trailkeeperoffgrid.ui.common.PointPickerScreen
import com.asnidev.trailkeeperoffgrid.ui.share.launchShare
import kotlinx.coroutines.withTimeoutOrNull
import com.asnidev.trailkeeperoffgrid.ui.common.ScrollToTopOnSortChange
import androidx.activity.compose.BackHandler

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StructuresTab(
    vm: StructuresViewModel,
    hasLocation: Boolean,
    trails: List<TrailEntity> = emptyList(),
    tracks: List<TrackEntity> = emptyList(),
) {
    val structures by vm.structures.collectAsState()
    val structureTypes by vm.structureTypes.collectAsState()
    val forms by vm.forms.collectAsState()
    val allForms by vm.allForms.collectAsState()
    val inspections by vm.inspections.collectAsState()
    val saving by vm.saving.collectAsState()
    val message by vm.message.collectAsState()
    val context = LocalContext.current
    val shareScope = rememberCoroutineScope()

    // Hoisted above the add/pick early returns so the scroll to a saved
    // structure survives them.
    val (sort, setSort) = rememberListSort(SortList.STRUCTURES)
    val sortedStructures =
        remember(structures, sort) {
            structures.sortedBy(sort, { it.id }, { it.name }, { it.createdAt }, { it.updatedAt })
        }
    val listState = rememberLazyListState()
    ScrollToSaved(listState, sortedStructures, { it.id }, vm.savedStructureId, headerCount = 1)
    ScrollToTopOnSortChange(listState, sort)

    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingStructure by remember { mutableStateOf<StructureEntity?>(null) }
    // add flow: "none" | "form" | "picking"
    var addMode by remember { mutableStateOf("none") }
    var addName by remember { mutableStateOf("") }
    var addType by remember { mutableStateOf(DEFAULT_STRUCTURE_TYPE) }
    var addMaterial by remember { mutableStateOf("") }
    var addNotes by remember { mutableStateOf("") }
    var addColor by remember { mutableStateOf("") }
    var addPoint by remember { mutableStateOf<Pair<Double, Double>?>(null) }

    if (addMode == "picking") {
        PointPickerScreen(
            title = "Place the structure",
            hasLocation = hasLocation,
            initial = addPoint,
            trails = trails,
            tracks = tracks,
            onDone = { lat, lon -> addPoint = lat to lon; addMode = "form" },
            onCancel = { addMode = "form" },
        )
        return
    }
    if (addMode == "form") {
        BackHandler { addMode = "none" }
        AddStructureForm(
            name = addName, onName = { addName = it },
            type = addType, onType = { addType = it },
            types = structureTypes.map { it.key },
            onAddType = { label, done -> vm.addStructureType(label) { k -> done(k) } },
            material = addMaterial, onMaterial = { addMaterial = it },
            notes = addNotes, onNotes = { addNotes = it },
            color = addColor, onColor = { addColor = it },
            point = addPoint,
            saving = saving,
            onPickOnMap = { addMode = "picking" },
            onClearPoint = { addPoint = null },
            onCancel = { addMode = "none" },
            onCreate = {
                vm.addStructure(
                    addName, addType, addMaterial, addNotes, addColor,
                    addPoint?.first, addPoint?.second,
                )
                addName = ""; addType = DEFAULT_STRUCTURE_TYPE; addMaterial = ""; addNotes = ""
                addColor = ""; addPoint = null
                addMode = "none"
            },
        )
        return
    }

    Column(Modifier.fillMaxSize()) {
        message?.let {
            MessageBar(it, onDismiss = vm::clearMessage)
        }

        val open = structures.firstOrNull { it.id == openId }
        if (open != null) {
            BackHandler { openId = null }
            StructureDetail(
                structure = open,
                inspections = inspections.filter { it.structureId == open.id },
                forms = forms,
                allForms = allForms,
                saving = saving,
                onBack = { openId = null },
                onLog = { formId, answers, risk, condition, notes ->
                    vm.logInspection(open.id, formId, answers, risk, condition, notes, onDone = {})
                },
                onEditInspection = { id, risk, condition, notes -> vm.editInspection(id, risk, condition, notes) },
                onDeleteInspection = { id -> vm.deleteInspection(id) },
            )
        } else {
            Box(Modifier.fillMaxSize()) {
            LazyColumn(
                Modifier.fillMaxSize(),
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Structures (${structures.size})",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        SortMenuButton(sort, setSort)
                    }
                }
                if (structures.isEmpty()) {
                    item {
                        Text(
                            "No structures yet. Tap + to add a culvert, bridge, sign and more.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(sortedStructures, key = { it.id }) { s ->
                    val n = inspections.count { it.structureId == s.id }
                    // Hold for 1s -> edit/delete; a short tap opens it. Same
                    // shape as the project-card gesture in ProjectListScreen.
                    Card(
                        modifier = Modifier.fillMaxWidth().pointerInput(s.id) {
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
                                        editingStructure = s
                                        waitForUpOrCancellation()
                                    }
                                    released -> openId = s.id
                                }
                            }
                        }
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                StatusTag(s.status)
                                Text(
                                    s.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(start = 8.dp).weight(1f),
                                )
                                IconButton(
                                    onClick = { shareScope.launchShare(context) { ShareBundle.exportStructure(context, s.id) } },
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = "Share structure", modifier = Modifier.size(18.dp))
                                }
                            }
                            Text(
                                buildString {
                                    append(s.structureType.replace('_', ' '))
                                    if (s.material.isNotBlank()) append(" · ${s.material}")
                                    append(" · $n inspection${if (n == 1) "" else "s"}")
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            FloatingActionButton(
                onClick = { addMode = "form" },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
            ) {
                Icon(Icons.Default.Add, contentDescription = "New structure")
            }
            }
        }
    }

    editingStructure?.let { s ->
        EditStructureDialog(
            structure = s,
            types = structureTypes.map { it.key },
            onAddType = { label, done -> vm.addStructureType(label) { k -> done(k) } },
            onDismiss = { editingStructure = null },
            onSave = { req -> vm.patchStructure(s.id, req); editingStructure = null },
            onDelete = { vm.deleteStructure(s.id); editingStructure = null },
        )
    }
}

@Composable
private fun MessageBar(text: String, onDismiss: () -> Unit) {
    androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text,
                Modifier.weight(1f),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            TextButton(onClick = onDismiss) { Text("Dismiss") }
        }
    }
}

@Composable
private fun StructureDetail(
    structure: StructureEntity,
    inspections: List<InspectionEntity>,
    forms: List<InspectionFormEntity>,
    allForms: List<InspectionFormEntity>,
    saving: Boolean,
    onBack: () -> Unit,
    onLog: (String?, Map<String, Any?>, String?, String?, String) -> Unit,
    onEditInspection: (id: String, risk: String?, condition: String?, notes: String) -> Unit,
    onDeleteInspection: (id: String) -> Unit,
) {
    var showForm by remember { mutableStateOf(false) }
    var editingInspection by remember { mutableStateOf<InspectionEntity?>(null) }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Text(structure.name, style = MaterialTheme.typography.titleLarge)
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        StatusTag(structure.status)
                        Text(
                            structure.structureType.replace('_', ' '),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                    if (structure.material.isNotBlank()) {
                        Text("Material: ${structure.material}", style = MaterialTheme.typography.bodySmall)
                    }
                    if (structure.notes.isNotBlank()) {
                        Text(structure.notes, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        item {
            Button(onClick = { showForm = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Log inspection")
            }
        }
        item {
            Text(
                "Inspections (${inspections.size})",
                style = MaterialTheme.typography.titleSmall,
            )
        }
        if (inspections.isEmpty()) {
            item {
                Text(
                    "No inspections recorded for this structure.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        items(inspections, key = { it.id }) { i ->
            InspectionCard(i, allForms.firstOrNull { it.id == i.formId }, onLongPress = { editingInspection = i })
        }
    }

    if (showForm) {
        InspectionSheet(
            forms = forms,
            structureType = structure.structureType,
            saving = saving,
            onDismiss = { showForm = false },
            onSubmit = { formId, answers, risk, condition, notes ->
                onLog(formId, answers, risk, condition, notes)
                showForm = false
            },
        )
    }

    editingInspection?.let { i ->
        EditInspectionDialog(
            inspection = i,
            onDismiss = { editingInspection = null },
            onSave = { risk, condition, notes ->
                onEditInspection(i.id, risk, condition, notes)
                editingInspection = null
            },
            onDelete = {
                onDeleteInspection(i.id)
                editingInspection = null
            },
        )
    }
}

private const val COLLAPSED_ANSWERS = 4

@Composable
private fun InspectionCard(i: InspectionEntity, form: InspectionFormEntity?, onLongPress: () -> Unit) {
    val lines = remember(i.answersJson, form?.fieldsJson) {
        InspectionAnswers.format(form?.let { formFields(it) }.orEmpty(), i.answersJson)
    }
    var expanded by rememberSaveable(i.id) { mutableStateOf(false) }
    val answerCount = lines.count { !it.isHeading }
    val shown = if (expanded || answerCount <= COLLAPSED_ANSWERS) {
        lines
    } else {
        // First 4 answers; a heading with no answer left under it is dropped.
        val out = ArrayList<AnswerLine>()
        var count = 0
        for (l in lines) {
            if (!l.isHeading) {
                if (count == COLLAPSED_ANSWERS) break
                count++
            }
            out.add(l)
        }
        if (out.lastOrNull()?.isHeading == true) out.removeAt(out.lastIndex)
        out
    }
    // Hold for 1s -> edit/delete; matches the structure-card gesture above.
    Card(
        modifier = Modifier.fillMaxWidth().pointerInput(i.id) {
            awaitEachGesture {
                awaitFirstDown()
                val heldFull =
                    withTimeoutOrNull(1_000L) {
                        waitForUpOrCancellation()
                        true
                    } == null
                if (heldFull) {
                    onLongPress()
                    waitForUpOrCancellation()
                }
            }
        }
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(formatInspectedOn(i.inspectedOn), style = MaterialTheme.typography.titleSmall)
                i.risk?.let { RiskTag(it) }
            }
            if (i.formId != null) {
                val name = form?.name ?: "Removed form"
                val version = i.formVersion?.let { " \u00b7 v$it" }.orEmpty()
                Text(
                    name + version,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            i.condition?.let {
                Text(InspectionAnswers.conditionLine(it), style = MaterialTheme.typography.labelMedium)
            }
            for (l in shown) {
                if (l.isHeading) {
                    Text(
                        l.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                } else {
                    // A long text answer is cut to 3 lines until "Show all".
                    Text(
                        "${l.label}: ${l.value}",
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = if (expanded) Int.MAX_VALUE else 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (answerCount > COLLAPSED_ANSWERS) {
                TextButton(onClick = { expanded = !expanded }) {
                    Text(if (expanded) "Show less" else "Show all ($answerCount)")
                }
            }
            if (i.notes.isNotBlank()) {
                Text(i.notes, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

private fun formatInspectedOn(iso: String): String =
    runCatching {
        java.time.Instant.parse(iso)
            .atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm"))
    }.getOrDefault(iso.take(16).replace('T', ' '))

@Composable
fun EditStructureDialog(
    structure: StructureEntity,
    types: List<String>,
    onAddType: (String, (String) -> Unit) -> Unit,
    onDismiss: () -> Unit,
    onSave: (StructurePatchRequest) -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember(structure.id) { mutableStateOf(structure.name) }
    var type by remember(structure.id) { mutableStateOf(structure.structureType) }
    var status by remember(structure.id) { mutableStateOf(structure.status) }
    var material by remember(structure.id) { mutableStateOf(structure.material) }
    var notes by remember(structure.id) { mutableStateOf(structure.notes) }
    var color by remember(structure.id) { mutableStateOf(structure.color) }
    var statusMenu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit structure") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                StructureTypeField(type, types, { type = it }, onAddType, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box {
                        OutlinedButton(onClick = { statusMenu = true }) { Text(status.replace('_', ' ')) }
                        DropdownMenu(expanded = statusMenu, onDismissRequest = { statusMenu = false }) {
                            STRUCTURE_STATUSES.forEach { s ->
                                DropdownMenuItem(
                                    text = { Text(s.replace('_', ' ')) },
                                    onClick = { status = s; statusMenu = false },
                                )
                            }
                        }
                    }
                }
                OutlinedTextField(
                    value = material,
                    onValueChange = { material = it },
                    label = { Text("Material") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Marker colour", style = MaterialTheme.typography.labelLarge)
                ColorPicker(selected = color, onSelect = { color = it })
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = { confirmDelete = true },
                ) { Text("Delete structure") }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = {
                    onSave(
                        StructurePatchRequest(
                            name = name.trim(),
                            structureType = type,
                            status = status,
                            material = material.trim(),
                            color = color,
                            notes = notes.trim(),
                        )
                    )
                },
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete structure?") },
            text = { Text("\"${structure.name}\" will be removed. Its logged inspections stay on record.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditInspectionDialog(
    inspection: InspectionEntity,
    onDismiss: () -> Unit,
    onSave: (risk: String?, condition: String?, notes: String) -> Unit,
    onDelete: () -> Unit,
) {
    var risk by remember(inspection.id) { mutableStateOf(inspection.risk) }
    var condition by remember(inspection.id) { mutableStateOf(inspection.condition) }
    var notes by remember(inspection.id) { mutableStateOf(inspection.notes) }
    var confirmDelete by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit inspection") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    formatInspectedOn(inspection.inspectedOn),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OptionDropdown("Risk", risk, INSPECTION_RISKS) { risk = it }
                OptionDropdown("Structure condition", condition, STRUCTURE_STATUSES) { condition = it }
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = { confirmDelete = true },
                ) { Text("Delete inspection") }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(risk, condition, notes) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete inspection?") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddStructureForm(
    name: String, onName: (String) -> Unit,
    type: String, onType: (String) -> Unit,
    types: List<String>,
    onAddType: (String, (String) -> Unit) -> Unit,
    material: String, onMaterial: (String) -> Unit,
    notes: String, onNotes: (String) -> Unit,
    color: String, onColor: (String) -> Unit,
    point: Pair<Double, Double>?,
    saving: Boolean,
    onPickOnMap: () -> Unit,
    onClearPoint: () -> Unit,
    onCancel: () -> Unit,
    onCreate: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("New structure", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = name,
            onValueChange = onName,
            label = { Text("Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        StructureTypeField(type, types, onType, onAddType, Modifier.fillMaxWidth())
        OutlinedTextField(
            value = material,
            onValueChange = onMaterial,
            label = { Text("Material (optional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = notes,
            onValueChange = onNotes,
            label = { Text("Notes") },
            maxLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )
        Text("Marker colour", style = MaterialTheme.typography.labelLarge)
        ColorPicker(selected = color, onSelect = onColor)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onPickOnMap) {
                Text(if (point == null) "Place on map" else "Change location")
            }
            if (point != null) {
                Text(
                    "%.5f, %.5f".format(point.first, point.second),
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = onClearPoint) { Text("Clear") }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = name.isNotBlank() && !saving, onClick = onCreate) {
                if (saving) CircularProgressIndicator(Modifier.size(16.dp)) else Text("Create")
            }
            OutlinedButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InspectionSheet(
    forms: List<InspectionFormEntity>,
    structureType: String,
    saving: Boolean,
    onDismiss: () -> Unit,
    onSubmit: (String?, Map<String, Any?>, String?, String?, String) -> Unit,
) {
    // Only active forms. Forms for this structure type first, then "any", then the rest.
    val menuForms = remember(forms, structureType) {
        forms.filter { it.isActive }.sortedWith(
            compareBy<InspectionFormEntity> {
                when (it.targetType) {
                    structureType -> 0
                    "any" -> 1
                    else -> 2
                }
            }.thenBy { it.name.lowercase() },
        )
    }
    var formId by remember { mutableStateOf<String?>(null) }
    var formMenu by remember { mutableStateOf(false) }
    val answers = remember { mutableStateMapOf<String, Any?>() }
    var risk by remember { mutableStateOf<String?>(null) }
    var condition by remember { mutableStateOf<String?>(null) }
    var notes by remember { mutableStateOf("") }

    val selectedForm = forms.firstOrNull { it.id == formId }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log inspection") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()).heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box {
                    OutlinedButton(onClick = { formMenu = true }) {
                        Text(selectedForm?.name ?: "Freeform (no form)")
                    }
                    DropdownMenu(expanded = formMenu, onDismissRequest = { formMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Freeform (no form)") },
                            onClick = {
                                formId = null
                                answers.clear()
                                formMenu = false
                            },
                        )
                        menuForms.forEach { f ->
                            DropdownMenuItem(
                                text = { Text("${f.name} · v${f.version}") },
                                onClick = {
                                    formId = f.id
                                    answers.clear()
                                    formMenu = false
                                },
                            )
                        }
                    }
                }

                selectedForm?.let { form ->
                    formFields(form).forEach { field ->
                        FormField(
                            key = field.key,
                            label = field.label ?: field.key,
                            type = field.type,
                            choices = field.choices,
                            value = answers[field.key],
                            onValue = { answers[field.key] = it },
                        )
                    }
                }

                HorizontalDivider()
                OptionDropdown("Risk", risk, INSPECTION_RISKS) { risk = it }
                OptionDropdown("Structure condition (optional)", condition, STRUCTURE_STATUSES) { condition = it }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes") },
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = { onSubmit(formId, answers.toMap(), risk, condition, notes) },
            ) {
                if (saving) CircularProgressIndicator(Modifier.size(16.dp)) else Text("Save")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormField(
    key: String,
    label: String,
    type: String,
    choices: List<String>,
    value: Any?,
    onValue: (Any?) -> Unit,
) {
    when (type) {
        "section" -> Text(label, style = MaterialTheme.typography.titleSmall)
        "bool" ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(checked = value == true, onCheckedChange = { onValue(it) })
            }
        "number" ->
            OutlinedTextField(
                value = (value as? String) ?: "",
                onValueChange = { onValue(it) },
                label = { Text(label) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
            )
        "choice" ->
            Column {
                Text(label, style = MaterialTheme.typography.bodyMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    choices.forEach { c ->
                        FilterChip(
                            selected = value == c,
                            onClick = { onValue(c) },
                            label = { Text(c) },
                        )
                    }
                }
            }
        else ->
            OutlinedTextField(
                value = (value as? String) ?: "",
                onValueChange = { onValue(it) },
                label = { Text(label) },
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ColorPicker(selected: String, onSelect: (String) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        STRUCTURE_COLORS.forEach { hex ->
            val chosen = hex == selected
            if (hex.isBlank()) {
                FilterChip(selected = chosen, onClick = { onSelect("") }, label = { Text("default") })
            } else {
                androidx.compose.material3.Surface(
                    color = Color(android.graphics.Color.parseColor(hex)),
                    shape = RoundedCornerShape(50),
                    border = if (chosen) androidx.compose.foundation.BorderStroke(3.dp, MaterialTheme.colorScheme.onSurface) else null,
                    modifier = Modifier.size(34.dp).clickable { onSelect(hex) },
                ) {}
            }
        }
    }
}

@Composable
private fun StatusTag(status: String) {
    val color = when (status) {
        "failed" -> MaterialTheme.colorScheme.error
        "needs_repair" -> Color(0xFFD6A64B)
        "monitor" -> Color(0xFF2F6D7A)
        "decommissioned" -> MaterialTheme.colorScheme.onSurfaceVariant
        else -> Color(0xFF2E7D32)
    }
    Tag(status.replace('_', ' ').uppercase(), color)
}

@Composable
private fun RiskTag(risk: String) {
    val color = when (risk) {
        "critical" -> MaterialTheme.colorScheme.error
        "high" -> Color(0xFFD6A64B)
        "medium" -> Color(0xFF2F6D7A)
        else -> Color(0xFF2E7D32)
    }
    Tag("RISK ${risk.uppercase()}", color)
}

@Composable
private fun Tag(text: String, color: Color) {
    androidx.compose.material3.Surface(color = color, shape = RoundedCornerShape(4.dp)) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** New structures start with this type; deleted types also fall back to it. */
private const val DEFAULT_STRUCTURE_TYPE = "other"

/** "needs_repair" shown as "Needs repair". */
private fun optionLabel(v: String): String =
    v.replace('_', ' ').replaceFirstChar { it.uppercase(java.util.Locale.ROOT) }

/** Read-only full-width dropdown: "Not set" (null) plus [options]; stores the raw option value. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OptionDropdown(label: String, value: String?, options: List<String>, onValue: (String?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = value?.let { optionLabel(it) } ?: "Not set",
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label) },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth().heightIn(min = 56.dp),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            DropdownMenuItem(
                text = { Text("Not set") },
                onClick = { onValue(null); expanded = false },
                modifier = Modifier.heightIn(min = 48.dp),
            )
            options.forEach { o ->
                DropdownMenuItem(
                    text = { Text(optionLabel(o)) },
                    onClick = { onValue(o); expanded = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StructureTypeField(
    type: String,
    types: List<String>,
    onType: (String) -> Unit,
    onAddType: (label: String, onAdded: (String) -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    var showNew by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        OutlinedTextField(
            value = type.replace('_', ' '),
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text("Type") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.menuAnchor().fillMaxWidth(),
        )
        ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            types.forEach { t ->
                DropdownMenuItem(
                    text = { Text(t.replace('_', ' ')) },
                    onClick = { onType(t); expanded = false },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text("New type\u2026") },
                leadingIcon = { Icon(Icons.Default.Add, contentDescription = null) },
                onClick = { expanded = false; showNew = true },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
    if (showNew) {
        var label by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showNew = false },
            title = { Text("New structure type") },
            text = {
                OutlinedTextField(
                    value = label,
                    onValueChange = { v -> label = v.filter { !it.isISOControl() }.take(40) },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(
                    enabled = label.isNotBlank(),
                    onClick = { onAddType(label) { key -> onType(key) }; showNew = false },
                ) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showNew = false }) { Text("Cancel") } },
        )
    }
}
