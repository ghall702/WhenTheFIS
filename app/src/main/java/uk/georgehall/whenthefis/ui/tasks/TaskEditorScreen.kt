package uk.georgehall.whenthefis.ui.tasks

import androidx.compose.foundation.clickable
import uk.georgehall.whenthefis.ui.components.AuroraCard

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.InputChip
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
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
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
import uk.georgehall.whenthefis.data.repo.offsets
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
    /** Only offered once the server says it can send repeat reminders. */
    val repeatSupported = store.serverRepeatReminders
    private val _draft = MutableStateFlow(
        TaskDraft(
            startDate = saved.get<String>("date") ?: UkTime.todayIso(),
            // The kitchen account isn't a person: its new jobs start on the Household list.
            assigneeType = if (store.isKiosk) "either" else "person",
            assigneeId = if (store.isKiosk) null else store.current?.profileId,
        ).let {
            // Started from The Good Stuff: an appointment for the household, already featured.
            if (saved.get<String>("good") == "1") it.copy(kind = "appointment", isGoodStuff = true, assigneeType = "either") else it
        },
    )
    val draft = _draft.asStateFlow()
    val people = hub.observePeople().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val categories = hub.observeCategories().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val saving = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)

    /** The task exactly as loaded: the PATCH sends only what differs from this. */
    private var original: TaskDraft? = null
    val originalOffsets get() = original?.reminderOffsets
    val loading = MutableStateFlow(id != null)

    init {
        if (id != null) viewModelScope.launch {
            // Prefer a fresh copy from the server so a stale cache can't be the baseline for the edit.
            hub.task(id)
            val t = hub.observeTask(id).first()
            if (t != null) {
                val d = TaskDraft(
                    id = t.id, title = t.title, notes = t.notes.orEmpty(), categoryId = t.categoryId, assigneeType = t.assigneeType,
                    assigneeId = t.assigneeId, waitingOnId = t.waitingOnId, recurrence = t.recurrence(), startDate = t.startDate,
                    dueTime = t.dueTime?.take(5), endDate = t.endDate, reminderOffsets = t.offsets(), kind = t.kind, steps = t.steps,
                    pauseFrom = t.pauseFrom, pauseUntil = t.pauseUntil,
                    isGoodStuff = t.isGoodStuff, displayOnIdle = t.displayOnIdle, reminderRepeatMinutes = t.reminderRepeatMinutes,
                )
                serverWillRemind = t.willRemind
                original = d
                _draft.value = d
            }
            loading.value = false
        }
    }

    fun edit(f: (TaskDraft) -> TaskDraft) = _draft.update(f)

    private val idempotencyKey = java.util.UUID.randomUUID().toString()
    /** What the server says reminders will do for this task as loaded (null = unknown, e.g. a new task). */
    var serverWillRemind: Boolean? = null
        private set
    /** "You already have …" warning before a new task is saved. */
    val duplicate = MutableStateFlow<String?>(null)
    /** Set after a create whose response listed look-alikes: offer Undo (delete this id). */
    val createdSimilar = MutableStateFlow<String?>(null)

    fun save(onDone: () -> Unit, force: Boolean = false) {
        if (saving.value) return
        viewModelScope.launch {
            saving.value = true; error.value = null
            val d = _draft.value
            if (d.id == null && !force) {
                val similar = hub.similarTasks(d)
                if (similar.isNotEmpty()) {
                    val who = if (d.assigneeType == "person") people.value.firstOrNull { it.id == d.assigneeId }?.name ?: "them" else "the Household"
                    duplicate.value = "You already have ‘${similar.first().title.ifBlank { d.title }}’ for $who on ${UkTime.shortDate(UkTime.parse(d.startDate))}. Add another?"
                    saving.value = false
                    return@launch
                }
            }
            hub.saveTask(d, original, idempotencyKey)
                .onSuccess { t ->
                    hub.bootstrap()
                    // The screen closes after the "Similar task already exists" snackbar (with Undo).
                    if (d.id == null && !force && t != null && !t.similarTasks.isNullOrEmpty()) createdSimilar.value = t.id else onDone()
                }
                .onFailure { error.value = it.userMessage }
            saving.value = false
        }
    }

    fun undoCreate(id: String) = viewModelScope.launch { hub.deleteTask(id); hub.bootstrap() }
}

private val KINDS = listOf("task" to "Task", "appointment" to "Appointment", "deadline" to "Deadline")
private val REPEATS = listOf("none" to "Once", "daily" to "Daily", "weekdays" to "Days of week", "weekly" to "Weekly", "fortnightly" to "Fortnightly", "monthly" to "Monthly", "annual" to "Yearly", "custom" to "Custom")
/** UK week starts on Monday; API day numbers are 0 = Sunday. */
private val WEEK = listOf(1 to "Mon", 2 to "Tue", 3 to "Wed", 4 to "Thu", 5 to "Fri", 6 to "Sat", 0 to "Sun")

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
    val duplicate by vm.duplicate.collectAsStateWithLifecycle()
    val createdSimilar by vm.createdSimilar.collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(createdSimilar) {
        val id = createdSimilar ?: return@LaunchedEffect
        val r = snackbar.showSnackbar("Similar task already exists", actionLabel = "Undo", duration = androidx.compose.material3.SnackbarDuration.Short)
        if (r == androidx.compose.material3.SnackbarResult.ActionPerformed) vm.undoCreate(id).join()
        onDone()
    }
    duplicate?.let { msg ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { vm.duplicate.value = null },
            title = { Text("Already on the list") },
            text = { Text(msg) },
            confirmButton = { TextButton({ vm.duplicate.value = null; vm.save(onDone, force = true) }) { Text("Add anyway") } },
            dismissButton = { TextButton({ vm.duplicate.value = null }) { Text("Cancel") } },
        )
    }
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
            AnimatedVisibility(d.kind == "appointment") {
                AuroraCard(Modifier.fillMaxWidth().padding(top = 12.dp)) {
                    Column {
                        GoodStuffSwitch(
                            "Add to The Good Stuff", "Something to look forward to. It gets a countdown and a place in Happy memories, and never needs ticking.",
                            d.isGoodStuff,
                        ) { v -> vm.edit { it.copy(isGoodStuff = v, displayOnIdle = if (v) it.displayOnIdle else false) } }
                        AnimatedVisibility(d.isGoodStuff) {
                            GoodStuffSwitch("Show on the kitchen screen", "Its countdown appears on the kitchen display's screensaver.", d.displayOnIdle) { v ->
                                vm.edit { it.copy(displayOnIdle = v) }
                            }
                        }
                    }
                }
            }

            SectionHeader("Who")
            // Exactly: each person, then Household. (Old "Both" tasks keep working, but it's never offered.)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                uk.georgehall.whenthefis.domain.assigneeChoices(people, null, uk.georgehall.whenthefis.core.ServerFlags.both).forEach { c ->
                    val on = d.assigneeType == c.assigneeType && (c.assigneeType != "person" || d.assigneeId == c.assigneeId)
                    SelectPill(c.label, on, { vm.edit { it.copy(assigneeType = c.assigneeType, assigneeId = c.assigneeId) } }, dot = c.colour)
                }
            }
            Text(
                when (d.assigneeType) { "either" -> "On the Household list: whoever does it ticks it off."; "both" -> "Everyone gets their own tick box (shown under Household)."; else -> "Shows on their checklist." },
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
                    SectionHeader("Reminders")
                    ReminderEditor(d.reminderOffsets, onChange = { v -> vm.edit { it.copy(reminderOffsets = v) } })
                    // A due time alone never sends a reminder: say so when nothing will.
                    if (noReminderWillSend(d.reminderOffsets, vm.serverWillRemind, d.reminderOffsets == vm.originalOffsets)) {
                        Column(Modifier.fillMaxWidth().padding(top = 10.dp).clip(RoundedCornerShape(14.dp)).background(Aurora.CanvasSoft).padding(12.dp)) {
                            Text("No reminder will be sent for this. A due time on its own doesn't send one.", style = MaterialTheme.typography.bodySmall, color = Aurora.Ink)
                            TextButton({ vm.edit { it.copy(reminderOffsets = listOf(-60)) } }) { Text("Add a reminder") }
                        }
                    }
                    if (vm.repeatSupported) Text("Repeat this task's reminder until it's ticked", style = MaterialTheme.typography.titleSmall, color = Aurora.Ink, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
                    if (vm.repeatSupported) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(null to "Off", 60 to "Every hour", 120 to "Every 2 hours", 180 to "Every 3 hours").forEach { (m, label) ->
                            SelectPill(label, d.reminderRepeatMinutes == m, { vm.edit { it.copy(reminderRepeatMinutes = m) } })
                        }
                    }
                    if (vm.repeatSupported) Text(
                        (d.reminderRepeatMinutes?.let { rep ->
                            "After this task's first reminder, it reminds you again every ${if (rep == 60) "hour" else "${rep / 60} hours"} until it's ticked, skipping your quiet hours. Each nudge stays until the next one. "
                        } ?: "Off: this task reminds you once (at the times above). ") +
                            "This is only for this task. It's separate from the to-do digest, the regular list of everything still to do, which you set up on the website.",
                        style = MaterialTheme.typography.bodySmall, color = Aurora.Muted, modifier = Modifier.padding(top = 6.dp, start = 4.dp),
                    )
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
    if (pickTime) TimePick(d.dueTime, { pickTime = false }) { v -> vm.edit { it.copy(dueTime = v) } }
}

/**
 * Reminders for this task: the person's defaults from the website (null), none ([]), or a custom list of
 * offsets: number + minutes/hours/days + before / at the time / after. Up to 10, within 7 days either side.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderEditor(offsets: List<Int>?, onChange: (List<Int>?) -> Unit) {
    val mode = when { offsets == null -> 0; offsets.isEmpty() -> 1; else -> 2 }
    var custom by remember { mutableStateOf(offsets?.takeIf { it.isNotEmpty() } ?: listOf(-15)) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SelectPill("Use my notification settings", mode == 0, { onChange(null) })
        SelectPill("No reminder", mode == 1, { onChange(emptyList()) })
        SelectPill("Custom", mode == 2, { onChange(custom) })
    }
    if (mode != 2) {
        Text(
            if (mode == 0) "Uses the reminder times you set on the website." else "No reminders for this task.",
            style = MaterialTheme.typography.bodySmall, color = Aurora.Muted, modifier = Modifier.padding(top = 6.dp, start = 4.dp),
        )
        return
    }
    val list = offsets.orEmpty().distinct().sorted()
    Spacer(Modifier.height(10.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { o ->
            InputChip(
                selected = true,
                onClick = { val next = list - o; custom = next.ifEmpty { custom }; onChange(next) },
                label = { Text(TaskDraft.describeOffset(o)) },
                trailingIcon = { Icon(Icons.Rounded.Close, "Remove", Modifier.size(16.dp)) },
                colors = InputChipDefaults.inputChipColors(selectedContainerColor = Aurora.VioletWash, selectedLabelColor = Aurora.Violet, selectedTrailingIconColor = Aurora.Violet),
            )
        }
    }
    if (list.size >= TaskDraft.MAX_REMINDERS) {
        Text("That's the maximum of ${TaskDraft.MAX_REMINDERS} reminders.", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted, modifier = Modifier.padding(top = 6.dp))
        return
    }
    // Add row: [number] [min | hours | days] [before | at the time | after] [Add]
    var amount by remember { mutableStateOf("15") }
    var unit by remember { mutableStateOf(1) }      // minutes per unit
    var direction by remember { mutableStateOf(-1) } // -1 before, 0 at the time, 1 after
    val units = listOf(1 to "min", 60 to "hours", 1440 to "days")
    Spacer(Modifier.height(12.dp))
    Text("Add a reminder", style = MaterialTheme.typography.labelLarge, color = Aurora.Muted)
    Spacer(Modifier.height(6.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SelectPill("Before", direction == -1, { direction = -1 })
        SelectPill("At the time", direction == 0, { direction = 0 })
        SelectPill("After", direction == 1, { direction = 1 })
    }
    if (direction != 0) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                amount, { v -> amount = v.filter(Char::isDigit).take(5) },
                modifier = Modifier.width(88.dp), singleLine = true, shape = RoundedCornerShape(14.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = fieldColours(),
            )
            units.forEach { (m, l) -> SelectPill(l, unit == m, { unit = m }) }
        }
    }
    val value = if (direction == 0) 0 else (amount.toIntOrNull() ?: 0) * unit * direction
    val ok = (direction == 0 || (amount.toIntOrNull() ?: 0) > 0) && kotlin.math.abs(value) <= TaskDraft.MAX_OFFSET && value !in list
    Spacer(Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        PillButton("Add ${if (ok) TaskDraft.describeOffset(value).replaceFirstChar { it.lowercase() } else "reminder"}", {
            val next = (list + value).distinct().sorted(); custom = next; onChange(next)
        }, enabled = ok)
    }
    if (kotlin.math.abs(value) > TaskDraft.MAX_OFFSET) Text("Reminders can be up to 7 days either side.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp))
}

@Composable
private fun GoodStuffSwitch(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Aurora.Ink)
            Text(body, style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        }
        Spacer(Modifier.width(12.dp))
        androidx.compose.material3.Switch(checked, onChange, colors = androidx.compose.material3.SwitchDefaults.colors(checkedTrackColor = Aurora.Violet, checkedThumbColor = Aurora.OnAccent))
    }
}


/**
 * True when we know no reminder will fire: none chosen ([]), or the server said so for the task as saved
 * and the offsets haven't been changed since. Unknown (a new task on "my defaults") shows nothing.
 */
fun noReminderWillSend(offsets: List<Int>?, serverWillRemind: Boolean?, unchanged: Boolean): Boolean = when {
    offsets != null && offsets.isEmpty() -> true
    offsets != null -> false
    else -> unchanged && serverWillRemind == false
}
