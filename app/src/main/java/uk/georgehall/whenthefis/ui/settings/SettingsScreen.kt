package uk.georgehall.whenthefis.ui.settings

import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import android.provider.Settings
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.rounded.Kitchen
import androidx.compose.material.icons.rounded.Slideshow
import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uk.georgehall.whenthefis.BuildConfig
import uk.georgehall.whenthefis.ui.LocalSnackbar
import uk.georgehall.whenthefis.ui.auth.fieldColours
import uk.georgehall.whenthefis.ui.components.AuroraCard
import uk.georgehall.whenthefis.ui.components.Avatar
import uk.georgehall.whenthefis.ui.components.Chip
import uk.georgehall.whenthefis.ui.components.GhostPillButton
import uk.georgehall.whenthefis.ui.components.PillButton
import uk.georgehall.whenthefis.ui.components.SectionHeader
import uk.georgehall.whenthefis.ui.components.SelectPill
import uk.georgehall.whenthefis.ui.components.TimePick
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.PALETTE
import uk.georgehall.whenthefis.ui.theme.colourFor

@Composable
fun SettingsScreen(onLogout: () -> Unit, onKitchen: () -> Unit = {}, onSlideshow: () -> Unit = {}, vm: SettingsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val snackbar = LocalSnackbar.current
    var editName by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    var serverEdit by remember { mutableStateOf(false) }
    var osAllowed by remember {
        mutableStateOf(Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { osAllowed = it }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LaunchedEffect(Unit) { if (!osAllowed && Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }

    val p = ui.profile
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).statusBarsPadding().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(12.dp))
        Text("Settings", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(12.dp))

        AuroraCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(p?.displayName ?: "?", p?.colour, 48)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(p?.displayName ?: "…", style = MaterialTheme.typography.titleLarge)
                            if (ui.isAdmin) { Spacer(Modifier.width(8.dp)); Chip("Admin", fg = Aurora.Violet) }
                        }
                        p?.email?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Aurora.Muted) }
                    }
                    IconButton({ editName = true }) { Icon(Icons.Rounded.Edit, "Change name") }
                }
                Spacer(Modifier.height(12.dp))
                Text("Your colour", style = MaterialTheme.typography.labelLarge, color = Aurora.Muted)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PALETTE.forEach { c ->
                        Box(
                            Modifier.size(34.dp).clip(CircleShape).background(colourFor(c)).clickable { vm.setColour(c) }
                                .then(if (p?.colour == c) Modifier.border(3.dp, Aurora.Card, CircleShape).border(5.dp, colourFor(c).copy(alpha = .4f), CircleShape) else Modifier),
                            contentAlignment = Alignment.Center,
                        ) { if (p?.colour == c) Icon(Icons.Rounded.Check, c, tint = uk.georgehall.whenthefis.ui.theme.OnStrong, modifier = Modifier.size(18.dp)) }
                    }
                }
            }
        }

        SectionHeader("Appearance")
        Text("Pick a look for the whole app, the kitchen display and the widgets. You can change it any time.", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        Spacer(Modifier.height(10.dp))
        ThemePicker(ui.themeId, vm::setTheme)
        Spacer(Modifier.height(10.dp))
        AuroraCard(Modifier.fillMaxWidth()) {
            Toggle("Chime when a job is done", "A short, gentle sound when you tick something off. Quiet when the phone is on silent.", ui.chime, vm::setChime)
        }

        SectionHeader("Notifications")
        if (!osAllowed) {
            AuroraCard(Modifier.fillMaxWidth().padding(bottom = 10.dp), colour = Aurora.VioletWash, border = Aurora.VioletWash) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.NotificationsActive, null, tint = Aurora.Violet)
                    Spacer(Modifier.width(10.dp))
                    Text("Notifications are off for this app on this phone.", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    TextButton({ if (Build.VERSION.SDK_INT >= 33) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Allow") }
                }
            }
        }
        AuroraCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(vertical = 4.dp)) {
                LinkRow(
                    "Notification settings",
                    "Reminder times, quiet hours, summaries, hand-overs and devices. Opens the website.",
                    Icons.AutoMirrored.Rounded.OpenInNew, busy = ui.openingNotificationSettings,
                ) { vm.openNotificationSettings { url -> openInCustomTab(ctx, url) } }
                Divider()
                LinkRow("Sounds and pop-ups on this phone", "Android settings for Reminders, Summaries and Hand-overs", Icons.Rounded.Tune) {
                    ctx.startActivity(
                        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }
            }
        }

        AuroraCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
            Toggle(
                "Always show what's next",
                "Keeps the next job pinned on the lock screen" + (if (Build.VERSION.SDK_INT >= 36) " and in the Now Bar" else "") + ", with a Done button. Silent, and it updates as jobs are ticked.",
                ui.nowBarPinned, vm::setNowBarPinned,
            )
        }
        NowBarCard(ui.liveUpdates, vm::setLiveUpdates)
        ReliableReminders()

        SectionHeader("Kitchen display")
        Text("A full-screen board with a column for each person and one for the household. Great on a tablet on the wall.", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        Spacer(Modifier.height(8.dp))
        GhostPillButton("Open kitchen display", onKitchen, Modifier.fillMaxWidth(), icon = Icons.Rounded.Kitchen)
        androidx.compose.foundation.layout.Spacer(Modifier.height(8.dp))
        GhostPillButton("Slideshow photos", onSlideshow, Modifier.fillMaxWidth(), icon = Icons.Rounded.Slideshow)
        Spacer(Modifier.height(10.dp))
        AuroraCard(Modifier.fillMaxWidth()) {
            Toggle(
                "Shared kitchen display",
                if (ui.kioskAccount) "On for this shared account: ticking asks \"Who did this?\""
                else "Ask \"Who did this?\" when ticking, for a tablet the whole household uses",
                ui.kioskAccount || ui.kioskOverride,
                { if (!ui.kioskAccount) vm.setKioskOverride(it) },
            )
        }

        SectionHeader("Home-screen widgets")
        Text("Add as many as you like and resize them. Tap a widget's filter chip to switch person, and ↻ to refresh.", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "My tasks" to uk.georgehall.whenthefis.widget.TodayWidgetReceiver::class.java,
                "Everyone" to uk.georgehall.whenthefis.widget.EveryoneWidgetReceiver::class.java,
                "Household" to uk.georgehall.whenthefis.widget.SharedWidgetReceiver::class.java,
                "Coming up" to uk.georgehall.whenthefis.widget.UpcomingWidgetReceiver::class.java,
            ).forEach { (label, cls) ->
                SelectPill("+ $label", false, {
                    val m = android.appwidget.AppWidgetManager.getInstance(ctx)
                    if (m.isRequestPinAppWidgetSupported) m.requestPinAppWidget(android.content.ComponentName(ctx, cls), null, null)
                    else android.widget.Toast.makeText(ctx, "Long-press your home screen, then choose Widgets", android.widget.Toast.LENGTH_LONG).show()
                })
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("“My tasks” and “Coming up” start with", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectPill("My tasks", ui.widgetPerson == "me", { vm.setWidgetPerson("me") })
            SelectPill("Household", ui.widgetPerson == "shared", { vm.setWidgetPerson("shared") })
            SelectPill("Everyone", ui.widgetPerson == "all", { vm.setWidgetPerson("all") })
        }
        Spacer(Modifier.height(10.dp))
        Text("Widget text size (tap “Aa” on a widget to change just that one)", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        Spacer(Modifier.height(6.dp))
        @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class) androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            uk.georgehall.whenthefis.widget.TEXT_SIZE_NAMES.forEachIndexed { i, label ->
                SelectPill(label, ui.widgetTextSize == i, { vm.setWidgetTextSize(i) })
            }
        }

        SectionHeader("Devices", ui.devices.size)
        if (ui.pushAvailable && ui.devices.none { it.id == ui.thisDeviceId }) {
            GhostPillButton("Register this phone for push", vm::registerThisDevice, Modifier.fillMaxWidth().padding(bottom = 8.dp), icon = Icons.Rounded.PhoneAndroid)
        }
        if (!ui.pushAvailable) Text("Push isn't built into this copy of the app (no Firebase config).", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        ui.devices.forEach { d ->
            AuroraCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                Column(Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.PhoneAndroid, null, tint = if (d.enabled) Aurora.Violet else Aurora.Muted)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(d.deviceName ?: "Android device", style = MaterialTheme.typography.titleSmall)
                                if (d.id == ui.thisDeviceId) { Spacer(Modifier.width(6.dp)); Chip("This phone", fg = Aurora.Violet) }
                            }
                            Text(
                                listOfNotNull(d.osVersion, d.appVersion?.let { "app $it" }, if (!d.enabled) "disabled" else null, if (!d.remindersEnabled) "sync only" else null).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall, color = Aurora.Muted,
                            )
                            d.lastError?.takeIf { d.failureCount > 0 || !d.enabled }?.let { Text(it.take(120), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, maxLines = 2) }
                        }
                        IconButton({ vm.remove(d) }) { Icon(Icons.Rounded.Delete, "Remove device", tint = Aurora.Muted) }
                    }
                    TextButton({ vm.test(d) }) { Text("Send test notification") }
                }
            }
        }

        SectionHeader("App updates")
        val update by vm.updater.state.collectAsStateWithLifecycle()
        AuroraCard(Modifier.fillMaxWidth()) {
            Column {
                Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Version ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleSmall)
                        Text(
                            when (val u = update) {
                                uk.georgehall.whenthefis.update.UpdateState.Checking -> "Checking…"
                                uk.georgehall.whenthefis.update.UpdateState.UpToDate -> "You're up to date"
                                is uk.georgehall.whenthefis.update.UpdateState.Available -> "Version ${u.manifest.versionName} is available"
                                is uk.georgehall.whenthefis.update.UpdateState.Downloading -> "Downloading ${u.manifest.versionName}…" + (u.progress?.let { " ${(it * 100).toInt()}%" } ?: "")
                                is uk.georgehall.whenthefis.update.UpdateState.NeedsPermission -> "Needs \"Install unknown apps\" permission"
                                is uk.georgehall.whenthefis.update.UpdateState.Installing -> "Installing ${u.manifest.versionName}…"
                                is uk.georgehall.whenthefis.update.UpdateState.Failed -> u.message
                                else -> "Updates download from GitHub"
                            },
                            style = MaterialTheme.typography.bodySmall, color = Aurora.Muted,
                        )
                    }
                    val available = (update as? uk.georgehall.whenthefis.update.UpdateState.Available)?.manifest
                        ?: (update as? uk.georgehall.whenthefis.update.UpdateState.Failed)?.manifest
                        ?: (update as? uk.georgehall.whenthefis.update.UpdateState.NeedsPermission)?.manifest
                    if (available != null) PillButton("Update", { vm.installUpdate(available) })
                    else GhostPillButton("Check", vm::checkForUpdate)
                }
                Divider()
                Toggle("Check automatically", "Look for a new version every day and tell me", ui.autoUpdateCheck, vm::setAutoUpdateCheck)
                Divider()
                Toggle("Download on Wi-Fi", "Have the update ready so installing is instant", ui.autoUpdateDownload, vm::setAutoUpdateDownload)
            }
        }

        SectionHeader("App")
        AuroraCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodyMedium)
                Text("Server: ${ui.baseUrl}", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted, modifier = Modifier.clickable { serverEdit = true })
                Text("Dates follow UK time (Europe/London).", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
            }
        }
        Spacer(Modifier.height(16.dp))
        GhostPillButton("Sign out", { confirmLogout = true }, Modifier.fillMaxWidth(), colour = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(40.dp))
    }

    if (editName) {
        var name by remember { mutableStateOf(p?.displayName.orEmpty()) }
        AlertDialog(
            onDismissRequest = { editName = false },
            title = { Text("Your name") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColours()) },
            confirmButton = { TextButton({ if (name.isNotBlank()) vm.setName(name); editName = false }) { Text("Save") } },
            dismissButton = { TextButton({ editName = false }) { Text("Cancel") } },
        )
    }
    if (serverEdit) {
        var url by remember { mutableStateOf(ui.baseUrl) }
        AlertDialog(
            onDismissRequest = { serverEdit = false },
            title = { Text("API server") },
            text = { OutlinedTextField(url, { url = it }, singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColours()) },
            confirmButton = { TextButton({ vm.setBaseUrl(url); serverEdit = false }) { Text("Save") } },
            dismissButton = { TextButton({ vm.setBaseUrl(BuildConfig.DEFAULT_BASE_URL); serverEdit = false }) { Text("Reset") } },
        )
    }
    if (confirmLogout) AlertDialog(
        onDismissRequest = { confirmLogout = false },
        title = { Text("Sign out?") },
        text = { Text("This phone will stop getting reminders until you sign in again.") },
        confirmButton = { TextButton({ confirmLogout = false; onLogout() }) { Text("Sign out", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirmLogout = false }) { Text("Cancel") } },
    )
}

@Composable
private fun Divider() = HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = Aurora.Border.copy(alpha = .6f))

@Composable
private fun Toggle(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        }
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = Aurora.Violet))
    }
}

@Composable
private fun LinkRow(title: String, sub: String, icon: androidx.compose.ui.graphics.vector.ImageVector, busy: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(enabled = !busy, onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        }
        Spacer(Modifier.width(12.dp))
        if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = Aurora.Violet)
        else Icon(icon, null, tint = Aurora.Violet)
    }
}

/** Opens [url] in a Chrome Custom Tab in the app's colours, or the browser if no Custom Tabs provider exists. */
private fun openInCustomTab(ctx: android.content.Context, url: String) {
    val uri = android.net.Uri.parse(url)
    runCatching {
        androidx.browser.customtabs.CustomTabsIntent.Builder()
            .setDefaultColorSchemeParams(
                androidx.browser.customtabs.CustomTabColorSchemeParams.Builder().setToolbarColor(0xFF7C3AED.toInt()).build(),
            )
            .setShowTitle(true)
            .build().launchUrl(ctx, uri)
    }.onFailure {
        runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}


/**
 * Now Bar (Android 16 Live Updates): our own switch, plus whether Android currently allows this app, with a
 * button straight to the system page where it's turned on. Re-checked whenever you come back to the screen.
 */
@Composable
private fun NowBarCard(on: Boolean, onChange: (Boolean) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var allowed by remember { mutableStateOf(nowBarAllowed(ctx)) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(owner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME) allowed = nowBarAllowed(ctx) }
        owner.lifecycle.addObserver(obs); onDispose { owner.lifecycle.removeObserver(obs) }
    }
    AuroraCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Column {
            if (Build.VERSION.SDK_INT < 36) {
                Column(Modifier.padding(16.dp)) {
                    Text("Now Bar", style = MaterialTheme.typography.titleSmall)
                    Text("Needs Android 16 (One UI 8 on Samsung). This phone gets the pinned lock-screen card instead.", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
                }
                return@Column
            }
            Toggle("Show in the Now Bar", "What's next, and reminders due soon, as a Live Update with a countdown and a Done button.", on, onChange)
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 14.dp)) {
                Text(
                    when (allowed) { true -> "✓ This phone lets the app into the Now Bar."; false -> "Not allowed into the Now Bar yet: it shows as a normal pinned notification instead."; null -> "" },
                    style = MaterialTheme.typography.bodySmall, color = if (allowed == false) Color(0xFFC2410C) else Aurora.Muted,
                )
                if (Build.MANUFACTURER.equals("samsung", ignoreCase = true)) {
                    // One UI 8 only promotes Live Updates from apps on Samsung's own list, unless this developer
                    // option is on. No app can switch it on itself.
                    Text(
                        "Samsung only lets a few approved apps into the Now Bar. To let When The F Is in:\n" +
                            "1. Settings › About phone › Software information: tap Build number 7 times to unlock Developer options.\n" +
                            "2. Settings › Developer options: turn on “Live notifications for all apps”.\n" +
                            "3. Come back here. The line above should then say Android allows it.",
                        style = MaterialTheme.typography.bodySmall, color = Aurora.Ink, modifier = Modifier.padding(top = 6.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    GhostPillButton("Open Developer options", { openDeveloperOptions(ctx) }, Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                }
                Spacer(Modifier.height(8.dp))
                GhostPillButton("Open notification settings", { openNowBarSettings(ctx) }, Modifier.fillMaxWidth())
            }
        }
    }
}

private fun nowBarAllowed(ctx: android.content.Context): Boolean? =
    if (Build.VERSION.SDK_INT < 36) null
    else runCatching { ctx.getSystemService(android.app.NotificationManager::class.java).canPostPromotedNotifications() }.getOrNull()

/** Android 16's per-app Live Updates page; falls back to the app's notification settings. */
private fun openNowBarSettings(ctx: android.content.Context) {
    val pkg = ctx.packageName
    val tries = buildList {
        if (Build.VERSION.SDK_INT >= 36) add(Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg))
        add(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, pkg))
    }
    for (i in tries) if (runCatching { ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
}

/** Developer options (where Samsung's "Live notifications for all apps" lives); About phone if it's still locked. */
private fun openDeveloperOptions(ctx: android.content.Context) {
    for (a in listOf(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, Settings.ACTION_DEVICE_INFO_SETTINGS, Settings.ACTION_SETTINGS)) {
        if (runCatching { ctx.startActivity(Intent(a).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
}
