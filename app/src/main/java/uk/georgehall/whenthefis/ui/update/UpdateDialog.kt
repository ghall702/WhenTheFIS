package uk.georgehall.whenthefis.ui.update

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import uk.georgehall.whenthefis.update.AppUpdater
import uk.georgehall.whenthefis.update.UpdateManifest
import uk.georgehall.whenthefis.update.UpdateState
import uk.georgehall.whenthefis.ui.theme.Aurora

/** App-wide prompt for a new APK: offer, download progress, permission step, install, errors. */
@Composable
fun UpdateDialog(
    state: UpdateState,
    updater: AppUpdater,
    onInstall: (UpdateManifest) -> Unit,
    onLater: (UpdateManifest) -> Unit,
) {
    val ctx = LocalContext.current
    // "Hide" on the progress dialog only hides it for this stage; the download carries on.
    var hiddenStage by remember { mutableStateOf<String?>(null) }
    val stage = state::class.simpleName
    if (!updater.shouldPrompt(state) || hiddenStage == stage) return

    val from = updater.currentVersionName
    when (state) {
        is UpdateState.Available -> {
            val m = state.manifest
            AlertDialog(
                onDismissRequest = { if (!state.required) onLater(m) },
                icon = { Icon(Icons.Rounded.SystemUpdate, null, tint = Aurora.Violet) },
                title = { Text(if (state.required) "Update needed" else "Update available") },
                text = {
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                        Text("Version $from → ${m.versionName}" + (m.sizeBytes?.let { " · ${it / 1_000_000} MB" } ?: ""), style = MaterialTheme.typography.titleSmall, color = Aurora.Ink)
                        if (state.required) {
                            Spacer(Modifier.height(6.dp))
                            Text("This version is too old to keep working with the server.", color = Aurora.Muted)
                        }
                        m.notes?.takeIf { it.isNotBlank() }?.let {
                            Spacer(Modifier.height(10.dp))
                            Text(it.trim(), style = MaterialTheme.typography.bodyMedium, color = Aurora.Body)
                        }
                        Spacer(Modifier.height(10.dp))
                        Text("Your tasks and sign-in are kept.", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
                    }
                },
                confirmButton = { TextButton(onClick = { onInstall(m) }) { Text("Update now") } },
                dismissButton = if (state.required) null else ({ TextButton(onClick = { onLater(m) }) { Text("Later") } }),
            )
        }
        is UpdateState.Downloading -> AlertDialog(
            onDismissRequest = {},
            icon = { Icon(Icons.Rounded.SystemUpdate, null, tint = Aurora.Violet) },
            title = { Text("Downloading ${state.manifest.versionName}") },
            text = {
                Column {
                    val p = state.progress
                    if (p != null) LinearProgressIndicator(progress = { p }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = Aurora.Violet, trackColor = Aurora.VioletWash)
                    else LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = Aurora.Violet, trackColor = Aurora.VioletWash)
                    Spacer(Modifier.height(8.dp))
                    Text(p?.let { "${(it * 100).toInt()}%" } ?: "Starting…", color = Aurora.Muted)
                }
            },
            confirmButton = { TextButton(onClick = { hiddenStage = stage }) { Text("Hide") } },
        )
        is UpdateState.NeedsPermission -> AlertDialog(
            onDismissRequest = { onLater(state.manifest) },
            icon = { Icon(Icons.Rounded.SystemUpdate, null, tint = Aurora.Violet) },
            title = { Text("One-time permission") },
            text = {
                Text("To update itself, the app needs Android's \"Install unknown apps\" permission. Turn on \"Allow from this source\", then come back and the update carries on.")
            },
            confirmButton = { TextButton(onClick = { ctx.startActivity(updater.permissionIntent()) }) { Text("Open settings") } },
            dismissButton = { TextButton(onClick = { onLater(state.manifest) }) { Text("Later") } },
        )
        is UpdateState.Installing -> AlertDialog(
            onDismissRequest = { hiddenStage = stage },
            icon = { Icon(Icons.Rounded.SystemUpdate, null, tint = Aurora.Violet) },
            title = { Text("Installing ${state.manifest.versionName}") },
            text = { Text("Android may ask you to confirm. The app restarts when it's done.") },
            confirmButton = { TextButton(onClick = { hiddenStage = stage }) { Text("OK") } },
        )
        is UpdateState.Failed -> {
            val m = state.manifest ?: return
            AlertDialog(
                onDismissRequest = { onLater(m) },
                title = { Text("Update didn't finish") },
                text = { Text(state.message) },
                confirmButton = { TextButton(onClick = { onInstall(m) }) { Text("Try again") } },
                dismissButton = { TextButton(onClick = { onLater(m) }) { Text("Later") } },
            )
        }
        else -> Unit
    }
}
