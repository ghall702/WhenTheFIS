package uk.georgehall.whenthefis.ui.notifications

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.remote.NotificationDto
import uk.georgehall.whenthefis.data.remote.userMessage
import uk.georgehall.whenthefis.data.repo.AccountRepository
import uk.georgehall.whenthefis.ui.components.AuroraCard
import uk.georgehall.whenthefis.ui.components.EmptyState
import uk.georgehall.whenthefis.ui.theme.Aurora
import java.time.OffsetDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import javax.inject.Inject

data class InboxUi(val items: List<NotificationDto> = emptyList(), val unread: Int = 0, val loading: Boolean = true, val error: String? = null)

@HiltViewModel
class NotificationsViewModel @Inject constructor(private val account: AccountRepository) : ViewModel() {
    private val _ui = MutableStateFlow(InboxUi())
    val ui = _ui.asStateFlow()

    init { load() }

    fun load() = viewModelScope.launch {
        _ui.update { it.copy(loading = true) }
        account.notifications()
            .onSuccess { p -> _ui.value = InboxUi(p.items.filter { it.type != "test" }, p.unread, false) }
            .onFailure { e -> _ui.update { it.copy(loading = false, error = e.userMessage) } }
    }

    fun markAll() = viewModelScope.launch {
        account.markRead(all = true).onSuccess { n -> _ui.update { u -> u.copy(unread = n, items = u.items.map { it.copy(readAt = it.readAt ?: "now") }) } }
    }

    fun open(n: NotificationDto) {
        if (n.readAt != null) return
        _ui.update { u -> u.copy(unread = (u.unread - 1).coerceAtLeast(0), items = u.items.map { if (it.id == n.id) it.copy(readAt = "now") else it }) }
        viewModelScope.launch { account.markRead(listOf(n.id)) }
    }
}

@Composable
fun NotificationsScreen(onBack: () -> Unit, onOpen: (taskId: String, date: String?) -> Unit, vm: NotificationsViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    Scaffold(
        containerColor = Aurora.Canvas,
        topBar = {
            TopAppBar(
                title = { Text("Notifications", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = { if (ui.unread > 0) TextButton(vm::markAll) { Icon(Icons.Rounded.DoneAll, null); Spacer(Modifier.width(4.dp)); Text("Mark all read") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Aurora.Canvas),
            )
        },
    ) { pad ->
        PullToRefreshBox(ui.loading, onRefresh = { vm.load() }, modifier = Modifier.padding(pad).fillMaxSize()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!ui.loading && ui.items.isEmpty()) item { EmptyState("🔔", "All quiet", ui.error ?: "Reminders, briefings and hand-overs will show up here.") }
                items(ui.items, key = { it.id }) { n ->
                    AuroraCard(Modifier.fillMaxWidth(), onClick = {
                        vm.open(n)
                        n.taskId?.let { onOpen(it, n.dueDate) }
                    }, colour = if (n.readAt == null) Aurora.Card else Aurora.CanvasSoft) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
                            Box(Modifier.size(36.dp).clip(CircleShape).background(Aurora.VioletWash), contentAlignment = Alignment.Center) {
                                Icon(
                                    when (n.type) {
                                        "snooze" -> Icons.Rounded.Snooze; "summary" -> Icons.Rounded.WbSunny; "evening" -> Icons.Rounded.NightsStay
                                        "activity" -> Icons.Rounded.SwapHoriz; else -> Icons.Rounded.Alarm
                                    }, null, tint = Aurora.Violet, modifier = Modifier.size(20.dp),
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(n.title, style = MaterialTheme.typography.titleSmall, color = Aurora.Ink)
                                if (n.body.isNotBlank()) Text(n.body, style = MaterialTheme.typography.bodyMedium, color = Aurora.Body)
                                Text(when_(n.createdAt), style = MaterialTheme.typography.labelSmall, color = Aurora.Muted, modifier = Modifier.padding(top = 4.dp))
                            }
                            if (n.readAt == null) Box(Modifier.padding(top = 6.dp).size(8.dp).clip(CircleShape).background(Aurora.Pink))
                        }
                    }
                }
            }
        }
    }
}

private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
private fun when_(iso: String?): String = runCatching {
    val t = OffsetDateTime.parse(iso).atZoneSameInstant(UkTime.ZONE)
    "${UkTime.relative(t.toLocalDate())} · ${t.format(TIME)}"
}.getOrDefault("")
