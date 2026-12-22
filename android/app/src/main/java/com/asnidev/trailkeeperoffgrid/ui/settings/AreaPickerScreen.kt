package com.asnidev.trailkeeperoffgrid.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.asnidev.trailkeeperoffgrid.data.OfflineEstimate
import com.asnidev.trailkeeperoffgrid.ui.map.MapStyle
import com.asnidev.trailkeeperoffgrid.ui.map.defaultCameraPosition
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import java.util.Locale

/** A map box in degrees; [crossesAntimeridian] when it cannot be one download box. */
private data class AreaBox(
    val west: Double, val south: Double, val east: Double, val north: Double,
    val centerLat: Double, val centerLon: Double,
    val crossesAntimeridian: Boolean,
) {
    val estimate: OfflineEstimate.Estimate? =
        if (crossesAntimeridian) null else OfflineEstimate.estimate(west, south, east, north)
}

private fun visibleBox(map: MapLibreMap): AreaBox? {
    val b = runCatching { map.projection.visibleRegion.latLngBounds }.getOrNull() ?: return null
    val w = b.longitudeWest
    val e = b.longitudeEast
    val crosses = w < -180.0 || e > 180.0 || w >= e || e - w >= 360.0
    val s = b.latitudeSouth.coerceIn(-85.0, 85.0)
    val n = b.latitudeNorth.coerceIn(-85.0, 85.0)
    val c = map.cameraPosition.target
    return AreaBox(w, s, e, n, c?.latitude ?: (s + n) / 2, c?.longitude ?: (w + e) / 2, crosses)
}

private fun defaultAreaName(b: AreaBox) =
    String.format(Locale.US, "Area %.2f, %.2f", b.centerLat, b.centerLon)

/**
 * Full-screen map; the visible map area is the download box. The estimate
 * updates on camera idle. Download starts through [SettingsViewModel.downloadArea]
 * and returns to the offline maps screen, where the running download shows.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AreaPickerScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var box by remember { mutableStateOf<AreaBox?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var nameEdited by rememberSaveable { mutableStateOf(false) }
    var mapUnavailable by remember { mutableStateOf(false) }
    val styleLoaded = remember { booleanArrayOf(false) }
    val mapRef = remember { arrayOfNulls<MapLibreMap>(1) }

    fun refresh(map: MapLibreMap) {
        val b = visibleBox(map) ?: return
        box = b
        if (!nameEdited) name = defaultAreaName(b)
    }

    val mapView = remember {
        MapView(context).apply {
            onCreate(null)
            addOnDidFailLoadingMapListener { if (!styleLoaded[0]) mapUnavailable = true }
            getMapAsync { map ->
                mapRef[0] = map
                map.cameraPosition = defaultCameraPosition(context)
                map.setStyle(Style.Builder().fromUri(MapStyle.URL)) {
                    styleLoaded[0] = true
                    mapUnavailable = false
                    refresh(map)
                }
                map.addOnCameraIdleListener { refresh(map) }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            mapView.onStop()
            mapView.onDestroy()
        }
    }

    val est = box?.estimate
    val tooLarge = est?.tooLarge == true
    val crosses = box?.crossesAntimeridian == true
    val nameOk = name.isNotBlank()
    val canDownload = box != null && !crosses && !tooLarge && nameOk
    var startError by rememberSaveable { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxSize().imePadding()) {
        TopAppBar(
            title = { Text("Choose area") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
            },
        )
        Box(Modifier.weight(1f).fillMaxWidth()) {
            AndroidView(
                factory = { mapView },
                modifier = Modifier.fillMaxSize().semantics {
                    contentDescription = "Map. Pan and zoom so the area to download fills the screen."
                },
            )
            // Frame: shows that everything inside is downloaded. Does not take touches.
            Box(Modifier.fillMaxSize().border(3.dp, MaterialTheme.colorScheme.primary))
            if (mapUnavailable) {
                Surface(
                    modifier = Modifier.align(Alignment.Center).padding(24.dp),
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 4.dp,
                ) {
                    Text(
                        "The map could not load. Connect to the internet to choose an area.",
                        modifier = Modifier.padding(16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
        Surface(tonalElevation = 3.dp) {
            Column(
                Modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                val (text, isError) = when {
                    box == null -> "Loading map…" to false
                    crosses -> "Move the map away from the 180° line" to true
                    tooLarge -> "Too large — zoom in" to true
                    else -> OfflineEstimate.formatApprox(est!!.bytes) to false
                }
                Text(
                    text,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { contentDescription = "Estimated size: $text" },
                )
                Text(
                    "The visible map area is downloaded, zoom 4–14.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.filterNot { c -> c.isISOControl() }.take(80); nameEdited = true; startError = null },
                    label = { Text("Name") },
                    singleLine = true,
                    isError = !nameOk,
                    supportingText = if (!nameOk) ({ Text("Enter a name") }) else null,
                    modifier = Modifier.fillMaxWidth(),
                )
                startError?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Button(
                    enabled = canDownload,
                    onClick = {
                        // Read the box again: the map may have resized (keyboard) since the last idle.
                        val b = mapRef[0]?.let(::visibleBox)
                        if (b == null || b.crossesAntimeridian || b.estimate?.tooLarge != false) {
                            startError = "Zoom in a little and try again."
                            if (b != null) box = b
                        } else if (vm.downloadArea(name, b.west, b.south, b.east, b.north)) {
                            onBack()
                        } else {
                            startError = "Could not start. Another download may be running: pause or cancel it first."
                        }
                    },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) { Text("Download") }
            }
        }
    }
}
