package com.asnidev.trailkeeperoffgrid.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.Card
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.TextButton
import com.asnidev.trailkeeperoffgrid.data.OfflineEstimate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.asnidev.trailkeeperoffgrid.data.OfflineMaps
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private const val MAX_REGION_HITS = 100

/**
 * Every country, grouped by continent, reachable from Settings → Offline
 * maps. Top: "Choose area on map" (see [AreaPickerScreen]). A country with
 * regions opens its own list ([CountryRegionsScreen]); search finds
 * countries and region leaves. Both sub-screens are state in this
 * composable, so Back returns here with the list scroll position kept.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineMapsScreen(vm: SettingsViewModel, onBack: () -> Unit) {
    val countries by vm.countries.collectAsState()
    val quickPresets by vm.quickPresets.collectAsState()
    val downloaded by vm.downloadedRegions.collectAsState()
    val downloads by vm.downloads.collectAsState()
    var query by rememberSaveable { mutableStateOf("") }
    var openCountryId by rememberSaveable { mutableStateOf<String?>(null) }
    var pickingArea by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf(emptyList<String>()) }
    val listState = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsState()
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }

    if (pickingArea) {
        AreaPickerScreen(vm = vm, onBack = { pickingArea = false })
        return
    }
    val openCountry = openCountryId?.let { id -> countries.firstOrNull { it.id == id } }
    if (openCountry != null) {
        CountryRegionsScreen(vm = vm, country = openCountry, onBack = { openCountryId = null })
        return
    }

    // countries is already continent-then-name sorted; groupBy keeps that order.
    // Optional quick presets whose id duplicates a real country are dropped.
    val grouped = remember(countries, quickPresets, query) {
        val countryIds = countries.map { it.id }.toSet()
        val quick = quickPresets.filter { it.id !in countryIds }
        val all = quick.map { it.copy(continent = "Quick") } + countries
        val filtered = all.filter { matchesQuery(it.name, query) }
        filtered.groupBy { it.continent.ifBlank { "Other" } }
            .toList()
            .sortedBy { (continent, _) -> if (continent == "Quick") 0 else 1 }
    }
    // Names of all saved or paused regions, and ids of running downloads.
    val hasMapIds = remember(countries, quickPresets, downloaded, downloads) {
        val names = downloaded.mapTo(HashSet()) { it.name }
        val running = downloads.filter { it.value.running }.keys
        val ids = HashSet<String>()
        for (c in quickPresets + countries) {
            if (c.name in names || c.id in running || c.allLeaves().any { it.name in names || it.id in running }) {
                ids += c.id
            }
        }
        ids
    }
    val searching = query.isNotBlank()
    val regionHits = remember(countries, query) {
        if (normalizeForSearch(query).trim().length < 2) emptyList()
        else countries.filter { it.regions.isNotEmpty() }
            .flatMap { it.allLeaves() }
            .filter { matchesQuery(it.name, query) }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                TopAppBar(
                    title = { Text("Offline maps") },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                )
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search countries and regions") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            state = listState,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        ) {
            item(key = "pick_area") {
                Card(
                    onClick = { pickingArea = true },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp),
                ) {
                    Row(
                        Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Filled.Map, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                            Text("Choose area on map", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Pan and zoom, then download what you see.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    }
                }
            }
            // Custom areas and resumed regions have no row in the lists below,
            // so show their running download here.
            val extra = downloads.filter { (k, d) ->
                d.running && (k.startsWith("area:") || k.startsWith("region:"))
            }
            extra.forEach { (key, d) ->
                item(key = "active_$key") {
                    val title = if (key.startsWith("area:")) key.removePrefix("area:")
                    else downloaded.firstOrNull { it.id == d.regionId }?.name ?: "Map area"
                    Column(Modifier.padding(top = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium)
                        ActiveDownload(d, onPause = { vm.pauseDownload(key) }, onCancel = { vm.cancelDownload(key) })
                    }
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                }
            }
            if (grouped.isEmpty() && regionHits.isEmpty()) {
                item {
                    Text(
                        "Nothing matches \"$query\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            }
            grouped.forEach { (continent, list) ->
                val isOpen = continent in expanded
                val savedCount = list.count { it.id in hasMapIds }
                item(key = "header_$continent") {
                    ContinentHeader(
                        name = continent,
                        count = list.size,
                        saved = savedCount,
                        expanded = isOpen || searching,
                        onToggle = {
                            if (!searching) expanded = if (isOpen) expanded - continent else expanded + continent
                        },
                    )
                }
                val shown = visibleInContinent(list, isOpen, searching) { it.id in hasMapIds }
                items(shown, key = { it.id }) { p ->
                    PresetRow(vm, p, downloaded, downloads, onOpen = { openCountryId = p.id })
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                }
            }
            if (regionHits.isNotEmpty()) {
                item(key = "header_regions") {
                    Text(
                        "Regions",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(top = 16.dp, bottom = 4.dp),
                    )
                }
                items(regionHits.take(MAX_REGION_HITS), key = { "hit_" + it.id }) { p ->
                    PresetRow(vm, p, downloaded, downloads, onOpen = null)
                    HorizontalDivider(Modifier.padding(vertical = 6.dp))
                }
                if (regionHits.size > MAX_REGION_HITS) {
                    item {
                        Text(
                            "Showing ${MAX_REGION_HITS} of ${regionHits.size} regions. Type more to narrow the search.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            item { Spacer(Modifier.padding(bottom = 16.dp)) }
        }
    }
}

@Composable
private fun ContinentHeader(name: String, count: Int, saved: Int, expanded: Boolean, onToggle: () -> Unit) {
    val angle by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    val countries = if (count == 1) "1 country" else "$count countries"
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(top = 8.dp)
            .clickable(
                onClickLabel = if (expanded) "Hide countries" else "Show countries",
                role = Role.Button,
                onClick = onToggle,
            )
            .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Text(
                if (saved > 0) "$countries · $saved saved" else countries,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.rotate(angle),
        )
    }
}

@Composable
private fun PresetRow(
    vm: SettingsViewModel,
    p: OfflineMaps.Preset,
    downloaded: List<OfflineMaps.DownloadedRegion>,
    downloads: Map<String, RegionDownloadUi>,
    onOpen: (() -> Unit)?,
    title: String = p.name,
) {
    val incomplete = downloaded.firstOrNull { it.name == p.name && !it.complete }
    val queue by vm.queue.collectAsState()
    val hasRegions = p.regions.isNotEmpty()
    val savedCount = if (hasRegions) {
        val done = downloaded.filter { it.complete }.map { it.name }.toSet()
        p.allLeaves().count { it.name in done }
    } else 0
    val q = queue
    val queueText = if (hasRegions && q != null && q.countryId == p.id) "Downloading region ${q.index} of ${q.count}" else null
    RegionRow(
        preset = p,
        title = title,
        onOpen = onOpen,
        downloading = downloads[p.id],
        saved = downloaded.firstOrNull { it.name == p.name && it.complete },
        paused = incomplete,
        onDownload = { vm.downloadPreset(p) },
        onPause = { vm.pauseDownload(p.id) },
        onResume = { incomplete?.let(vm::resumeRegion) },
        onCancel = { vm.cancelDownload(p.id) },
        onDelete = { incomplete?.let { vm.deleteRegion(it.id, it.name) } },
        savedCount = savedCount,
        queueText = queueText,
    )
}

/** The "Download all" card at the top of a country screen. */
@Composable
private fun DownloadAllCard(
    vm: SettingsViewModel,
    country: OfflineMaps.Preset,
    downloaded: List<OfflineMaps.DownloadedRegion>,
    downloads: Map<String, RegionDownloadUi>,
) {
    val queue by vm.queue.collectAsState()
    val remaining = remember(country, downloaded) { vm.remainingLeaves(country) }
    val total = remember(country) { country.allLeaves().size }
    val saved = total - remaining.size
    val estimate = remember(country, downloaded) {
        if (remaining.isEmpty()) 0L else OfflineEstimate.estimateUnion(remaining).bytes
    }
    var confirm by remember(country.id) { mutableStateOf(false) }
    var free by remember { mutableLongStateOf(0L) }
    val q = queue
    val ownQueue = q != null && q.countryId == country.id
    val busy = (q != null && !ownQueue) || downloads.values.any { it.running }

    if (confirm) {
        val enough = estimate <= free
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Download all regions of ${country.name}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "About ${OfflineEstimate.formatSize(estimate)}. Free space: ${OfflineEstimate.formatSize(free)}. " +
                            "The regions download one after another. Keep the app open until it finishes.",
                    )
                    if (!enough) {
                        Text("Not enough free space.", color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = enough,
                    onClick = { confirm = false; vm.downloadAll(country) },
                ) { Text("Download all") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Not now") } },
        )
    }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                q != null && ownQueue -> {
                    Text(
                        "Region ${q.index} of ${q.count} · ${shortRegionName(country.name, q.currentName)}",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    LinearProgressIndicator(
                        progress = { (q.index - 1).toFloat() / q.count.coerceAtLeast(1) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (q.stopping) {
                        Text(
                            "Stops after this region. Tap Download all later to continue.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        TextButton(onClick = { vm.stopQueue() }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Stop after this region")
                        }
                    }
                }
                remaining.isEmpty() -> Text(
                    "All regions saved",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
                else -> {
                    Text(
                        "Download all ${remaining.size} regions" + if (saved > 0) " · $saved already saved" else "",
                        style = MaterialTheme.typography.titleSmall,
                    )
                    Text(
                        OfflineEstimate.formatApprox(estimate),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        enabled = !busy,
                        onClick = { free = vm.freeBytes(); confirm = true },
                        modifier = Modifier.heightIn(min = 48.dp),
                    ) { Text(if (busy) "Another download is running" else "Download all") }
                }
            }
        }
    }
}

/** The regions of one large country; rows show the name without the "Country – " prefix. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CountryRegionsScreen(vm: SettingsViewModel, country: OfflineMaps.Preset, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    val downloaded by vm.downloadedRegions.collectAsState()
    val downloads by vm.downloads.collectAsState()
    var query by rememberSaveable(country.id) { mutableStateOf("") }
    val snackbar = remember { SnackbarHostState() }
    val message by vm.message.collectAsState()
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it)
            vm.clearMessage()
        }
    }
    val leaves = remember(country) { country.allLeaves() }
    val shown = remember(leaves, query) {
        leaves.filter { matchesQuery(shortRegionName(country.name, it.name), query) }
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            Column {
                TopAppBar(
                    title = { Text(country.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                )
                if (leaves.size > 12) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search regions") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                }
            }
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        ) {
            if (shown.isEmpty()) {
                item {
                    Text(
                        "No regions match \"$query\".",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                }
            }
            item(key = "download_all") {
                DownloadAllCard(vm, country, downloaded, downloads)
                Spacer(Modifier.padding(bottom = 8.dp))
            }
            items(shown, key = { it.id }) { p ->
                PresetRow(vm, p, downloaded, downloads, onOpen = null, title = shortRegionName(country.name, p.name))
                HorizontalDivider(Modifier.padding(vertical = 6.dp))
            }
            item { Spacer(Modifier.padding(bottom = 16.dp)) }
        }
    }
}
