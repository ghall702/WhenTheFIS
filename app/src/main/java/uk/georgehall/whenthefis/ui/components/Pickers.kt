package uk.georgehall.whenthefis.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.domain.Person
import uk.georgehall.whenthefis.domain.Slot
import uk.georgehall.whenthefis.ui.theme.Aurora
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private fun LocalDate.toPickerMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.fromPickerMillis(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

/** Date picker that works purely in calendar dates (no time-zone drift). */
@Composable
fun DatePick(initial: LocalDate?, onDismiss: () -> Unit, onPicked: (LocalDate) -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = (initial ?: UkTime.today()).toPickerMillis())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { onPicked(it.fromPickerMillis()) }; onDismiss() }) { Text("OK") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(state) }
}

@Composable
fun TimePick(initial: String?, onDismiss: () -> Unit, onClear: (() -> Unit)? = null, onPicked: (String) -> Unit) {
    val t = UkTime.parseTime(initial)
    val state = rememberTimePickerState(t?.hour ?: 9, t?.minute ?: 0, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = { onPicked("%02d:%02d".format(state.hour, state.minute)); onDismiss() }) { Text("OK") } },
        dismissButton = {
            Row {
                if (onClear != null) TextButton(onClick = { onClear(); onDismiss() }) { Text("Turn off") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
        text = { TimePicker(state) },
    )
}

/** Shown on swipe-left: quick snooze, or hand over. */
@Composable
fun SlotActionsSheet(slot: Slot, onDismiss: () -> Unit, onSnooze: (Int) -> Unit, onHandOver: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Aurora.CanvasSoft) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(slot.title, style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(14.dp))
            Text("Remind me again", style = MaterialTheme.typography.labelLarge, color = Aurora.Muted)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(15 to "15m", 60 to "1h", 180 to "3h").forEach { (m, l) ->
                    SelectPill(l, selected = m == 15, onClick = { onSnooze(m) }, leading = Icons.Rounded.Snooze)
                }
            }
            Spacer(Modifier.height(10.dp))
            ListItem(
                headlineContent = { Text("Hand over…") },
                supportingContent = { Text("Give it to someone else for a while, or for good") },
                leadingContent = { Icon(Icons.Rounded.SwapHoriz, null, tint = Aurora.Violet) },
                colors = ListItemDefaults.colors(containerColor = Aurora.CanvasSoft),
                modifier = Modifier.fillMaxWidth().let { m -> m },
                trailingContent = { TextButton(onClick = onHandOver) { Text("Choose") } },
            )
        }
    }
}

/** Hand-over: pick a person, then temporarily (until a date) or permanently. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HandOverSheet(
    title: String,
    people: List<Person>,
    excludeId: String?,
    fromDate: String,
    onDismiss: () -> Unit,
    onConfirm: (toId: String, until: String?, permanent: Boolean) -> Unit,
) {
    var to by remember { mutableStateOf<String?>(null) }
    var permanent by remember { mutableStateOf(false) }
    var until by remember { mutableStateOf(UkTime.parse(fromDate).plusDays(6)) }
    var picking by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Aurora.CanvasSoft) {
        Column(Modifier.padding(horizontal = 20.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Text("Hand over", style = MaterialTheme.typography.titleLarge)
            Text(title, style = MaterialTheme.typography.bodyMedium, color = Aurora.Muted)
            Spacer(Modifier.height(16.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                people.filter { it.id != excludeId }.forEach { p -> SelectPill(p.name, to == p.id, { to = p.id }, dot = p.colour) }
            }
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Permanently", style = MaterialTheme.typography.titleSmall)
                    Text(if (permanent) "Reassigns the responsibility" else "Temporary, then it comes back", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
                }
                Switch(permanent, { permanent = it })
            }
            if (!permanent) {
                Spacer(Modifier.height(8.dp))
                GhostPillButton("Until ${UkTime.shortDate(until)}", { picking = true }, Modifier.fillMaxWidth())
            }
            Spacer(Modifier.height(16.dp))
            PillButton("Hand over", { to?.let { onConfirm(it, if (permanent) null else until.toString(), permanent) } }, Modifier.fillMaxWidth(), enabled = to != null)
        }
    }
    if (picking) DatePick(until, { picking = false }) { until = if (it.isBefore(UkTime.parse(fromDate))) UkTime.parse(fromDate) else it }
}
