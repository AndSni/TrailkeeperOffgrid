package com.asnidev.trailkeeperoffgrid.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.asnidev.trailkeeperoffgrid.data.local.InspectionFormEntity
import com.asnidev.trailkeeperoffgrid.ui.structures.formFields

internal fun targetLabel(target: String): String =
    com.asnidev.trailkeeperoffgrid.data.InspectionFormRules.targetLabel(target)

/** The list of active inspection forms, with Add, Edit, Copy and Delete. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InspectionFormsScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val forms by vm.inspectionForms.collectAsState()
    // null = list; "" = new form; else the id of the form being edited.
    var editorId by remember { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<InspectionFormEntity?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsState()
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    editorId?.let { id ->
        // No BackHandler here: the editor handles Back itself (it asks
        // "Discard changes?" first), and a handler here took priority.
        InspectionFormEditor(
            vm = vm,
            form = forms.firstOrNull { it.id == id },
            onClose = { editorId = null },
        )
        return
    }
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            androidx.compose.material3.TopAppBar(
                title = { Text("Inspection forms") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(onClick = { editorId = "" }) {
                Icon(Icons.Filled.Add, contentDescription = "Add form")
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Text(
                    "Checklists for the Log inspection button on a structure. " +
                        "Tap a form to edit it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (forms.isEmpty()) {
                item {
                    Text(
                        "No forms yet. Tap + to add one.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            }
            items(forms.sortedBy { it.name.lowercase() }, key = { it.id }) { f ->
                val count = remember(f.fieldsJson) { formFields(f).size }
                Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { editorId = f.id },
                ) {
                    Row(
                        Modifier.padding(start = 16.dp, end = 4.dp).heightIn(min = 56.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text(f.name, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${targetLabel(f.targetType)} \u00B7 $count fields",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { editorId = f.id }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit ${f.name}")
                        }
                        IconButton(onClick = { vm.copyInspectionForm(f.id) }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = "Copy ${f.name}")
                        }
                        IconButton(onClick = { deleting = f }) {
                            Icon(
                                Icons.Filled.Delete,
                                contentDescription = "Delete ${f.name}",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }

    deleting?.let { f ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete \"${f.name}\"?") },
            text = { Text("Old inspections keep their answers. You cannot use this form for new inspections.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteInspectionForm(f.id); deleting = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}
