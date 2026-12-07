package uk.georgehall.whenthefis.ui.kitchen

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.remote.userMessage
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.data.repo.SlotActions
import uk.georgehall.whenthefis.domain.Slot
import java.time.LocalDate
import java.time.ZonedDateTime
import javax.inject.Inject

/** Text/card scale steps: smaller fits more jobs per column, bigger reads from across the room. */
enum class KitchenSize(val label: String, val scale: Float) {
    XS("XS", 0.72f), S("S", 0.86f), M("M", 1f), L("L", 1.25f), XL("XL", 1.6f), XXL("XXL", 2f);
}

data class KitchenPrefs(
    val size: KitchenSize = KitchenSize.M,
    val showDone: Boolean = true,
    val showOverdue: Boolean = true,
    val keepAwake: Boolean = true,
)

data class KitchenColumn(
    val id: String,
    val name: String,
    val colour: String,
    val overdue: List<Slot>,
    val today: List<Slot>,
    val done: Int,
    val total: Int,
)

data class KitchenUi(
    val date: LocalDate = UkTime.today(),
    val now: ZonedDateTime = UkTime.now(),
    val columns: List<KitchenColumn> = emptyList(),
    val done: Int = 0,
    val total: Int = 0,
    val prefs: KitchenPrefs = KitchenPrefs(),
    val refreshing: Boolean = false,
    val error: String? = null,
    val pending: Int = 0,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class KitchenViewModel @Inject constructor(
    private val hub: HubRepository,
    private val actions: SlotActions,
    private val store: SessionStore,
) : ViewModel() {
    private val clock = MutableStateFlow(UkTime.now())
    private val prefs = MutableStateFlow(
        KitchenPrefs(
            size = KitchenSize.entries.getOrElse(store.kitchenSize) { KitchenSize.M },
            showDone = store.kitchenShowDone,
            showOverdue = store.kitchenShowOverdue,
            keepAwake = store.kitchenKeepAwake,
        ),
    )
    private val status = MutableStateFlow<Pair<Boolean, String?>>(false to null)

    private val date = clock.map { it.toLocalDate() }.distinctUntilChanged()
    private val board = date.flatMapLatest { hub.observeBoard(it.toString()) }

    val ui: StateFlow<KitchenUi> = combine(
        combine(date, clock, board) { d, c, b -> Triple(d, c, b) },
        hub.observePeople(), hub.observeCategories(), prefs, combine(status, hub.observePendingCount()) { s, p -> s to p },
    ) { (d, c, b), people, categories, p, (st, pending) ->
        // Like the web kitchen page: private categories never go on the shared screen.
        val hidden = categories.filter { it.isPrivate }.map { it.id }.toSet()
        fun visible(s: Slot) = s.categoryId == null || s.categoryId !in hidden
        val today = b.today.filter(::visible)
        val overdue = b.overdue.filter { visible(it) && !it.completed }
        val cols = people.map { Triple(it.id, it.name, it.colour) } + Triple("shared", "Shared", "slate")
        KitchenUi(
            date = d, now = c,
            columns = cols.map { (id, name, colour) ->
                val mine = today.filter { it.column == id }
                KitchenColumn(
                    id, name, colour,
                    overdue = if (p.showOverdue) overdue.filter { it.column == id } else emptyList(),
                    today = mine.filter { !it.completed } + if (p.showDone) mine.filter { it.completed } else emptyList(),
                    // Counts use every job, even when done ones are hidden.
                    done = mine.count { it.completed }, total = mine.size,
                )
            },
            done = today.count { it.completed }, total = today.size,
            prefs = p, refreshing = st.first, error = st.second, pending = pending,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), KitchenUi(prefs = prefs.value))

    init {
        refresh()
        viewModelScope.launch {
            // Clock for the header (and to roll over to the new day at midnight).
            while (true) { delay(15_000); clock.value = UkTime.now() }
        }
        viewModelScope.launch {
            // A wall display should stay current without anyone touching it.
            while (true) { delay(5 * 60_000); refresh(quiet = true) }
        }
    }

    fun refresh(quiet: Boolean = false) {
        viewModelScope.launch {
            if (!quiet) status.update { true to it.second }
            val r = hub.bootstrap(UkTime.todayIso())
            status.value = false to r.exceptionOrNull()?.let { if (quiet) null else it.userMessage }
        }
    }

    fun toggle(slot: Slot, doneBy: uk.georgehall.whenthefis.domain.Person? = null) { viewModelScope.launch { actions.toggle(slot, doneBy) } }
    fun clearError() = status.update { it.first to null }

    fun setSize(s: KitchenSize) { store.kitchenSize = s.ordinal; prefs.update { it.copy(size = s) } }
    fun setShowDone(v: Boolean) { store.kitchenShowDone = v; prefs.update { it.copy(showDone = v) } }
    fun setShowOverdue(v: Boolean) { store.kitchenShowOverdue = v; prefs.update { it.copy(showOverdue = v) } }
    fun setKeepAwake(v: Boolean) { store.kitchenKeepAwake = v; prefs.update { it.copy(keepAwake = v) } }
}
