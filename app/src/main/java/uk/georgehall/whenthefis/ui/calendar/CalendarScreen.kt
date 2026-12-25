package uk.georgehall.whenthefis.ui.calendar

import androidx.compose.animation.animateColorAsState
import uk.georgehall.whenthefis.ui.theme.motionItem
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Today
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.data.repo.SlotActions
import uk.georgehall.whenthefis.domain.Person
import uk.georgehall.whenthefis.domain.PersonFilter
import uk.georgehall.whenthefis.domain.Slot
import uk.georgehall.whenthefis.ui.LocalSnackbar
import uk.georgehall.whenthefis.ui.components.EmptyState
import uk.georgehall.whenthefis.ui.components.HandOverSheet
import uk.georgehall.whenthefis.ui.components.SelectPill
import uk.georgehall.whenthefis.ui.components.SlotActionsSheet
import uk.georgehall.whenthefis.ui.components.TaskCard
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.colourFor
import java.time.LocalDate
import javax.inject.Inject

private const val DAYS_BACK = 30L
private const val DAYS_AHEAD = 120L

data class CalendarUi(
    val selected: LocalDate = UkTime.today(),
    val filter: PersonFilter = PersonFilter.Me,
    val days: Map<String, List<Slot>> = emptyMap(),
    val people: List<Person> = emptyList(),
    val meId: String? = null,
    val refreshing: Boolean = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class CalendarViewModel @Inject constructor(
    private val hub: HubRepository,
    private val actions: SlotActions,
    store: SessionStore,
) : ViewModel() {
    private val selected = MutableStateFlow(UkTime.today())
    private val filter = MutableStateFlow<PersonFilter>(PersonFilter.Me)
    private val window = MutableStateFlow(windowFor(UkTime.today()))
    private val refreshing = MutableStateFlow(false)
    private val fetched = mutableSetOf<String>()

    val ui: StateFlow<CalendarUi> = combine(
        selected, filter, window.flatMapLatest { (f, t) -> hub.observeRange(f.toString(), t.toString()) },
        hub.observePeople(), combine(refreshing, store.session) { r, s -> r to s?.profileId },
    ) { sel, f, days, people, (r, me) ->
        CalendarUi(sel, f, days.mapValues { (_, v) -> v.filter { f.matches(it, me) } }, people, me, r)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), CalendarUi())

    init { load(UkTime.today(), force = true) }

    private fun windowFor(d: LocalDate) = UkTime.startOfWeek(d).minusWeeks(1) to UkTime.startOfWeek(d).plusWeeks(5).minusDays(1)

    fun select(d: LocalDate) { selected.value = d; load(d) }
    fun setFilter(f: PersonFilter) { filter.value = f }

    fun load(d: LocalDate = selected.value, force: Boolean = false) {
        val (from, to) = windowFor(d)
        window.value = from to to
        val key = from.toString()
        if (!force && key in fetched) return
        fetched += key
        viewModelScope.launch {
            refreshing.value = true
            hub.refreshRange(from.toString(), to.toString()).onFailure { fetched -= key }
            refreshing.value = false
        }
    }

    fun toggle(s: Slot, doneBy: uk.georgehall.whenthefis.domain.Person? = null) = viewModelScope.launch { actions.toggle(s, doneBy) }
    fun snooze(s: Slot, m: Int) = viewModelScope.launch { actions.snooze(s, m) }
    fun handOver(s: Slot, to: String, until: String?, perm: Boolean) = viewModelScope.launch {
        actions.handOver(s.taskId, to, s.dueDate, until, perm, UkTime.todayIso()); load(force = true)
    }
}

@Composable
fun CalendarScreen(onOpenTask: (Slot) -> Unit, onAdd: (String) -> Unit, vm: CalendarViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val today = UkTime.today()
    // Kitchen display: asks "Who did this?" before ticking either/person tasks.
    val tick = uk.georgehall.whenthefis.ui.components.rememberTickGate(vm::toggle)
    val start = today.minusDays(DAYS_BACK)
    val dates = remember(today) { (0..DAYS_BACK + DAYS_AHEAD).map { start.plusDays(it) } }
    val stripState = rememberLazyListState(initialFirstVisibleItemIndex = (DAYS_BACK - 2).toInt())
    val scope = rememberCoroutineScope()
    var actionFor by remember { mutableStateOf<Slot?>(null) }
    var handOverFor by remember { mutableStateOf<Slot?>(null) }
    @Suppress("UNUSED_VARIABLE") val snackbar = LocalSnackbar.current

    val dayItems = ui.days[ui.selected.toString()].orEmpty()

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.statusBarsPadding().padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Calendar", style = MaterialTheme.typography.headlineSmall)
                    Text(UkTime.monthYear(ui.selected), style = MaterialTheme.typography.bodyMedium, color = Aurora.Muted)
                }
                IconButton(onClick = {
                    vm.select(today)
                    scope.launch { stripState.animateScrollToItem((DAYS_BACK - 2).toInt()) }
                }) { Icon(Icons.Rounded.Today, "Jump to today", tint = Aurora.Violet) }
            }
            Spacer(Modifier.height(10.dp))
            LazyRow(state = stripState, contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(dates, key = { it.toString() }) { d ->
                    DayCell(d, d == ui.selected, d == today, ui.days[d.toString()].orEmpty()) { vm.select(d) }
                }
            }
            LaunchedEffect(stripState.firstVisibleItemIndex) {
                // Prefetch the weeks being scrolled into view.
                dates.getOrNull(stripState.firstVisibleItemIndex + 3)?.let { vm.load(it) }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectPill("Me", ui.filter == PersonFilter.Me, { vm.setFilter(PersonFilter.Me) })
                SelectPill("Household", ui.filter == PersonFilter.Shared, { vm.setFilter(PersonFilter.Shared) })
                SelectPill("Everyone", ui.filter == PersonFilter.Everyone, { vm.setFilter(PersonFilter.Everyone) })
            }
            PullToRefreshBox(ui.refreshing, onRefresh = { vm.load(force = true) }, modifier = Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 100.dp)) {
                    item {
                        Text(
                            UkTime.longDate(ui.selected) + dayItems.filter { !it.isGoodStuff }.let { c -> if (c.isNotEmpty()) " · ${c.count { it.completed }}/${c.size}" else "" },
                            style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                        )
                    }
                    if (dayItems.isEmpty()) item { EmptyState("🗓️", "Nothing on", "No responsibilities due on this day.") }
                    items(dayItems, key = { it.key }) { s ->
                        TaskCard(
                            s, onToggle = tick, onOpen = onOpenTask,
                            onSwipeLeft = if (!s.completed && !ui.selected.isBefore(today)) ({ actionFor = it }) else null,
                            modifier = motionItem().padding(horizontal = 16.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
        FloatingActionButton(
            onClick = { onAdd(ui.selected.toString()) }, containerColor = Aurora.Violet, contentColor = Aurora.OnAccent, shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        ) { Icon(Icons.Rounded.Add, "Add on this day") }
    }

    actionFor?.let { s -> SlotActionsSheet(s, { actionFor = null }, { m -> vm.snooze(s, m); actionFor = null }, { handOverFor = s; actionFor = null }) }
    handOverFor?.let { s -> HandOverSheet(s.title, ui.people, s.ownerId, s.dueDate, { handOverFor = null }) { to, until, perm -> vm.handOver(s, to, until, perm); handOverFor = null } }
}

@Composable
private fun DayCell(d: LocalDate, selected: Boolean, isToday: Boolean, items: List<Slot>, onClick: () -> Unit) {
    val bg by animateColorAsState(if (selected) Aurora.Violet else Aurora.Card, label = "bg")
    val fg = if (selected) Aurora.OnAccent else Aurora.Ink
    Column(
        Modifier.width(54.dp).clip(RoundedCornerShape(18.dp)).background(bg)
            .then(if (!selected) Modifier.border(1.dp, if (isToday) Aurora.VioletLight else Aurora.Border, RoundedCornerShape(18.dp)) else Modifier)
            .clickable(onClick = onClick).padding(vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(UkTime.dayName(d), style = MaterialTheme.typography.labelMedium, color = if (selected) Aurora.OnAccent.copy(alpha = .85f) else Aurora.Muted)
        Text("${d.dayOfMonth}", style = MaterialTheme.typography.titleLarge, color = fg)
        Spacer(Modifier.height(4.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.height(6.dp)) {
            items.take(4).forEach { s ->
                Box(Modifier.size(6.dp).clip(CircleShape).background(
                    if (selected) Aurora.OnAccent.copy(alpha = if (s.completed) .5f else 1f)
                    else colourFor(s.categoryColour ?: s.ownerColour).copy(alpha = if (s.completed) .35f else 1f),
                ))
            }
        }
    }
}
