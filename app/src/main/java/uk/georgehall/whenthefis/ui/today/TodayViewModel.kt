package uk.georgehall.whenthefis.ui.today

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.remote.userMessage
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.data.repo.SlotActions
import uk.georgehall.whenthefis.domain.Board
import uk.georgehall.whenthefis.domain.Person
import uk.georgehall.whenthefis.domain.PersonFilter
import uk.georgehall.whenthefis.domain.Slot
import uk.georgehall.whenthefis.domain.filtered
import java.time.LocalDate
import javax.inject.Inject

data class TodayUi(
    val date: LocalDate = UkTime.today(),
    val filter: PersonFilter = PersonFilter.Me,
    val board: Board = Board(UkTime.todayIso()),
    val people: List<Person> = emptyList(),
    val meId: String? = null,
    val meName: String = "",
    val unread: Int = 0,
    val pending: Int = 0,
    val refreshing: Boolean = false,
    val loadedOnce: Boolean = false,
)

sealed interface UiEvent {
    data class Message(val text: String, val undo: Slot? = null) : UiEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class TodayViewModel @Inject constructor(
    private val hub: HubRepository,
    private val actions: SlotActions,
    private val store: SessionStore,
) : ViewModel() {
    private val date = MutableStateFlow(UkTime.today())
    // The shared kitchen account has no tasks of its own, so it starts on everyone's.
    private val filter = MutableStateFlow<PersonFilter>(if (store.isKiosk) PersonFilter.Everyone else PersonFilter.Me)
    private val status = MutableStateFlow(false to false) // refreshing, loadedOnce

    private val events = Channel<UiEvent>(Channel.BUFFERED)
    val uiEvents = events.receiveAsFlow()

    private val board = date.flatMapLatest { hub.observeBoard(it.toString()) }

    val ui: StateFlow<TodayUi> = combine(
        combine(date, filter, board) { d, f, b -> Triple(d, f, b) },
        hub.observePeople(), hub.observeUnread(), hub.observePendingCount(), combine(status, store.session) { s, se -> s to se },
    ) { (d, f, b), people, unread, pending, (st, session) ->
        TodayUi(
            date = d, filter = f, board = b.filtered(f, session?.profileId), people = people,
            meId = session?.profileId, meName = people.firstOrNull { it.id == session?.profileId }?.name ?: session?.displayName.orEmpty(),
            unread = unread, pending = pending, refreshing = st.first, loadedOnce = st.second || b.today.isNotEmpty() || b.overdue.isNotEmpty(),
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TodayUi())

    init { refresh(full = true) }

    fun refresh(full: Boolean = false) {
        viewModelScope.launch {
            status.update { true to it.second }
            val d = date.value.toString()
            val r = if (full || d == UkTime.todayIso()) hub.bootstrap(d) else hub.refreshBoard(d)
            status.value = false to true
            r.onFailure { e -> if (!(e as? uk.georgehall.whenthefis.data.remote.ApiException)?.isOffline.orFalse()) events.send(UiEvent.Message(e.userMessage)) }
        }
    }

    fun setFilter(f: PersonFilter) { filter.value = f }

    fun shiftDay(days: Long) { setDate(date.value.plusDays(days)) }
    fun setDate(d: LocalDate) {
        date.value = d
        viewModelScope.launch { hub.refreshBoard(d.toString()) }
    }

    fun toggle(slot: Slot, doneBy: Person? = null) {
        viewModelScope.launch {
            actions.toggle(slot, doneBy)
            if (!slot.completed) events.send(UiEvent.Message("Done · ${slot.title}", undo = slot.copy(completed = true)))
        }
    }

    fun snooze(slot: Slot, minutes: Int) {
        viewModelScope.launch {
            val ok = actions.snooze(slot, minutes)
            val label = if (minutes < 60) "${minutes}m" else "${minutes / 60}h"
            events.send(UiEvent.Message(if (ok) "Snoozed $label · ${slot.title}" else "Snooze queued; will send when you're back online"))
        }
    }

    fun handOver(slot: Slot, toId: String, until: String?, permanent: Boolean) {
        viewModelScope.launch {
            val r = actions.handOver(slot.taskId, toId, slot.dueDate, until, permanent, date.value.toString())
            val name = ui.value.people.firstOrNull { it.id == toId }?.name ?: "them"
            events.send(UiEvent.Message(r.fold({ "Handed over to $name" }, { it.userMessage })))
        }
    }
}

private fun Boolean?.orFalse() = this ?: false
