package com.asnidev.trailkeeperoffgrid.ui.segments

import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewModelScope
import com.asnidev.trailkeeperoffgrid.data.ShareBundle
import com.asnidev.trailkeeperoffgrid.ui.share.launchShare
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val DAY_MS = 86_400_000L

/** From/To dates, the record count, and Share or Save of the hours CSV. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HoursExportDialog(vm: SegmentWorkViewModel, onDismiss: () -> Unit) {
    val context = LocalContext.current
    // The view model scope outlives the dialog: Share and Save finish after onDismiss().
    val scope = vm.viewModelScope
    val today = remember { LocalDate.now() }
    var fromDay by rememberSaveable { mutableLongStateOf(LocalDate.of(today.year, 1, 1).toEpochDay()) }
    var toDay by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    var picking by rememberSaveable { mutableStateOf<String?>(null) } // "from" | "to"
    var count by remember { mutableStateOf<Int?>(null) }
    var busy by remember { mutableStateOf(false) }
    val from = LocalDate.ofEpochDay(fromDay)
    val to = LocalDate.ofEpochDay(toDay)
    val valid = !from.isAfter(to)
    val fmt = remember { DateTimeFormatter.ISO_LOCAL_DATE }
    val hourValue by remember { com.asnidev.trailkeeperoffgrid.data.HourValuePrefs.flow() }
        .collectAsState(initial = null)

    LaunchedEffect(fromDay, toDay) {
        count = null
        if (valid) count = vm.countHours(from, to)
    }

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        // The application context: the job can outlive this screen (rotation).
        val app = context.applicationContext
        scope.launch {
            busy = true
            val r = vm.exportHours(from, to)
            val msg = r.fold(
                onSuccess = { file ->
                    runCatching {
                        withContext(Dispatchers.IO) {
                            app.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                                file.inputStream().use { it.copyTo(out) }
                            } ?: error("Couldn't open the file")
                        }
                    }.fold(
                        { "CSV saved" },
                        {
                            deleteDocument(app, uri)
                            "Save failed: ${it.message ?: "unknown error"}"
                        },
                    )
                },
                onFailure = {
                    // Remove the empty document that the picker created.
                    deleteDocument(app, uri)
                    "Export failed: ${it.message ?: "unknown error"}"
                },
            )
            busy = false
            Toast.makeText(app, msg, Toast.LENGTH_LONG).show()
            if (msg == "CSV saved") onDismiss()
        }
    }

    picking?.let { which ->
        val initial = (if (which == "from") fromDay else toDay) * DAY_MS
        val state = rememberDatePickerState(initialSelectedDateMillis = initial)
        DatePickerDialog(
            onDismissRequest = { picking = null },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { ms ->
                        if (which == "from") fromDay = Math.floorDiv(ms, DAY_MS) else toDay = Math.floorDiv(ms, DAY_MS)
                    }
                    picking = null
                }) { Text("OK") }
            },
            dismissButton = { TextButton(onClick = { picking = null }) { Text("Cancel") } },
        ) { DatePicker(state = state) }
    }

    val canExport = valid && !busy && (count ?: 0) > 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export hours (CSV)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { picking = "from" }, modifier = Modifier.fillMaxWidth()) {
                    Text("From: ${from.format(fmt)}")
                }
                OutlinedButton(onClick = { picking = "to" }, modifier = Modifier.fillMaxWidth()) {
                    Text("To: ${to.format(fmt)}")
                }
                when {
                    !valid -> Text(
                        "The From date is after the To date. Change one of them.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    count == null -> Text("Counting records\u2026", style = MaterialTheme.typography.bodyMedium)
                    count == 0 -> Text(
                        "No work records in this range.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    else -> Text(
                        "$count work record${if (count == 1) "" else "s"} in this range.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(
                    hourValue?.let {
                        "Value column: ${"%.2f".format(java.util.Locale.ROOT, it.amount)} ${it.currency} per volunteer hour (set in Settings)."
                    } ?: "You can set an hour value in Settings to add a value column.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = canExport,
                    onClick = { saver.launch("hours-${from.format(fmt)}-${to.format(fmt)}.csv") },
                ) { Text("Save") }
                Button(
                    enabled = canExport,
                    onClick = {
                        scope.launchShare(context, mime = "text/csv") {
                            val r = vm.exportHours(from, to)
                            ShareBundle.Result(r.isSuccess, r.exceptionOrNull()?.message ?: "", r.getOrNull())
                        }
                        onDismiss()
                    },
                ) { Text("Share") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Deletes a document that a failed save left behind. Never throws. */
private suspend fun deleteDocument(app: android.content.Context, uri: Uri) {
    runCatching {
        withContext(NonCancellable + Dispatchers.IO) {
            DocumentsContract.deleteDocument(app.contentResolver, uri)
        }
    }
}
