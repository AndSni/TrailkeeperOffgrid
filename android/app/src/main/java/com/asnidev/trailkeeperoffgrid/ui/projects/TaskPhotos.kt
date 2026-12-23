package com.asnidev.trailkeeperoffgrid.ui.projects

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.asnidev.trailkeeperoffgrid.data.ImageCompress
import com.asnidev.trailkeeperoffgrid.data.LocalStore
import com.asnidev.trailkeeperoffgrid.data.ShareImportRules
import com.asnidev.trailkeeperoffgrid.data.local.TaskEntity
import com.google.gson.JsonParser
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

data class TaskPhotoRef(val id: String = "", val caption: String = "", val url: String = "")

/** Parses `photosJson` and drops any entry whose `url` doesn't resolve inside
 * [photoDir], the item's own photo folder — a restored backup is untrusted
 * input, and both the strip and the full-screen viewer read `url` straight
 * off the filesystem. A null [photoDir] (bad item id) keeps no entry.
 *
 * Parsed by hand, not with Gson reflection: the code never constructs
 * [TaskPhotoRef] directly, so R8 removed the class from the release build
 * and every non-empty list crashed with a ClassCastException. */
fun parseTaskPhotos(json: String, photoDir: File?): List<TaskPhotoRef> =
    runCatching {
        JsonParser.parseString(json.ifBlank { "[]" }).asJsonArray.mapNotNull { el ->
            val o = if (el.isJsonObject) el.asJsonObject else return@mapNotNull null
            fun str(key: String): String =
                o.get(key)?.takeIf { it.isJsonPrimitive }?.asString ?: ""
            TaskPhotoRef(id = str("id"), caption = str("caption"), url = str("url"))
        }
    }.getOrDefault(emptyList())
        .filter { it.id.isNotEmpty() && photoDir != null && ShareImportRules.isInsideDir(it.url, photoDir) }

/** Camera + gallery + compress, shared by the photo strip and the new-task
 * dialog. [onFile] gets a compressed JPEG in `cacheDir`. The raw camera file
 * is deleted after the compress step. */
class PhotoCapture(
    val working: Boolean,
    val takePhoto: () -> Unit,
    val pickPhoto: () -> Unit,
)

@Composable
fun rememberPhotoCapture(onFile: (File) -> Unit): PhotoCapture {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var working by remember { mutableStateOf(false) }
    var pendingCameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    val currentOnFile by rememberUpdatedState(onFile)

    fun uploadFrom(uri: Uri, rawToDelete: File?) {
        working = true
        scope.launch {
            val file =
                withContext(Dispatchers.IO) {
                    val result = runCatching { ImageCompress.compressForUpload(context, uri) }.getOrNull()
                    if (rawToDelete != null && isInCameraCaptures(context, rawToDelete)) {
                        runCatching { rawToDelete.delete() }
                    }
                    result
                }
            working = false
            if (file != null) currentOnFile(file)
        }
    }

    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
            if (uri != null) uploadFrom(uri, null)
        }

    val cameraLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
            val path = pendingCameraPath
            pendingCameraPath = null
            if (path != null) {
                val raw = File(path)
                if (success) {
                    val uri =
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", raw)
                    uploadFrom(uri, raw)
                } else if (isInCameraCaptures(context, raw)) {
                    runCatching { raw.delete() }
                }
            }
        }

    return PhotoCapture(
        working = working,
        takePhoto = {
            val dir = File(context.cacheDir, "camera_captures").apply { mkdirs() }
            val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            pendingCameraPath = file.absolutePath
            cameraLauncher.launch(uri)
        },
        pickPhoto = {
            picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
    )
}

private fun isInCameraCaptures(context: Context, f: File): Boolean =
    runCatching {
            f.canonicalFile.parentFile == File(context.cacheDir, "camera_captures").canonicalFile
        }
        .getOrDefault(false)

/** Deletes [f] only if it is a file inside `cacheDir`. */
fun deleteCacheFile(context: Context, f: File) {
    runCatching {
        val root = context.cacheDir.canonicalFile
        val c = f.canonicalFile
        if (c.isFile && c.path.startsWith(root.path + File.separator)) c.delete()
    }
}

/** A photo strip for anything that carries a `photosJson` column of
 * `[{id, caption, url}]` — tasks and trail-condition reports share the
 * shape, so this doesn't take a [TaskEntity] directly. [photoDir] is the
 * item's own folder ([LocalStore.taskPhotoFolder] or
 * [LocalStore.reportPhotoFolder]); only photos inside it show. */
@Composable
fun TaskPhotoStrip(
    photosJson: String,
    photoDir: File?,
    onUpload: (java.io.File) -> Unit,
    onDelete: (photoId: String) -> Unit,
    onOpen: (url: String) -> Unit,
) {
    val photos = remember(photosJson, photoDir) { parseTaskPhotos(photosJson, photoDir) }
    var pendingDelete by remember { mutableStateOf<TaskPhotoRef?>(null) }
    var showAddChooser by remember { mutableStateOf(false) }

    val capture = rememberPhotoCapture(onFile = onUpload)
    val working = capture.working
    Text("Photos (${photos.size})", style = MaterialTheme.typography.labelLarge)
    Text(
        "Tap to view · hold to delete",
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            OutlinedButton(
                onClick = { showAddChooser = true },
                modifier = Modifier.size(96.dp),
                enabled = !working,
            ) {
                if (working) CircularProgressIndicator(Modifier.size(18.dp))
                else Icon(Icons.Default.Add, contentDescription = "Add photo")
            }
        }
        items(photos, key = { it.id }) { p ->
            val url = p.url
            AsyncImage(
                model = File(url),
                contentDescription = p.caption,
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier.size(96.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .pointerInput(p.id) {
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
                                        pendingDelete = p
                                        waitForUpOrCancellation()
                                    }
                                    released -> onOpen(url)
                                }
                            }
                        },
            )
        }
    }

    if (showAddChooser) {
        AlertDialog(
            onDismissRequest = { showAddChooser = false },
            title = { Text("Add photo") },
            text = {
                Column {
                    TextButton(
                        onClick = {
                            showAddChooser = false
                            capture.takePhoto()
                        }
                    ) { Text("Take photo") }
                    TextButton(
                        onClick = {
                            showAddChooser = false
                            capture.pickPhoto()
                        }
                    ) { Text("Choose from gallery") }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showAddChooser = false }) { Text("Cancel") } },
        )
    }

    pendingDelete?.let { photo ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete photo?") },
            text = { Text("This deletes the photo from this phone. You cannot undo this.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDelete(photo.id)
                        pendingDelete = null
                    }
                ) {
                    Text("Delete")
                }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } },
        )
    }
}

@Composable
fun PhotoViewerDialog(url: String, onClose: () -> Unit) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        var scale by remember { mutableFloatStateOf(1f) }
        var offset by remember { mutableStateOf(Offset.Zero) }
        Box(
            Modifier.fillMaxSize()
                .background(Color.Black)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 6f)
                        offset = if (scale > 1f) offset + pan else Offset.Zero
                    }
                }
        ) {
            AsyncImage(
                model = File(url),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier =
                    Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    },
            )
            IconButton(onClick = onClose, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
            }
            Column(
                Modifier.align(Alignment.BottomCenter).padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    "Pinch to zoom",
                    color = Color.White.copy(alpha = 0.6f),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.height(16.dp),
                )
            }
        }
    }
}
