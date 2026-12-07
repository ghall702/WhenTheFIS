package uk.georgehall.whenthefis.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.domain.Person
import uk.georgehall.whenthefis.domain.Slot
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.colourFor
import javax.inject.Inject

/** Who the tick is for, decided before anything is sent. */
sealed interface TickDecision {
    /** Untick, or ordinary phone use: send without completed_by (the server records the signed-in account). */
    data object Plain : TickDecision
    /** A "both" occurrence on the kitchen display: that person's own box, so they did it. */
    data class For(val person: Person) : TickDecision
    /** "either" / "person" on the kitchen display: ask "Who did this?" first. */
    data object Ask : TickDecision
}

/** The kitchen-display tick rules, kept pure so they can be tested. */
fun decideTick(slot: Slot, kiosk: Boolean): TickDecision = when {
    slot.completed -> TickDecision.Plain
    !kiosk -> TickDecision.Plain
    slot.assigneeType == "both" && slot.ownerId != null -> TickDecision.For(Person(slot.ownerId, slot.owner.orEmpty(), slot.ownerColour.orEmpty()))
    else -> TickDecision.Ask
}

@HiltViewModel
class TickGateViewModel @Inject constructor(store: SessionStore, hub: HubRepository) : ViewModel() {
    val kiosk: StateFlow<Boolean> = store.kiosk
    val people: StateFlow<List<Person>> = hub.observePeople().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
}

/**
 * Wraps a screen's tick handler. On the shared kitchen account (or with "Shared kitchen display" on), ticking
 * an "either" or "person" task first asks "Who did this?"; nothing changes until someone is picked, and Cancel
 * leaves the task untouched. Unticking never asks.
 */
@Composable
fun rememberTickGate(onTick: (Slot, Person?) -> Unit): (Slot) -> Unit {
    val vm: TickGateViewModel = hiltViewModel()
    val kiosk by vm.kiosk.collectAsStateWithLifecycle()
    val people by vm.people.collectAsStateWithLifecycle()
    val latest by rememberUpdatedState(onTick)
    var asking by remember { mutableStateOf<Slot?>(null) }

    asking?.let { slot ->
        WhoDidThisSheet(slot, people, onPick = { p -> asking = null; latest(slot, p) }, onCancel = { asking = null })
    }
    // kiosk / people are State-backed delegates, so the lambda always sees their current values.
    return remember {
        { s: Slot ->
            when (val d = decideTick(s, kiosk)) {
                TickDecision.Plain -> latest(s, null)
                is TickDecision.For -> latest(s, d.person)
                // No household list cached yet: fall back to a plain tick rather than block the screen.
                TickDecision.Ask -> if (people.isEmpty()) latest(s, null) else asking = s
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WhoDidThisSheet(slot: Slot, people: List<Person>, onPick: (Person) -> Unit, onCancel: () -> Unit) {
    val haptics = rememberHaptics()
    ModalBottomSheet(onDismissRequest = onCancel, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Aurora.Card) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text("Who did this?", style = MaterialTheme.typography.headlineSmall, color = Aurora.Ink)
            Text(slot.title, style = MaterialTheme.typography.bodyLarge, color = Aurora.Muted, maxLines = 2)
            Spacer(Modifier.padding(top = 14.dp))
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                people.forEach { p ->
                    val c = colourFor(p.colour)
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 72.dp).clip(RoundedCornerShape(20.dp))
                            .background(c.copy(alpha = .08f)).border(1.5.dp, c.copy(alpha = .35f), RoundedCornerShape(20.dp))
                            .clickable(role = Role.Button, onClickLabel = "${p.name} did it") { haptics.complete(); onPick(p) }
                            .padding(horizontal = 18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(p.name, p.colour, size = 44)
                        Spacer(Modifier.width(16.dp))
                        Text(p.name, style = MaterialTheme.typography.titleLarge, color = Aurora.Ink)
                    }
                }
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(20.dp)).border(1.dp, Aurora.Border, RoundedCornerShape(20.dp))
                        .clickable(role = Role.Button, onClick = onCancel),
                    horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
                ) { Text("Cancel", style = MaterialTheme.typography.titleMedium, color = Aurora.Muted) }
            }
        }
    }
}
