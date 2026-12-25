package uk.georgehall.whenthefis.ui.tasks

import uk.georgehall.whenthefis.ui.components.SectionHeader

import androidx.compose.foundation.layout.Arrangement
import uk.georgehall.whenthefis.ui.theme.motionItem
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.local.TaskEntity
import uk.georgehall.whenthefis.data.repo.HubRepository
import uk.georgehall.whenthefis.domain.Category
import uk.georgehall.whenthefis.domain.Person
import uk.georgehall.whenthefis.ui.components.AuroraCard
import uk.georgehall.whenthefis.ui.components.Chip
import uk.georgehall.whenthefis.ui.components.EmptyState
import uk.georgehall.whenthefis.ui.components.SelectPill
import uk.georgehall.whenthefis.ui.auth.fieldColours
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.colourFor
import javax.inject.Inject

data class TasksUi(val tasks: List<TaskEntity> = emptyList(), val people: List<Person> = emptyList(), val categories: List<Category> = emptyList())

@HiltViewModel
class TasksViewModel @Inject constructor(private val hub: HubRepository) : ViewModel() {
    val ui = combine(hub.observeTasks(), hub.observePeople(), hub.observeCategories()) { t, p, c -> TasksUi(t, p, c) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), TasksUi())
    val refreshing = MutableStateFlow(false)
    fun refresh() = viewModelScope.launch { refreshing.value = true; hub.bootstrap(); refreshing.value = false }
}

@Composable
fun TasksScreen(onOpen: (String) -> Unit, onAdd: () -> Unit, onArchive: () -> Unit = {}, vm: TasksViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val refreshing by vm.refreshing.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var showArchived by rememberSaveable { mutableStateOf(false) }

    val list = remember(ui.tasks, query, category, showArchived) {
        ui.tasks.filter { t ->
            // Ticked one-offs live in the Completed archive, not the active list.
            (showArchived || (!t.archived && !t.isComplete)) && (category == null || t.categoryId == category) &&
                (query.isBlank() || t.title.contains(query, true) || t.notes.orEmpty().contains(query, true))
        }
    }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp)) {
                Text("Responsibilities", style = MaterialTheme.typography.headlineSmall)
                Text("${ui.tasks.count { !it.archived && !it.isComplete }} active", style = MaterialTheme.typography.bodyMedium, color = Aurora.Muted)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    query, { query = it }, placeholder = { Text("Search") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    leadingIcon = { Icon(Icons.Rounded.Search, null) }, shape = CircleShape, colors = fieldColours(),
                    trailingIcon = { if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Rounded.Close, "Clear") } },
                )
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { SelectPill("All", category == null, { category = null }) }
                items(ui.categories, key = { it.id }) { c -> SelectPill(c.name, category == c.id, { category = if (category == c.id) null else c.id }, dot = c.colour) }
                item { SelectPill("Archived", showArchived, { showArchived = !showArchived }) }
                item { SelectPill("Completed ›", false, onArchive) }
            }
            Spacer(Modifier.height(8.dp))
            PullToRefreshBox(refreshing, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
                LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 100.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (list.isEmpty()) item { EmptyState("📋", if (query.isBlank()) "No responsibilities yet" else "No matches", "Tap + to add one.") }
                    // Grouped by who it's for: each person, then Household.
                    val groups = ui.people.map { p -> p.name to list.filter { it.assigneeType == "person" && it.assigneeId == p.id } } +
                        ("Household" to list.filter { it.assigneeType == "either" || it.assigneeType == "both" })
                    val known = groups.flatMap { it.second }.map { it.id }.toSet()
                    val other = list.filter { it.id !in known }
                    (groups + ("Other" to other)).filter { it.second.isNotEmpty() }.forEach { (name, tasks) ->
                        item(key = "h-$name") { SectionHeader(name, tasks.size) }
                        items(tasks, key = { it.id }) { t -> androidx.compose.foundation.layout.Box(motionItem()) { TaskRow(t, ui) { onOpen(t.id) } } }
                    }
                }
            }
        }
        FloatingActionButton(onAdd, containerColor = Aurora.Violet, contentColor = Aurora.OnAccent, shape = CircleShape, modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)) {
            Icon(Icons.Rounded.Add, "New responsibility")
        }
    }
}

@Composable
private fun TaskRow(t: TaskEntity, ui: TasksUi, onClick: () -> Unit) {
    val cat = ui.categories.firstOrNull { it.id == t.categoryId }
    val who = when (t.assigneeType) {
        "either", "both" -> "Household"
        else -> ui.people.firstOrNull { it.id == t.assigneeId }?.name
    }
    val whoColour = ui.people.firstOrNull { it.id == t.assigneeId }?.colour
    AuroraCard(Modifier.fillMaxWidth(), onClick = onClick, colour = if (t.archived) Aurora.CanvasSoft else Aurora.Card) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(width = 4.dp, height = 40.dp).let { it }, contentAlignment = Alignment.Center) {
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) { drawRoundRect(colourFor(cat?.colour ?: whoColour), cornerRadius = androidx.compose.ui.geometry.CornerRadius(8f)) }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(t.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, color = if (t.archived) Aurora.Muted else Aurora.Ink)
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Repeat, null, Modifier.size(13.dp), tint = Aurora.Muted)
                    Text(t.recurrenceText ?: "One-off", style = MaterialTheme.typography.labelMedium, color = Aurora.Muted)
                    who?.let { Chip(it, whoColour) }
                    cat?.let { Chip(it.name, it.colour) }
                }
                val next = t.nextDue?.let { "Next: ${UkTime.relative(UkTime.parse(it))}" + (t.dueTime?.let { tm -> " · ${tm.take(5)}" } ?: "") }
                if (t.archived) Text("Archived", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
                else if (next != null) Text(next, style = MaterialTheme.typography.bodySmall, color = Aurora.Violet, modifier = Modifier.padding(top = 3.dp))
            }
        }
    }
}

