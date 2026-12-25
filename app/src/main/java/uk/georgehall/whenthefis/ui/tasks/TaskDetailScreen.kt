package uk.georgehall.whenthefis.ui.tasks

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.HeartBroken
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.local.TaskEntity
import uk.georgehall.whenthefis.data.remote.TaskDto
import uk.georgehall.whenthefis.data.remote.userMessage
import uk.georgehall.whenthefis.data.repo.offsets
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.data.repo.SlotActions
import uk.georgehall.whenthefis.domain.Category
import uk.georgehall.whenthefis.domain.Person
import uk.georgehall.whenthefis.domain.Slot
import uk.georgehall.whenthefis.ui.LocalSnackbar
import uk.georgehall.whenthefis.ui.components.AuroraCard
import uk.georgehall.whenthefis.ui.components.CheckCircle
import uk.georgehall.whenthefis.ui.components.Chip
import uk.georgehall.whenthefis.ui.components.GhostPillButton
import uk.georgehall.whenthefis.ui.components.HandOverSheet
import uk.georgehall.whenthefis.ui.components.SectionHeader
import uk.georgehall.whenthefis.ui.components.statusText
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.colourFor
import uk.georgehall.whenthefis.ui.theme.statusColours
import javax.inject.Inject

data class DetailUi(
    val task: TaskEntity? = null,
    val full: TaskDto? = null,
    val date: String = UkTime.todayIso(),
    val slots: List<Slot> = emptyList(),
    val people: List<Person> = emptyList(),
    val categories: List<Category> = emptyList(),
    val loading: Boolean = true,
    val gone: Boolean = false,
)

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@HiltViewModel
class TaskDetailViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val hub: HubRepository,
    private val actions: SlotActions,
    private val goodStuff: uk.georgehall.whenthefis.data.repo.GoodStuffRepository,
) : ViewModel() {
    val id: String = checkNotNull(saved["id"])
    private val requestedDate: String? = saved["date"]
    private val full = MutableStateFlow<TaskDto?>(null)
    private val state = MutableStateFlow(true to false) // loading, gone
    private val date = MutableStateFlow(requestedDate ?: UkTime.todayIso())
    private val events = Channel<String>(Channel.BUFFERED)
    val messages = events.receiveAsFlow()

    val ui = combine(
        hub.observeTask(id), full, combine(date, state) { d, s -> d to s },
        hub.observePeople(), hub.observeCategories(),
    ) { t, f, (d, s), p, c -> DetailUi(t, f, d, emptyList(), p, c, s.first, s.second) }
        .combine(date.flatMapLatest { hub.observeBoard(it) }) { u, board ->
            u.copy(slots = (board.today + board.overdue + board.upcoming).filter { it.taskId == id && it.dueDate == u.date }.distinctBy { it.key })
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), DetailUi())

    init { load() }

    fun load() = viewModelScope.launch {
        hub.task(id).onSuccess { t ->
            full.value = t
            if (requestedDate == null) t.nextDue?.let { date.value = it }
            // Make sure we know this occurrence's tick state.
            hub.refreshBoard(date.value)
            state.value = false to false
        }.onFailure { e ->
            state.value = false to ((e as? uk.georgehall.whenthefis.data.remote.ApiException)?.code == "not_found")
        }
    }

    fun toggle(s: Slot, doneBy: uk.georgehall.whenthefis.domain.Person? = null) = viewModelScope.launch { actions.toggle(s, doneBy) }
    fun snooze(s: Slot) = viewModelScope.launch { actions.snooze(s, 15); events.send("Snoozed 15 minutes") }
    fun handOver(to: String, until: String?, perm: Boolean) = viewModelScope.launch {
        actions.handOver(id, to, date.value, until, perm, date.value).onSuccess { events.send("Handed over"); load() }.onFailure { events.send(it.userMessage) }
    }
    fun cancelTransfer(tid: String) = viewModelScope.launch { hub.cancelTransfer(tid).onSuccess { events.send("Hand-over cancelled"); hub.bootstrap(); load() }.onFailure { events.send(it.userMessage) } }
    fun unfeature() = viewModelScope.launch {
        goodStuff.unfeature(id).onSuccess { events.send("Taken out of The Good Stuff"); hub.bootstrap(); load() }.onFailure { events.send(it.userMessage) }
    }
    fun archive(a: Boolean) = viewModelScope.launch { hub.setArchived(id, a).onSuccess { events.send(if (a) "Archived" else "Restored"); load() }.onFailure { events.send(it.userMessage) } }
    fun delete(onDone: () -> Unit) = viewModelScope.launch { hub.deleteTask(id).onSuccess { onDone() }.onFailure { events.send(it.userMessage) } }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskDetailScreen(onBack: () -> Unit, onEdit: (String) -> Unit, vm: TaskDetailViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    // Kitchen display: asks "Who did this?" before ticking either/person tasks.
    val tick = uk.georgehall.whenthefis.ui.components.rememberTickGate(vm::toggle)
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var handOver by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    val t = ui.task
    val f = ui.full
    Scaffold(
        containerColor = Aurora.Canvas,
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = {
                    if (t != null) {
                        IconButton({ onEdit(t.id) }) { Icon(Icons.Rounded.Edit, "Edit") }
                        IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More") }
                        DropdownMenu(menu, { menu = false }) {
                            DropdownMenuItem({ Text("Hand over…") }, { menu = false; handOver = true }, leadingIcon = { Icon(Icons.Rounded.SwapHoriz, null) })
                            if (t.isGoodStuff) DropdownMenuItem({ Text("Remove from The Good Stuff") }, { menu = false; vm.unfeature() }, leadingIcon = { Icon(Icons.Rounded.HeartBroken, null) })
                            DropdownMenuItem({ Text(if (t.archived) "Restore" else if (t.kind == "appointment") "Cancel (archive)" else "Archive") }, { menu = false; vm.archive(!t.archived) }, leadingIcon = { Icon(if (t.archived) Icons.Rounded.Unarchive else Icons.Rounded.Archive, null) })
                            DropdownMenuItem({ Text("Delete permanently", color = MaterialTheme.colorScheme.error) }, { menu = false; confirmDelete = true }, leadingIcon = { Icon(Icons.Rounded.Delete, null, tint = MaterialTheme.colorScheme.error) })
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Aurora.Canvas),
            )
        },
    ) { pad ->
        if (t == null) {
            Column(Modifier.padding(pad).fillMaxSize().padding(24.dp)) {
                Text(if (ui.gone) "This responsibility no longer exists." else if (ui.loading) "Loading…" else "Couldn't load this task. Check your connection.", color = Aurora.Muted)
            }
            return@Scaffold
        }
        val cat = ui.categories.firstOrNull { it.id == t.categoryId }
        val who = when (t.assigneeType) { "either" -> "Household"; "both" -> "Household (everyone ticks)"; else -> ui.people.firstOrNull { it.id == t.assigneeId }?.name ?: "Unassigned" }
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                cat?.let { Chip(it.name, it.colour) }
                Chip(t.kind.replaceFirstChar { it.uppercase() }, fg = Aurora.Violet)
                if (t.isGoodStuff) Chip("The Good Stuff", fg = Aurora.Violet)
                if (t.archived) Chip("Archived", fg = Aurora.Muted)
            }
            Spacer(Modifier.height(8.dp))
            Text(t.title, style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                listOfNotNull(t.recurrenceText, t.dueTime?.let { "at ${it.take(5)}" }, who).joinToString(" · "),
                style = MaterialTheme.typography.bodyLarge, color = Aurora.Muted,
            )

            // What reminders will actually do, in the server's words.
            t.reminderText?.takeIf { it.isNotBlank() }?.let {
                Text("🔔 $it", style = MaterialTheme.typography.bodyMedium, color = if (t.willRemind == false) Aurora.Muted else Aurora.Violet, modifier = Modifier.padding(top = 6.dp))
            }

            SectionHeader(UkTime.relative(UkTime.parse(ui.date)) + " · " + UkTime.shortDate(UkTime.parse(ui.date)))
            if (ui.slots.isEmpty()) {
                Text("Not due on this day.", color = Aurora.Muted, style = MaterialTheme.typography.bodyMedium)
            }
            ui.slots.forEach { s ->
                val sc = statusColours(s.status)
                AuroraCard(Modifier.fillMaxWidth().padding(vertical = 4.dp), colour = sc.bg.takeIf { s.completed || s.status != uk.georgehall.whenthefis.domain.SlotStatus.Todo } ?: Aurora.Card) {
                    Row(Modifier.padding(horizontal = 8.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        CheckCircle(s.completed, sc.fg, { tick(s) }, size = 34)
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (s.completed) "Done" + (s.completedBy?.let { " by $it" } ?: "") else statusText(s.status), style = MaterialTheme.typography.titleSmall, color = if (s.completed) sc.fg else Aurora.Ink)
                            s.owner?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Aurora.Muted) }
                        }
                        if (!s.completed) IconButton({ vm.snooze(s) }) { Icon(Icons.Rounded.Snooze, "Snooze 15 minutes", tint = Aurora.Violet) }
                    }
                }
            }

            if (t.steps.isNotEmpty()) {
                SectionHeader("Steps", t.steps.size)
                AuroraCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        t.steps.forEachIndexed { i, s ->
                            Row {
                                Text("${i + 1}.", style = MaterialTheme.typography.titleSmall, color = Aurora.Violet, modifier = Modifier.width(26.dp))
                                Text(s, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }
            if (!t.notes.isNullOrBlank()) {
                SectionHeader("Notes")
                AuroraCard(Modifier.fillMaxWidth()) { Text(t.notes, Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge) }
            }
            t.waitingOnId?.let { w ->
                SectionHeader("Waiting on")
                Text(ui.people.firstOrNull { it.id == w }?.name ?: "Someone", style = MaterialTheme.typography.bodyLarge, color = statusColours(uk.georgehall.whenthefis.domain.SlotStatus.Waiting).fg)
            }
            val transfers = f?.transfers.orEmpty().filter { it.untilDate >= UkTime.todayIso() }
            if (transfers.isNotEmpty()) {
                SectionHeader("Hand-overs")
                transfers.forEach { tr ->
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.weight(1f)) {
                            Text(ui.people.firstOrNull { it.id == tr.toId }?.name ?: "Someone", style = MaterialTheme.typography.titleSmall)
                            Text("${UkTime.shortDate(UkTime.parse(tr.fromDate))} – ${UkTime.shortDate(UkTime.parse(tr.untilDate))}", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
                        }
                        TextButton({ vm.cancelTransfer(tr.id) }) { Text("Cancel") }
                    }
                }
            }
            val upcoming = f?.upcomingDates.orEmpty()
            if (upcoming.isNotEmpty()) {
                SectionHeader("Coming up")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    upcoming.forEach { Chip(UkTime.relative(UkTime.parse(it)), fg = Aurora.Violet, bg = Aurora.VioletWash) }
                }
            }
            if (t.dueTime != null) {
                SectionHeader("Reminders")
                val offsets = t.offsets()
                Text(
                    when {
                        offsets == null -> "Your notification settings"
                        offsets.isEmpty() -> "No reminder"
                        else -> offsets.sorted().joinToString(" · ") { uk.georgehall.whenthefis.domain.TaskDraft.describeOffset(it) }
                    },
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            Spacer(Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostPillButton("Hand over", { handOver = true }, Modifier.weight(1f), icon = Icons.Rounded.SwapHoriz)
                GhostPillButton("Edit", { onEdit(t.id) }, Modifier.weight(1f), icon = Icons.Rounded.Edit)
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (handOver && t != null) HandOverSheet(t.title, ui.people, t.assigneeId, ui.date, { handOver = false }) { to, until, perm -> vm.handOver(to, until, perm); handOver = false }
    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("Delete permanently?") },
        text = { Text("\"${t?.title.orEmpty()}\" and all of its completion history will be removed for everyone" + (if (t?.isGoodStuff == true) ", along with its Happy memories and photos" else "") + ". This can't be undone.\n\nTo just hide it and keep the history, use " + (if (t?.kind == "appointment") "Cancel (archive)" else "Archive") + " instead.") },
        confirmButton = { TextButton({ confirmDelete = false; vm.delete(onBack) }) { Text("Delete permanently", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } },
    )
}
