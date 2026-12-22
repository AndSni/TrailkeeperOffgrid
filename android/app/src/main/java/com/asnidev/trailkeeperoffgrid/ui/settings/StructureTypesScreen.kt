package com.asnidev.trailkeeperoffgrid.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.asnidev.trailkeeperoffgrid.data.local.StructureTypeEntity

private const val LOCKED_KEY = "other"

/**
 * The editable structure-type taxonomy (culvert, bridge, boardwalk, …) -
 * distinct from editing individual structures on the Structures tab.
 * "other" is the default for new structures and the permanent fallback:
 * deleting a type reassigns its structures to it, so it can't itself be
 * renamed or deleted. Tap a type (or its pencil) to rename it.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StructureTypesScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val types by vm.structureTypes.collectAsState()
    var editing by remember { mutableStateOf<StructureTypeEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<StructureTypeEntity?>(null) }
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
            androidx.compose.material3.TopAppBar(
                title = { Text("Structure types") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }) {
                Icon(Icons.Filled.Add, contentDescription = "Add type")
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
                    "Used when you add or edit a structure. New structures start " +
                        "as \"other\". Tap a type to rename it. When you delete a type, " +
                        "its structures change to \"other\".",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(types, key = { it.key }) { t ->
                val locked = t.key == LOCKED_KEY
                Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable(enabled = !locked) { editing = t },
                ) {
                    Row(
                        Modifier.padding(start = 16.dp, end = 4.dp).heightIn(min = 56.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            t.key.replace('_', ' '),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f),
                        )
                        if (locked) {
                            Text(
                                "Default",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = "Default type, cannot be changed",
                                modifier = Modifier.padding(start = 8.dp, end = 12.dp).size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            IconButton(onClick = { editing = t }) {
                                Icon(Icons.Filled.Edit, contentDescription = "Rename ${t.key.replace('_', ' ')}")
                            }
                            IconButton(onClick = { deleting = t }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Delete ${t.key.replace('_', ' ')}",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (adding) {
        AddTypeDialog(
            onDismiss = { adding = false },
            onAdd = { label -> vm.addStructureType(label); adding = false },
        )
    }

    editing?.let { t ->
        EditTypeDialog(
            type = t,
            onDismiss = { editing = null },
            onSave = { label -> vm.renameStructureType(t.key, label); editing = null },
            onDelete = { editing = null; deleting = t },
        )
    }

    deleting?.let { t ->
        DeleteTypeDialog(
            type = t,
            onDismiss = { deleting = null },
            onConfirm = { vm.deleteStructureType(t.key); deleting = null },
        )
    }
}

@Composable
private fun DeleteTypeDialog(type: StructureTypeEntity, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Delete \"${type.key.replace('_', ' ')}\"?") },
        text = { Text("Structures of this type change to \"other\". They are not deleted.") },
        confirmButton = { TextButton(onClick = onConfirm) { Text("Delete") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun AddTypeDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var label by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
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
            TextButton(enabled = label.isNotBlank(), onClick = { onAdd(label) }) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun EditTypeDialog(
    type: StructureTypeEntity,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onDelete: () -> Unit,
) {
    var label by remember(type.key) { mutableStateOf(type.key.replace('_', ' ')) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Edit structure type") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { v -> label = v.filter { !it.isISOControl() }.take(40) },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = onDelete,
                ) { Text("Delete type") }
            }
        },
        confirmButton = {
            TextButton(enabled = label.isNotBlank(), onClick = { onSave(label) }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
