package uk.georgehall.whenthefis.ui.archive

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.remote.ArchiveItemDto
import uk.georgehall.whenthefis.data.remote.ArchivePage
import uk.georgehall.whenthefis.data.remote.CompleteRequest
import uk.georgehall.whenthefis.data.remote.HubApi
import uk.georgehall.whenthefis.data.remote.apiCall
import uk.georgehall.whenthefis.data.remote.userMessage
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.domain.Person
import uk.georgehall.whenthefis.ui.LocalSnackbar
import uk.georgehall.whenthefis.ui.auth.fieldColours
import uk.georgehall.whenthefis.ui.components.AuroraCard
import uk.georgehall.whenthefis.ui.components.DatePick
import uk.georgehall.whenthefis.ui.components.EmptyState
import uk.georgehall.whenthefis.ui.components.SectionHeader
import uk.georgehall.whenthefis.ui.components.SelectPill
import uk.georgehall.whenthefis.ui.theme.Aurora
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID
import javax.inject.Inject

data class ArchiveFilter(val q: String = "", val person: String? = null, val from: LocalDate? = null, val to: LocalDate? = null)

data class ArchiveUi(
    val filter: ArchiveFilter = ArchiveFilter(),
    val items: List<ArchiveItemDto> = emptyList(),
    val total: Int = 0,
    val loading: Boolean = false,
    val error: String? = null,
)

/** Groups items by the UK day they were completed on (falling back to the due date), newest first as served. */
fun groupByUkDay(items: List<ArchiveItemDto>): List<Pair<LocalDate, List<ArchiveItemDto>>> =
    items.groupBy { i ->
        i.completedAt?.let { runCatching { OffsetDateTime.parse(it).atZoneSameInstant(UkTime.ZONE).toLocalDate() }.getOrNull() }
            ?: UkTime.parse(i.dueDate)
    }.toList()

/** Merges a fetched page into what's shown: page 0 replaces, later pages append (no duplicates). */
fun mergePage(current: List<ArchiveItemDto>, page: ArchivePage): List<ArchiveItemDto> =
    if (page.offset == 0) page.items else (current + page.items).distinctBy { it.id }

@OptIn(FlowPreview::class)
@HiltViewModel
class ArchiveViewModel @Inject constructor(private val api: HubApi, private val hub: HubRepository) : ViewModel() {
    private val _ui = MutableStateFlow(ArchiveUi())
    val ui = _ui.asStateFlow()
    val people = hub.observePeople().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList<Person>())
    private val query = MutableStateFlow("")
    private var job: Job? = null
    val messages = kotlinx.coroutines.channels.Channel<String>(kotlinx.coroutines.channels.Channel.BUFFERED)

    init {
        load(0)
        viewModelScope.launch { query.drop(1).debounce(350).collect { q -> _ui.update { it.copy(filter = it.filter.copy(q = q)) }; load(0) } }
    }

    fun setQuery(q: String) { query.value = q; _ui.update { it.copy(filter = it.filter.copy(q = q)) } }
    fun setPerson(id: String?) { _ui.update { it.copy(filter = it.filter.copy(person = id)) }; load(0) }
    fun setRange(from: LocalDate?, to: LocalDate?) { _ui.update { it.copy(filter = it.filter.copy(from = from, to = to)) }; load(0) }
    fun more() { val u = _ui.value; if (!u.loading && u.items.size < u.total) load(u.items.size) }

    private fun load(offset: Int) {
        job?.cancel()
        job = viewModelScope.launch {
            val f = _ui.value.filter
            _ui.update { it.copy(loading = true, error = null) }
            apiCall { api.archive(f.q.trim().ifEmpty { null }, f.person, f.from?.toString(), f.to?.toString(), 50, offset).data }
                .onSuccess { p -> _ui.update { it.copy(items = mergePage(it.items, p), total = p.total, loading = false) } }
                .onFailure { e -> _ui.update { it.copy(loading = false, error = e.userMessage) } }
        }
    }

    /** Puts a completion back: it reappears on its day (and the task becomes active again). No delete here. */
    fun restore(i: ArchiveItemDto) = viewModelScope.launch {
        apiCall { api.undo(i.taskId, CompleteRequest(dueDate = i.dueDate, profileId = i.profileId), UUID.randomUUID().toString()) }
            .onSuccess {
                _ui.update { u -> u.copy(items = u.items.filterNot { it.id == i.id }, total = (u.total - 1).coerceAtLeast(0)) }
                messages.send("Restored · ${i.title}")
                hub.bootstrap()
            }
            .onFailure { messages.send(it.userMessage) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveScreen(onBack: () -> Unit, onOpen: (String, String) -> Unit, vm: ArchiveViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val people by vm.people.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    var confirm by remember { mutableStateOf<ArchiveItemDto?>(null) }
    var pickFrom by remember { mutableStateOf(false) }
    var pickTo by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { for (m in vm.messages) snackbar.showSnackbar(m) }

    Scaffold(
        containerColor = Aurora.Canvas,
        topBar = {
            TopAppBar(
                title = { Text("Completed") },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Aurora.Canvas),
            )
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            OutlinedTextField(
                ui.filter.q, vm::setQuery, placeholder = { Text("Search completed") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp), shape = CircleShape, colors = fieldColours(),
                leadingIcon = { Icon(Icons.Rounded.Search, null) },
                trailingIcon = { if (ui.filter.q.isNotEmpty()) IconButton({ vm.setQuery("") }) { Icon(Icons.Rounded.Close, "Clear") } },
            )
            Spacer(Modifier.height(10.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { SelectPill("Anyone", ui.filter.person == null, { vm.setPerson(null) }) }
                items(people, key = { it.id }) { p -> SelectPill(p.name.substringBefore(' '), ui.filter.person == p.id, { vm.setPerson(if (ui.filter.person == p.id) null else p.id) }, dot = p.colour) }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SelectPill("From " + (ui.filter.from?.let { UkTime.shortDate(it) } ?: "any"), ui.filter.from != null, { pickFrom = true })
                SelectPill("To " + (ui.filter.to?.let { UkTime.shortDate(it) } ?: "any"), ui.filter.to != null, { pickTo = true })
                if (ui.filter.from != null || ui.filter.to != null) TextButton({ vm.setRange(null, null) }) { Text("Clear dates") }
            }
            Text(
                if (ui.loading && ui.items.isEmpty()) "Loading…" else "${ui.total} done", style = MaterialTheme.typography.labelMedium, color = Aurora.Muted,
                modifier = Modifier.padding(start = 20.dp, top = 6.dp),
            )
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 80.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (ui.items.isEmpty() && !ui.loading) item {
                    EmptyState("🗂️", if (ui.error != null) "Couldn't load" else "Nothing here yet", ui.error ?: "Ticked jobs show up here, newest first.")
                }
                groupByUkDay(ui.items).forEach { (day, list) ->
                    item(key = "h-$day") { SectionHeader(UkTime.relative(day) + " · " + UkTime.shortDate(day), list.size) }
                    items(list, key = { it.id }) { i -> ArchiveRow(i, people, onOpen = { onOpen(i.taskId, i.dueDate) }, onRestore = { confirm = i }) }
                }
                if (ui.items.size < ui.total) item(key = "more") {
                    LaunchedEffect(ui.items.size) { vm.more() }
                    Text(if (ui.loading) "Loading more…" else "", color = Aurora.Muted, modifier = Modifier.padding(12.dp))
                }
            }
        }
    }

    confirm?.let { i ->
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text("Restore this?") },
            text = { Text("“${i.title}” will go back on the list for ${UkTime.shortDate(UkTime.parse(i.dueDate))}, not ticked.") },
            confirmButton = { TextButton({ vm.restore(i); confirm = null }) { Text("Restore") } },
            dismissButton = { TextButton({ confirm = null }) { Text("Cancel") } },
        )
    }
    if (pickFrom) DatePick(ui.filter.from ?: UkTime.today(), { pickFrom = false }) { vm.setRange(it, ui.filter.to) }
    if (pickTo) DatePick(ui.filter.to ?: UkTime.today(), { pickTo = false }) { vm.setRange(ui.filter.from, it) }
}

@Composable
private fun ArchiveRow(i: ArchiveItemDto, people: List<Person>, onOpen: () -> Unit, onRestore: () -> Unit) {
    val by = i.completedBy?.let { id -> people.firstOrNull { it.id == id }?.name ?: id.takeIf { it.length < 40 } }
    val time = i.completedAt?.let { runCatching { OffsetDateTime.parse(it).atZoneSameInstant(UkTime.ZONE).toLocalTime() }.getOrNull() }
        ?.let { "%02d:%02d".format(it.hour, it.minute) }
    AuroraCard(Modifier.fillMaxWidth(), onClick = if (i.taskArchived) null else onOpen) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(i.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(by?.let { "Done by $it" }, time, if (i.repeats) i.recurrenceText ?: "Repeats" else "One-off", "was due ${UkTime.shortDate(UkTime.parse(i.dueDate))}".takeIf { i.dueDate.isNotEmpty() })
                        .joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Aurora.Muted, maxLines = 2,
                )
            }
            TextButton(onRestore) { Text("Restore") }
        }
    }
}
