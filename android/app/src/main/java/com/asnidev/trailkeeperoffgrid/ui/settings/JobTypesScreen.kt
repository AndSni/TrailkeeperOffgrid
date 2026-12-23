package com.asnidev.trailkeeperoffgrid.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.asnidev.trailkeeperoffgrid.data.JobTypeRules
import com.asnidev.trailkeeperoffgrid.data.local.JobTypeEntity

private fun unitLabel(unit: String) = if (unit == "m2") "m\u00B2" else unit

/** The unit in "Minutes per ...": one hour, one km, one m², one item. */
private fun rateUnitLabel(unit: String) = when (unit) {
    "hours" -> "hour"
    "count" -> "item"
    else -> unitLabel(unit)
}

private fun rateText(r: Double?): String =
    r?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() } ?: ""

/**
 * The editable job types used by the Work tab timer. "General trail work" is
 * the permanent fallback: deleting another job type moves its work records
 * to it, so it cannot be deleted.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JobTypesScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val types by vm.jobTypes.collectAsState()
    var editing by remember { mutableStateOf<JobTypeEntity?>(null) }
    var adding by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<JobTypeEntity?>(null) }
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
                title = { Text("Job types") },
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
                Icon(Icons.Filled.Add, contentDescription = "Add job type")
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
                    "Used by the timer on the Work tab. Tap a job type to edit it. " +
                        "When you delete one, its work records move to General trail work.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            items(types.sortedBy { it.label.lowercase() }, key = { it.id }) { t ->
                val locked = t.id == JobTypeRules.GENERAL_ID
                Card(
                    modifier = Modifier.fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { editing = t },
                ) {
                    Row(
                        Modifier.padding(start = 16.dp, end = 4.dp).heightIn(min = 56.dp).fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text(t.label, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${unitLabel(t.unit)} \u00B7 crew ${t.defaultCrew}" +
                                    (t.expectedRate?.let { " \u00B7 ${rateText(it)} min/${unitLabel(t.unit)}" } ?: ""),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(onClick = { editing = t }) {
                            Icon(Icons.Filled.Edit, contentDescription = "Edit ${t.label}")
                        }
                        if (locked) {
                            Icon(
                                Icons.Filled.Lock,
                                contentDescription = "Default job type, cannot be deleted",
                                modifier = Modifier.padding(horizontal = 14.dp).size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            IconButton(onClick = { deleting = t }) {
                                Icon(
                                    Icons.Filled.Delete,
                                    contentDescription = "Delete ${t.label}",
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
        JobTypeDialog(
            type = null,
            onDismiss = { adding = false },
            onSave = { label, unit, crew, rate, done ->
                vm.saveJobType(null, label, unit, crew, rate) { err ->
                    if (err == null) adding = false
                    done(err)
                }
            },
            onDelete = {},
        )
    }

    editing?.let { t ->
        JobTypeDialog(
            type = t,
            onDismiss = { editing = null },
            onSave = { label, unit, crew, rate, done ->
                vm.saveJobType(t.id, label, unit, crew, rate) { err ->
                    if (err == null) editing = null
                    done(err)
                }
            },
            onDelete = { editing = null; deleting = t },
        )
    }

    deleting?.let { t ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete \"${t.label}\"?") },
            text = { Text("Its work records move to General trail work. They are not deleted.") },
            confirmButton = {
                TextButton(onClick = { vm.deleteJobType(t.id); deleting = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun JobTypeDialog(
    type: JobTypeEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, Int, Double?, (String?) -> Unit) -> Unit,
    onDelete: () -> Unit,
) {
    var label by remember(type?.id) { mutableStateOf(type?.label ?: "") }
    var unit by remember(type?.id) { mutableStateOf(type?.unit ?: "hours") }
    var crew by remember(type?.id) { mutableStateOf((type?.defaultCrew ?: 1).toString()) }
    var rate by remember(type?.id) { mutableStateOf(rateText(type?.expectedRate)) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (type == null) "New job type" else "Edit job type") },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { v -> label = v.filter { !it.isISOControl() }.take(JobTypeRules.MAX_LABEL_CHARS); error = null },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Unit", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    JobTypeRules.UNITS.forEach { u ->
                        FilterChip(
                            selected = unit == u,
                            onClick = { unit = u; error = null },
                            label = { Text(unitLabel(u)) },
                        )
                    }
                }
                if (type != null) {
                    Text(
                        "Existing records keep the unit they were saved with.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedTextField(
                    value = crew,
                    onValueChange = { v -> crew = v.filter { it.isDigit() }.take(2); error = null },
                    label = { Text("Default crew") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = rate,
                    onValueChange = { v -> rate = v.filter { it.isDigit() || it == '.' || it == ',' }.take(10); error = null },
                    label = { Text("Expected rate (optional)") },
                    supportingText = { Text("Minutes per ${rateUnitLabel(unit)}") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth(),
                )
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (type != null && type.id != JobTypeRules.GENERAL_ID) {
                    Button(
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        onClick = onDelete,
                    ) { Text("Delete job type") }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val crewN = crew.toIntOrNull()
                val rateN = rate.trim().replace(',', '.').takeIf { it.isNotEmpty() }?.toDoubleOrNull()
                when {
                    crewN == null -> error = "Crew must be 1 to 50"
                    rate.isNotBlank() && rateN == null -> error = "Rate must be a number"
                    else -> onSave(label, unit, crewN, rateN) { error = it }
                }
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
