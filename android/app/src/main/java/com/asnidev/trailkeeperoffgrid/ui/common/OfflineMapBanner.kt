package com.asnidev.trailkeeperoffgrid.ui.common

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.asnidev.trailkeeperoffgrid.data.OfflineMaps
import kotlinx.coroutines.launch

/** In-memory only: the banner comes back at the next app start. */
private object OfflineBannerState {
    var dismissed by mutableStateOf(false)
}

// Amber pairs, contrast above 7:1 for the text in both themes.
private val LightBg = Color(0xFFFFE08A)
private val LightFg = Color(0xFF3A2A00)
private val DarkBg = Color(0xFF4D3C00)
private val DarkFg = Color(0xFFFFE9B0)

/**
 * A warning banner shown while no offline map region is complete. It
 * checks again each time the screen resumes, so a finished download in
 * Settings makes it go. It shows nothing until the first check is done.
 */
@Composable
fun OfflineMapBanner(onDownload: () -> Unit, modifier: Modifier = Modifier) {
    val context: Context = LocalContext.current
    val scope = rememberCoroutineScope()
    var missing by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        scope.launch { missing = runCatching { OfflineMaps.downloaded(context).none { it.complete } }.getOrDefault(false) }
    }
    if (!missing || OfflineBannerState.dismissed) return

    val dark = isSystemInDarkTheme()
    val bg = if (dark) DarkBg else LightBg
    val fg = if (dark) DarkFg else LightFg
    Surface(color = bg, contentColor = fg, modifier = modifier.fillMaxWidth()) {
        Row(
            Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Outlined.CloudOff, contentDescription = null, modifier = Modifier.padding(top = 2.dp).size(24.dp))
            androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
                Text(
                    "No offline map yet. Download one so the map works with no signal.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                TextButton(onClick = onDownload, modifier = Modifier.offset(x = (-12).dp), colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = fg)) {
                    Text("Download")
                }
            }
            IconButton(onClick = { OfflineBannerState.dismissed = true }) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss")
            }
        }
    }
}
