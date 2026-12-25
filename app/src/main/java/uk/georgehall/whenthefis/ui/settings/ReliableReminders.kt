package uk.georgehall.whenthefis.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material.icons.rounded.QuestionMark
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.data.remote.userMessage
import uk.georgehall.whenthefis.data.repo.AccountRepository
import uk.georgehall.whenthefis.push.HealthCheck
import uk.georgehall.whenthefis.push.PushHealth
import uk.georgehall.whenthefis.push.PushTokens
import uk.georgehall.whenthefis.ui.components.AuroraCard
import uk.georgehall.whenthefis.ui.components.GhostPillButton
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.DoneColour
import uk.georgehall.whenthefis.ui.theme.OnStrong
import javax.inject.Inject

@HiltViewModel
class ReliableRemindersViewModel @Inject constructor(
    private val health: PushHealth,
    private val account: AccountRepository,
    private val tokens: PushTokens,
    private val store: SessionStore,
) : ViewModel() {
    val checks = MutableStateFlow<List<HealthCheck>>(emptyList())
    val testResult = MutableStateFlow<String?>(null)
    val testing = MutableStateFlow(false)

    fun refresh() = viewModelScope.launch { checks.value = health.checks() }
    fun open(id: String) = health.open(id)

    /**
     * Registers this phone again and asks the server to push a test to it. The answer says which side is at
     * fault: no push configured on the server, the server sent it but nothing arrived (the phone held it back),
     * or it arrived.
     */
    fun test() = viewModelScope.launch {
        testing.value = true
        testResult.value = null
        val token = tokens.fetch()
        if (token == null) { testResult.value = "This phone couldn't get a push token from Google. Check Google Play services is up to date, then try again."; testing.value = false; return@launch }
        val dev = account.registerDevice(token).getOrElse { testResult.value = "Couldn't register this phone: ${it.userMessage}"; testing.value = false; return@launch }
        account.testDevice(dev.id)
            .onSuccess { r ->
                testResult.value = when {
                    !r.pushConfigured -> "The server isn't set up to send push yet (its Firebase key is missing). That's a server fix, not this phone."
                    r.status == "sent" -> "Sent. If nothing appears within a minute, this phone is holding it back: work through the list above."
                    else -> "The server says: ${r.status ?: "queued"}. If nothing appears within a minute, check the list above."
                }
            }
            .onFailure { testResult.value = "Test failed: ${it.userMessage}" }
        store.lastDeviceRegisterAt = System.currentTimeMillis()
        testing.value = false
    }
}

/** A checklist of everything on this phone that can stop reminders, with a button to fix each one. */
@Composable
fun ReliableReminders(vm: ReliableRemindersViewModel = hiltViewModel()) {
    val checks by vm.checks.collectAsStateWithLifecycle()
    val result by vm.testResult.collectAsStateWithLifecycle()
    val testing by vm.testing.collectAsStateWithLifecycle()
    // Back from a settings page? Check again, so ticks appear as soon as something is fixed.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { vm.refresh() }
    var expanded by remember { mutableStateOf(false) }
    val problems = checks.count { it.ok == false }

    AuroraCard(Modifier.fillMaxWidth().padding(top = 10.dp)) {
        Column(Modifier.animateContentSize(spring(stiffness = 400f)).padding(16.dp)) {
            Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Reliable reminders", style = MaterialTheme.typography.titleSmall, color = Aurora.Ink)
                    Text(
                        when { checks.isEmpty() -> "Checking…"; problems == 0 -> "All set on this phone"; problems == 1 -> "1 thing could stop reminders"; else -> "$problems things could stop reminders" },
                        style = MaterialTheme.typography.bodySmall, color = if (problems > 0) Aurora.Violet else Aurora.Muted,
                    )
                }
                TextButton({ expanded = !expanded }) { Text(if (expanded) "Hide" else "Check") }
            }
            AnimatedVisibility(expanded || problems > 0) {
                Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    checks.forEach { c -> CheckRow(c) { vm.open(c.id) } }
                    GhostPillButton(if (testing) "Sending…" else "Send a test to this phone", vm::test, Modifier.fillMaxWidth())
                    result?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Aurora.Body) }
                }
            }
        }
    }
}

@Composable
private fun CheckRow(c: HealthCheck, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.Top) {
        val (bg, icon) = when (c.ok) { true -> DoneColour to Icons.Rounded.Check; false -> Aurora.Violet to Icons.Rounded.PriorityHigh; null -> Aurora.Muted to Icons.Rounded.QuestionMark }
        Box(Modifier.padding(top = 2.dp).size(22.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = OnStrong, modifier = Modifier.size(14.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(c.title, style = MaterialTheme.typography.bodyMedium, color = Aurora.Ink)
            if (c.ok != true) Text(c.body, style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        }
        if (c.ok != true && c.action != null) TextButton(onFix) { Text(if (c.ok == null) "Open" else c.action) }
    }
}
