package com.asnidev.trailkeeperoffgrid.ui.common

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.asnidev.trailkeeperoffgrid.BuildConfig
import com.asnidev.trailkeeperoffgrid.data.WhatsNewPrefs
import kotlinx.coroutines.launch

private val GREETING =
    listOf(
        "Hello, everyone,",
        "This started as my personal project, built specifically to help me build and " +
            "maintain trails where there is poor or no network coverage. It is still a work " +
            "in progress and is being tested in real-world scenarios, but I hope you will " +
            "find it a helpful tool that keeps trails alive all over the world.",
        "See you on the trails,\nAndris",
    )

private class WhatsNewContent(val changelog: String?)

/** Null when nothing is to be shown. A fresh install gets the greeting only. */
private fun contentFor(context: Context): WhatsNewContent? {
    val current = BuildConfig.VERSION_CODE
    val seen = WhatsNewPrefs.lastSeen()
    if (seen >= current) return null
    val info = runCatching { context.packageManager.getPackageInfo(context.packageName, 0) }.getOrNull()
    val fresh = seen == WhatsNewPrefs.NONE && info != null && info.firstInstallTime == info.lastUpdateTime
    if (fresh) return WhatsNewContent(null)
    val text =
        runCatching {
            context.assets.open("whatsnew/changelog.txt").bufferedReader().use { it.readText().trim() }
        }.getOrNull()?.takeIf { it.isNotEmpty() }
    return WhatsNewContent(text)
}

/** The welcome note after the splash; with the changelog after an update. */
@Composable
fun WhatsNewDialog() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val content = remember { contentFor(context) }
    var open by rememberSaveable { mutableStateOf(content != null) }
    if (!open || content == null) return
    val close = {
        open = false
        scope.launch { WhatsNewPrefs.setLastSeen(BuildConfig.VERSION_CODE) }
        Unit
    }
    AlertDialog(
        onDismissRequest = close,
        title = { Text("Trailkeeper Offgrid") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                GREETING.forEachIndexed { i, p ->
                    if (i > 0) Spacer(Modifier.height(12.dp))
                    Text(p, style = MaterialTheme.typography.bodyMedium)
                }
                if (content.changelog != null) {
                    Spacer(Modifier.height(20.dp))
                    Text("What's new in ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.height(8.dp))
                    Text(content.changelog, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = { TextButton(onClick = close) { Text("Let's go") } },
    )
}
