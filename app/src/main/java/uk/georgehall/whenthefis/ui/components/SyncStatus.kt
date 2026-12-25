package uk.georgehall.whenthefis.ui.components

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.sync.LiveSync
import uk.georgehall.whenthefis.sync.SyncHealth
import java.time.Instant
import java.time.LocalDateTime
import javax.inject.Inject

/** "Updated 14:32", or "Reconnecting… showing the list from 14:32" when the list may be out of date. */
fun syncStatusText(h: SyncHealth, lastSync: Long?, now: Long = System.currentTimeMillis()): String? {
    val last = listOfNotNull(h.lastSuccessAt, lastSync).maxOrNull() ?: return if (h.failures > 0 || !h.online) "Reconnecting…" else null
    val t = LocalDateTime.ofInstant(Instant.ofEpochMilli(last), UkTime.ZONE)
    val hhmm = "%02d:%02d".format(t.hour, t.minute)
    val label = if (t.toLocalDate() == UkTime.today()) hhmm else "${UkTime.shortDate(t.toLocalDate())} $hhmm"
    return if (h.copy(lastSuccessAt = last).isStale(now)) "Reconnecting… showing the list from $label" else "Updated $label"
}

@HiltViewModel
class SyncStatusViewModel @Inject constructor(live: LiveSync, hub: HubRepository) : ViewModel() {
    private val tick = flow { while (true) { emit(System.currentTimeMillis()); delay(15_000) } }
    val text = combine(live.health, hub.observeLastSync(), tick) { h, last, now -> syncStatusText(h, last, now) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
}

/** Small, discreet freshness line for the kitchen display and Today. No dialog, no button: it clears itself. */
@Composable
fun SyncStatusLine(style: TextStyle, colour: Color, modifier: Modifier = Modifier, vm: SyncStatusViewModel = hiltViewModel()) {
    val text by vm.text.collectAsStateWithLifecycle()
    text?.let { Text(it, style = style, color = if (it.startsWith("Reconnecting")) Color(0xFFC2410C) else colour, maxLines = 1, modifier = modifier) }
}
