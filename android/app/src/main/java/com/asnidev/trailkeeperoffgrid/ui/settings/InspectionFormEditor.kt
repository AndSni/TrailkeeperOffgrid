package com.asnidev.trailkeeperoffgrid.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.asnidev.trailkeeperoffgrid.data.InspectionFormRules
import com.asnidev.trailkeeperoffgrid.data.local.InspectionFormEntity
import com.asnidev.trailkeeperoffgrid.model.InspectionFieldDto
import com.asnidev.trailkeeperoffgrid.ui.structures.formFields

private val TYPE_LABELS = listOf(
    "section" to "Section",
    "bool" to "Yes/No",
    "number" to "Number",
    "choice" to "Choice",
    "text" to "Text",
)

/** One field in the editor. [uid] keeps list identity while the user moves fields. */
private data class FieldDraft(
    val uid: Int,
    val key: String,
    val type: String,
    val label: String,
    val required: Boolean,
    val choices: List<String>,
)

/** Create ([form] null) or edit one inspection form. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun InspectionFormEditor(vm: SettingsViewModel, form: InspectionFormEntity?, onClose: () -> Unit) {
    val structureTypes by vm.structureTypes.collectAsState()
    var nextUid by remember { mutableStateOf(0) }
    var name by remember { mutableStateOf(form?.name ?: "") }
    var target by remember { mutableStateOf(form?.targetType ?: "any") }
    var targetMenu by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val fields = remember {
        mutableStateListOf<FieldDraft>().also { list ->
            form?.let { f ->
                formFields(f).forEach { d ->
                    list.add(FieldDraft(nextUid++, d.key, d.type, d.label ?: "", d.required, d.choices))
                }
            }
        }
    }

    val initialName = remember { name }
    val initialTarget = remember { target }
    val initialFields = remember { fields.map { it.copy(uid = 0) } }
    var confirmDiscard by remember { mutableStateOf(false) }
    // Read the state when Back is pressed, not at composition: a remembered
    // handler with a captured "dirty" value skipped the question.
    fun isDirty() = name != initialName || target != initialTarget ||
        fields.map { it.copy(uid = 0) } != initialFields
    fun back() { if (isDirty()) confirmDiscard = true else onClose() }
    BackHandler { back() }
    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            title = { Text("Discard changes?") },
            text = { Text("The changes to this form are not saved.") },
            confirmButton = { TextButton(onClick = { confirmDiscard = false; onClose() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
        )
    }

    fun update(i: Int, f: (FieldDraft) -> FieldDraft) {
        fields[i] = f(fields[i]); error = null
    }
    fun move(i: Int, to: Int) {
        if (to !in fields.indices) return
        val item = fields.removeAt(i)
        fields.add(to, item)
    }

    fun save() {
        val dtos = fields.map {
            InspectionFieldDto(
                key = it.key, label = it.label, type = it.type,
                required = it.required, choices = it.choices,
            )
        }
        saving = true
        vm.saveInspectionForm(form?.id, name, target, dtos) { err ->
            saving = false
            if (err == null) onClose() else error = err
        }
    }

    val typeKeys = structureTypes.map { it.key }.let { if (target != "any" && target !in it) it + target else it }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (form == null) "New form" else "Edit form") },
                navigationIcon = {
                    IconButton(onClick = { back() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back, discard changes")
                    }
                },
                actions = { TextButton(enabled = !saving, onClick = ::save) { Text("Save") } },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            error?.let { e ->
                item {
                    Surface(color = MaterialTheme.colorScheme.errorContainer, shape = MaterialTheme.shapes.small) {
                        Text(
                            e,
                            Modifier.fillMaxWidth().padding(12.dp),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = name,
                    onValueChange = { v -> name = v.filter { !it.isISOControl() }.take(InspectionFormRules.MAX_NAME_CHARS); error = null },
                    label = { Text("Form name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Use for", style = MaterialTheme.typography.labelLarge)
                    Box {
                        OutlinedButton(onClick = { targetMenu = true }) { Text(targetLabel(target)) }
                        DropdownMenu(expanded = targetMenu, onDismissRequest = { targetMenu = false }) {
                            DropdownMenuItem(
                                text = { Text("Any structure") },
                                onClick = { target = "any"; targetMenu = false; error = null },
                            )
                            typeKeys.forEach { k ->
                                DropdownMenuItem(
                                    text = { Text(targetLabel(k)) },
                                    onClick = { target = k; targetMenu = false; error = null },
                                )
                            }
                        }
                    }
                }
            }
            item {
                Text("Fields (${fields.size})", style = MaterialTheme.typography.titleSmall)
            }
            itemsIndexed(fields, key = { _, f -> f.uid }) { i, f ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Field ${i + 1}",
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.weight(1f),
                            )
                            IconButton(enabled = i > 0, onClick = { move(i, i - 1) }) {
                                Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Move field ${i + 1} up")
                            }
                            IconButton(enabled = i < fields.lastIndex, onClick = { move(i, i + 1) }) {
                                Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Move field ${i + 1} down")
                            }
                            IconButton(onClick = { fields.removeAt(i); error = null }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Delete field ${i + 1}",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TYPE_LABELS.forEach { (t, l) ->
                                FilterChip(
                                    selected = f.type == t,
                                    onClick = {
                                        update(i) {
                                            it.copy(
                                                type = t,
                                                required = it.required && t != "section",
                                                choices = if (t == "choice" && it.choices.isEmpty()) listOf("", "") else it.choices,
                                            )
                                        }
                                    },
                                    label = { Text(l) },
                                )
                            }
                        }
                        OutlinedTextField(
                            value = f.label,
                            onValueChange = { v ->
                                update(i) { it.copy(label = v.filter { c -> !c.isISOControl() }.take(InspectionFormRules.MAX_LABEL_CHARS)) }
                            },
                            label = { Text(if (f.type == "section") "Section title" else "Question") },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (f.type != "section") {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("Required", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                Switch(checked = f.required, onCheckedChange = { v -> update(i) { it.copy(required = v) } })
                            }
                        }
                        if (f.type == "choice") {
                            f.choices.forEachIndexed { ci, c ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = c,
                                        onValueChange = { v ->
                                            update(i) {
                                                it.copy(choices = it.choices.toMutableList().also { l ->
                                                    l[ci] = v.filter { ch -> !ch.isISOControl() }.take(InspectionFormRules.MAX_CHOICE_CHARS)
                                                })
                                            }
                                        },
                                        label = { Text("Option ${ci + 1}") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(onClick = {
                                        update(i) { it.copy(choices = it.choices.toMutableList().also { l -> l.removeAt(ci) }) }
                                    }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Remove option ${ci + 1}")
                                    }
                                }
                            }
                            if (f.choices.size < InspectionFormRules.MAX_CHOICES) {
                                TextButton(onClick = { update(i) { it.copy(choices = it.choices + "") } }) {
                                    Icon(Icons.Filled.Add, contentDescription = null)
                                    Text("Add option", Modifier.padding(start = 4.dp))
                                }
                            }
                        }
                    }
                }
            }
            item {
                if (fields.size < InspectionFormRules.MAX_FIELDS) {
                    OutlinedButton(
                        onClick = {
                            fields.add(FieldDraft(nextUid++, "", "bool", "", false, emptyList()))
                            error = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Text("Add field", Modifier.padding(start = 4.dp))
                    }
                }
            }
        }
    }
}
