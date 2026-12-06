package uk.georgehall.whenthefis.ui.tasks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.core.SessionStore
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.remote.userMessage
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.data.repo.recurrence
import uk.georgehall.whenthefis.domain.Recurrence
import uk.georgehall.whenthefis.domain.TaskDraft
import uk.georgehall.whenthefis.ui.LocalSnackbar
import uk.georgehall.whenthefis.ui.auth.fieldColours
import uk.georgehall.whenthefis.ui.components.DatePick
import uk.georgehall.whenthefis.ui.components.PillButton
import uk.georgehall.whenthefis.ui.components.SectionHeader
import uk.georgehall.whenthefis.ui.components.SelectPill
import uk.georgehall.whenthefis.ui.components.TimePick
import uk.georgehall.whenthefis.ui.theme.Aurora
import javax.inject.Inject

@HiltViewModel
class TaskEditorViewModel @Inject constructor(
    saved: SavedStateHandle,
    private val hub: HubRepository,
    store: SessionStore,
) : ViewModel() {
    private val id: String? = saved["id"]
    val isNew = id == null
    private val _draft = MutableStateFlow(TaskDraft(startDate = saved.get<String>("date") ?: UkTime.todayIso(), assigneeId = store.current?.profileId))
    val draft = _draft.asStateFlow()
    val people = hub.observePeople().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val categories = hub.observeCategories().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val saving = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)

    init {
        if (id != null) viewModelScope.launch {
            val t = hub.observeTask(id).first() ?: hub.task(id).getOrNull()?.let { hub.observeTask(id).first() }
            if (t != null) _draft.value = TaskDraft(
                id = t.id, title = t.title, notes = t.notes.orEmpty(), categoryId = t.categoryId, assigneeType = t.assigneeType,
                assigneeId = t.assigneeId, waitingOnId = t.waitingOnId, recurrence = t.recurrence(), startDate = t.startDate,
                dueTime = t.dueTime?.take(5), endDate = t.endDate, reminderMinutes = t.reminderMinutes, kind = t.kind, steps = t.steps,
            )
        }
    }

    fun edit(f: (TaskDraft) -> TaskDraft) = _draft.update(f)

    fun save(onDone: () -> Unit) {
        if (saving.value) return
        viewModelScope.launch {
            saving.value = true; error.value = null
            hub.saveTask(_draft.value)
                .onSuccess { hub.bootstrap(); onDone() }
                .onFailure { error.value = it.userMessage }
            saving.value = false
        }
    }
}

private val KINDS = listOf("task" to "Task", "appointment" to "Appointment", "deadline" to "Deadline")
private val REPEATS = listOf("none" to "Once", "daily" to "Daily", "weekdays" to "Days of week", "weekly" to "Weekly", "fortnightly" to "Fortnightly", "monthly" to "Monthly", "annual" to "Yearly", "custom" to "Custom")
/** UK week starts on Monday; API day numbers are 0 = Sunday. */
private val WEEK = listOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 0 to "Sun")
private val REMINDERS = listOf(null to "None", 0 to "At time", 10 to "10m before", 30 to "30m before", 60 to "1h before", 120 to "2h before", 1440 to "Day before")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TaskEditorScreen(onDone: () -> Unit, vm: TaskEditorViewModel = hiltViewModel()) {
    val d by vm.draft.collectAsStateWithLifecycle()
    val people by vm.people.collectAsStateWithLifecycle()
    val categories by vm.categories.collectAsStateWithLifecycle()
    val saving by vm.saving.collectAsStateWithLifecycle()
    val error by vm.error.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    var pickStart by remember { mutableStateOf(false) }
    var pickEnd by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    LaunchedEffect(error) { error?.let { snackbar.showSnackbar(it) } }

    Scaffold(
        containerColor = Aurora.Canvas,
        topBar = {
            TopAppBar(
                title = { Text(if (vm.isNew) "New responsibility" else "Edit", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = { IconButton(onDone) { Icon(Icons.Rounded.Close, "Close") } },
                actions = { TextButton({ vm.save(onDone) }, enabled = d.isValid && !saving) { Text("Save") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Aurora.Canvas),
            )
        },
        bottomBar = {
            PillButton("Save", { vm.save(onDone) }, Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(16.dp), enabled = d.isValid, loading = saving)
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            OutlinedTextField(
                d.title, { v -> vm.edit { it.copy(title = v) } }, label = { Text("What needs doing?") }, modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp), colors = fieldColours(), textStyle = MaterialTheme.typography.titleMedium,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                KINDS.forEach { (k, l) -> SelectPill(l, d.kind == k, { vm.edit { it.copy(kind = k) } }) }
            }

            SectionHeader("Who")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectPill("One person", d.assigneeType == "person", { vm.edit { it.copy(assigneeType = "person") } })
                SelectPill("Either", d.assigneeType == "either", { vm.edit { it.copy(assigneeType = "either") } })
                SelectPill("Both", d.assigneeType == "both", { vm.edit { it.copy(assigneeType = "both") } })
            }
            AnimatedVisibility(d.assigneeType == "person") {
                FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    people.forEach { p -> SelectPill(p.name, d.assigneeId == p.id, { vm.edit { it.copy(assigneeId = p.id) } }, dot = p.colour) }
                }
            }
            Text(
                when (d.assigneeType) { "either" -> "Whoever gets to it first ticks it off."; "both" -> "Everyone gets their own tick box."; else -> "Shows on their checklist." },
                style = MaterialTheme.typography.bodySmall, color = Aurora.Muted, modifier = Modifier.padding(top = 6.dp, start = 4.dp),
            )

            SectionHeader("When")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectPill((if (d.recurrence.type == "none") "On " else "From ") + UkTime.shortDate(UkTime.parse(d.startDate)), false, { pickStart = true }, leading = Icons.Rounded.Event)
                SelectPill(d.dueTime?.let { "At $it" } ?: "Any time", d.dueTime != null, { pickTime = true }, leading = Icons.Rounded.Schedule)
                if (d.dueTime != null) SelectPill("Clear time", false, { vm.edit { it.copy(dueTime = null) } })
            }

            SectionHeader("Repeat")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                REPEATS.forEach { (k, l) ->
                    SelectPill(l, d.recurrence.type == k, {
                        vm.edit {
                            val dow = UkTime.parse(it.startDate).dayOfWeek.value % 7
                            it.copy(recurrence = it.recurrence.copy(type = k, days = if (k == "weekdays" && it.recurrence.days.isEmpty()) listOf(dow) else it.recurrence.days))
                        }
                    })
                }
            }
            AnimatedVisibility(d.recurrence.type == "weekdays") {
                Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    WEEK.forEach { (n, l) ->
                        SelectPill(l, n in d.recurrence.days, {
                            vm.edit { t -> t.copy(recurrence = t.recurrence.copy(days = if (n in t.recurrence.days) t.recurrence.days - n else t.recurrence.days + n)) }
                        })
                    }
                }
            }
            AnimatedVisibility(d.recurrence.type == "custom") {
                Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Every", style = MaterialTheme.typography.titleSmall)
                    OutlinedTextField(
                        d.recurrence.interval.toString(), { v -> v.filter(Char::isDigit).take(3).toIntOrNull()?.let { n -> vm.edit { it.copy(recurrence = it.recurrence.copy(interval = n.coerceIn(1, 365))) } } },
                        modifier = Modifier.fillMaxWidth(0.22f), singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColours(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    listOf("day", "week", "month").forEach { u -> SelectPill(u + "s", d.recurrence.unit == u, { vm.edit { it.copy(recurrence = it.recurrence.copy(unit = u)) } }) }
                }
            }
            if (d.recurrence.type != "none") {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectPill(d.endDate?.let { "Until ${UkTime.shortDate(UkTime.parse(it))}" } ?: "No end date", d.endDate != null, { pickEnd = true }, leading = Icons.Rounded.Event)
                    if (d.endDate != null) SelectPill("Clear", false, { vm.edit { it.copy(endDate = null) } })
                }
                Text(Recurrence(d.recurrence.type, d.recurrence.days, d.recurrence.interval, d.recurrence.unit).describe(), style = MaterialTheme.typography.bodySmall, color = Aurora.Violet, modifier = Modifier.padding(top = 6.dp, start = 4.dp))
            }

            AnimatedVisibility(d.dueTime != null) {
                Column {
                    SectionHeader("Reminder")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        REMINDERS.forEach { (m, l) -> SelectPill(l, d.reminderMinutes == m, { vm.edit { it.copy(reminderMinutes = m) } }) }
                    }
                }
            }

            if (categories.isNotEmpty()) {
                SectionHeader("Category")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectPill("None", d.categoryId == null, { vm.edit { it.copy(categoryId = null) } })
                    categories.forEach { c -> SelectPill(c.name, d.categoryId == c.id, { vm.edit { it.copy(categoryId = c.id) } }, dot = c.colour) }
                }
            }

            SectionHeader("Waiting on")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectPill("Nobody", d.waitingOnId == null, { vm.edit { it.copy(waitingOnId = null) } })
                people.forEach { p -> SelectPill(p.name, d.waitingOnId == p.id, { vm.edit { it.copy(waitingOnId = p.id) } }, dot = p.colour) }
            }

            SectionHeader("Steps", d.steps.size.takeIf { it > 0 })
            d.steps.forEachIndexed { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 6.dp)) {
                    OutlinedTextField(
                        s, { v -> vm.edit { it.copy(steps = it.steps.toMutableList().also { l -> l[i] = v }) } },
                        placeholder = { Text("Step ${i + 1}") }, modifier = Modifier.weight(1f), singleLine = true, shape = RoundedCornerShape(14.dp), colors = fieldColours(),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                    )
                    IconButton({ vm.edit { it.copy(steps = it.steps.filterIndexed { j, _ -> j != i }) } }) { Icon(Icons.Rounded.Close, "Remove step") }
                }
            }
            TextButton({ vm.edit { it.copy(steps = it.steps + "") } }) { Icon(Icons.Rounded.Add, null); Text("Add step") }

            SectionHeader("Notes")
            OutlinedTextField(
                d.notes, { v -> vm.edit { it.copy(notes = v) } }, modifier = Modifier.fillMaxWidth().height(120.dp), shape = RoundedCornerShape(16.dp),
                colors = fieldColours(), placeholder = { Text("Anything worth knowing") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            Spacer(Modifier.height(24.dp))
        }
    }

    if (pickStart) DatePick(UkTime.parse(d.startDate), { pickStart = false }) { v -> vm.edit { it.copy(startDate = v.toString()) } }
    if (pickEnd) DatePick(d.endDate?.let(UkTime::parse) ?: UkTime.parse(d.startDate).plusMonths(1), { pickEnd = false }) { v -> vm.edit { it.copy(endDate = v.toString()) } }
    if (pickTime) TimePick(d.dueTime, { pickTime = false }) { v -> vm.edit { it.copy(dueTime = v, reminderMinutes = it.reminderMinutes ?: 0) } }
}
