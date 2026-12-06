package com.moaningfrog.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.moaningfrog.ui.PondLight
import com.moaningfrog.ui.Sun
import com.moaningfrog.update.AppUpdater
import com.moaningfrog.update.UpdateState

/**
 * Update status from GitHub. On the menu ([showIdle] false) it only appears when there's an
 * update; on the Credits screen it always shows the version and a "Check for updates" button.
 */
@Composable
fun UpdateCard(showIdle: Boolean = false) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val state by AppUpdater.state.collectAsStateWithLifecycle()
    // Coming back from the "Install unknown apps" settings page: continue the update.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { AppUpdater.onPermissionMaybeGranted(context) }

    val visible = when (val s = state) {
        is UpdateState.Available, is UpdateState.NeedsPermission, is UpdateState.Downloading,
        is UpdateState.Installing -> true
        is UpdateState.Failed -> showIdle || s.info != null
        else -> showIdle
    }
    if (!visible) return

    Panel {
        when (val s = state) {
            is UpdateState.Available -> {
                Text("Version ${s.info.version} is available!", style = MaterialTheme.typography.titleMedium, color = Sun)
                Text("You have ${AppUpdater.currentVersion(context)}. Your scores and settings are kept.", color = Color.White)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SoftButton("Update", onClick = { AppUpdater.install(context, s.info) }, modifier = Modifier.weight(1f))
                    TextButton(onClick = { runCatching { uriHandler.openUri(s.info.pageUrl) } }) { Text("What's new", color = Color.White) }
                }
            }
            is UpdateState.NeedsPermission -> {
                Text("Allow Moaning Frog to install its update", style = MaterialTheme.typography.titleMedium, color = Sun)
                Text("Android needs your OK once: turn on \"Allow from this source\" on the next screen, then come back.", color = Color.White)
                SoftButton("Open settings", onClick = { runCatching { context.startActivity(AppUpdater.permissionSettingsIntent(context)) } })
            }
            is UpdateState.Downloading -> {
                Text("Downloading version ${s.info.version}…", style = MaterialTheme.typography.titleMedium, color = Color.White)
                LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth(), color = Sun)
            }
            is UpdateState.Installing -> {
                Text("Installing version ${s.info.version}…", style = MaterialTheme.typography.titleMedium, color = Color.White)
                Text("Tap Update when Android asks. The game restarts by itself.", color = PondLight)
            }
            is UpdateState.Failed -> {
                Text(s.message, color = Sun)
                SoftButton("Try again", onClick = {
                    if (s.info != null) AppUpdater.install(context, s.info) else AppUpdater.checkNow(context)
                })
            }
            UpdateState.Checking -> Text("Checking for updates…", color = Color.White)
            UpdateState.UpToDate -> VersionRow("You have the latest version (${AppUpdater.currentVersion(context)}).")
            UpdateState.Idle -> VersionRow("Version ${AppUpdater.currentVersion(context)}")
        }
    }
}

@Composable
private fun VersionRow(text: String) {
    val context = LocalContext.current
    Text(text, color = Color.White)
    SoftButton("Check for updates", onClick = { AppUpdater.checkNow(context) })
}
