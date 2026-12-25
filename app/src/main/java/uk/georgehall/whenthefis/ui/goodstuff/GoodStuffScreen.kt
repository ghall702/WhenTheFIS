package uk.georgehall.whenthefis.ui.goodstuff

import androidx.activity.compose.rememberLauncherForActivityResult
import uk.georgehall.whenthefis.ui.theme.motionItem
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Photo
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.remote.IdeaDto
import uk.georgehall.whenthefis.data.remote.OccurrenceDto
import uk.georgehall.whenthefis.data.repo.countdown
import uk.georgehall.whenthefis.ui.LocalSnackbar
import uk.georgehall.whenthefis.ui.components.AuroraBanner
import uk.georgehall.whenthefis.ui.components.AuroraCard
import uk.georgehall.whenthefis.ui.components.DatePick
import uk.georgehall.whenthefis.ui.components.EmptyState
import uk.georgehall.whenthefis.ui.components.GhostPillButton
import uk.georgehall.whenthefis.ui.components.PillButton
import uk.georgehall.whenthefis.ui.components.SectionHeader
import uk.georgehall.whenthefis.ui.components.SelectPill
import uk.georgehall.whenthefis.ui.components.TimePick
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.CardShape
import java.time.LocalDate

/**
 * The Good Stuff: things the household is looking forward to (never chores), ideas to plan, and Happy memories
 * of the dates that have passed. Each part only shows when the server says it's switched on.
 */
@Composable
fun GoodStuffScreen(onOpenPlan: (String, String) -> Unit, onPlanSomething: () -> Unit, vm: GoodStuffViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val open by vm.open.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    LaunchedEffect(msg) { msg?.let { snackbar.showSnackbar(it); vm.message.value = null } }
    val f = ui.caps?.features

    var adding by rememberSaveable { mutableStateOf(false) }
    var editing by remember { mutableStateOf<IdeaDto?>(null) }
    var scheduling by remember { mutableStateOf<IdeaDto?>(null) }

    val tabs = GoodTab.entries.filter {
        when (it) { GoodTab.Ideas -> f?.ideas == true; GoodTab.Upcoming -> true; GoodTab.Memories -> f?.memories == true }
    }
    LaunchedEffect(tabs) { if (tabs.isNotEmpty() && ui.tab !in tabs) vm.selectTab(tabs.first()) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp)) {
        item {
            AuroraBanner(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 12.dp)) {
                Column(Modifier.padding(20.dp)) {
                    Text("The Good Stuff", style = MaterialTheme.typography.headlineMedium, color = Aurora.OnBanner)
                    Text(
                        ui.next.firstOrNull()?.let { "${it.title} · ${countdown(it.daysUntil).lowercase()}" } ?: "Things to look forward to, together.",
                        style = MaterialTheme.typography.bodyMedium, color = Aurora.OnBanner.copy(alpha = 0.85f), maxLines = 2, overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(14.dp))
                    PillButton("Plan something", onPlanSomething, icon = Icons.Rounded.Add)
                }
            }
        }
        if (ui.caps != null && f?.goodStuff != true) {
            item { EmptyState("🌤️", "Not switched on yet", "The Good Stuff isn't available from your server yet. It will appear here once it is.", Modifier.padding(top = 40.dp)) }
            return@LazyColumn
        }
        if (ui.offline) item { Text("You're offline. Pull down later for the latest.", color = Aurora.Muted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 10.dp)) }

        if (ui.next.isNotEmpty()) {
            item { SectionHeader("Next up") }
            items(ui.next, key = { "n" + it.occurrenceKey }) { o -> androidx.compose.foundation.layout.Box(motionItem()) { CountdownCard(o, onClick = { onOpenPlan(o.appointmentId, o.date) }) } }
        }
        ui.summary?.let { s ->
            item {
                SectionHeader("Done together")
                AuroraCard(Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                        Stat(s.today, "today", Modifier.weight(1f)); Stat(s.thisWeek, "this week", Modifier.weight(1f)); Stat(s.thisMonth, "this month", Modifier.weight(1f))
                    }
                }
            }
        }

        item {
            Row(Modifier.padding(top = 20.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                tabs.forEach { t -> SelectPill(t.label, ui.tab == t, { vm.selectTab(t) }) }
            }
        }

        when (ui.tab) {
            GoodTab.Ideas -> {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        SelectPill("To plan", ui.ideaState == "active", { vm.setIdeaState("active") })
                        SelectPill("Planned", ui.ideaState == "scheduled", { vm.setIdeaState("scheduled") })
                        SelectPill("Archived", ui.ideaState == "archived", { vm.setIdeaState("archived") })
                        Spacer(Modifier.weight(1f))
                        IconButton({ adding = true }) { Icon(Icons.Rounded.Add, "Add an idea", tint = Aurora.Violet) }
                    }
                }
                if (ui.ideas.isEmpty()) item {
                    EmptyState(
                        "💡", if (ui.ideaState == "active") "No ideas yet" else "Nothing here",
                        if (ui.ideaState == "active") "Jot down things you'd love to do. Give one a date when you're ready." else "Ideas move here as you plan or archive them.",
                        Modifier.padding(top = 16.dp),
                    ) { if (ui.ideaState == "active") PillButton("Add an idea", { adding = true }, icon = Icons.Rounded.Add) }
                }
                items(ui.ideas, key = { "i" + it.id }) { idea ->
                    androidx.compose.foundation.layout.Box(motionItem()) { IdeaCard(
                        idea,
                        onPlan = { scheduling = idea }, onEdit = { editing = idea }, onArchive = { vm.archiveIdea(idea) },
                        onRestore = { vm.restoreIdea(idea) }, onReturn = { vm.returnIdea(idea) },
                    ) }
                }
            }
            GoodTab.Upcoming -> {
                if (ui.upcoming.loaded && ui.upcoming.items.isEmpty()) item {
                    EmptyState("🗓️", "Nothing planned", "Turn on “Add to The Good Stuff” on any appointment, or plan one of your ideas.", Modifier.padding(top = 16.dp))
                }
                items(ui.upcoming.items, key = { "u" + it.occurrenceKey }) { o ->
                    androidx.compose.foundation.layout.Box(motionItem()) { PlanRow(o, onOpen = { onOpenPlan(o.appointmentId, o.date) }, onUnfeature = { vm.unfeature(o) }) }
                }
                if (!ui.upcoming.end && ui.upcoming.loaded) item { LoadMore(ui.upcoming.loading) { vm.more(true) } }
            }
            GoodTab.Memories -> {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Show hidden dates", style = MaterialTheme.typography.bodyMedium, color = Aurora.Body, modifier = Modifier.weight(1f))
                        Switch(ui.showHidden, vm::setShowHidden, colors = SwitchDefaults.colors(checkedTrackColor = Aurora.Violet, checkedThumbColor = Aurora.OnAccent))
                    }
                }
                if (ui.past.loaded && ui.past.items.isEmpty()) item {
                    EmptyState("📸", "No memories yet", "Once a plan's date has passed it shows up here, ready for a note or a photo.", Modifier.padding(top = 16.dp))
                }
                items(ui.past.items, key = { "p" + it.occurrenceKey }) { o -> androidx.compose.foundation.layout.Box(motionItem()) { MemoryRow(o) { vm.openMemory(o) } } }
                if (!ui.past.end && ui.past.loaded) item { LoadMore(ui.past.loading) { vm.more(false) } }
            }
        }
    }

    if (adding || editing != null) IdeaDialog(editing, onDismiss = { adding = false; editing = null }) { t, n ->
        editing?.let { vm.editIdea(it, t, n) } ?: vm.addIdea(t, n)
        adding = false; editing = null
    }
    scheduling?.let { idea -> ScheduleDialog(idea, f?.idleDisplay == true, onDismiss = { scheduling = null }) { d, t, k -> vm.scheduleIdea(idea, d, t, k); scheduling = null } }
    open?.let { MemorySheet(it, photosOn = f?.memoryPhotos == true, vm) }
}

@Composable
private fun Stat(n: Int, label: String, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$n", style = MaterialTheme.typography.headlineSmall, color = Aurora.Violet, fontWeight = FontWeight.Bold)
        Text(label, style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
    }
}

private fun whenText(o: OccurrenceDto) = UkTime.shortDate(UkTime.parse(o.date)) + (o.time?.let { " · ${it.take(5)}" } ?: "")

@Composable
private fun CountdownCard(o: OccurrenceDto, onClick: () -> Unit) {
    AuroraCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = onClick) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(CardShape).background(Aurora.VioletWash), contentAlignment = Alignment.Center) {
                if (o.daysUntil <= 0) Text("🎉", style = MaterialTheme.typography.headlineSmall)
                else Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${o.daysUntil}", style = MaterialTheme.typography.titleLarge, color = Aurora.Violet, fontWeight = FontWeight.Bold)
                    Text(if (o.daysUntil == 1) "day" else "days", style = MaterialTheme.typography.labelSmall, color = Aurora.Violet)
                }
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(o.title, style = MaterialTheme.typography.titleMedium, color = Aurora.Ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(countdown(o.daysUntil) + " · " + whenText(o), style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
            }
            if (o.recurring) Icon(Icons.Rounded.Repeat, "Repeats", tint = Aurora.Muted, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun PlanRow(o: OccurrenceDto, onOpen: () -> Unit, onUnfeature: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    AuroraCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = onOpen) {
        Row(Modifier.padding(start = 14.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Event, null, tint = Aurora.Violet, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(o.title, style = MaterialTheme.typography.titleSmall, color = Aurora.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(countdown(o.daysUntil) + " · " + whenText(o), style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
            }
            Box {
                IconButton({ menu = true }) { Icon(Icons.Rounded.MoreVert, "More", tint = Aurora.Muted) }
                DropdownMenu(menu, { menu = false }) {
                    DropdownMenuItem({ Text("Open the appointment") }, { menu = false; onOpen() })
                    DropdownMenuItem({ Text("Remove from The Good Stuff") }, { menu = false; onUnfeature() })
                }
            }
        }
    }
}

@Composable
private fun MemoryRow(o: OccurrenceDto, onClick: () -> Unit) {
    val m = o.memory
    AuroraCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = onClick) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(44.dp).clip(CardShape).background(Aurora.VioletWash), contentAlignment = Alignment.Center) {
                Icon(if (m?.hasPhoto == true) Icons.Rounded.Photo else Icons.Rounded.Favorite, null, tint = Aurora.Violet)
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(o.title, style = MaterialTheme.typography.titleSmall, color = Aurora.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    whenText(o) + (o.daysAgo?.let { " · " + if (it == 1) "yesterday" else "$it days ago" } ?: "") + if (m?.hidden == true) " · hidden" else "",
                    style = MaterialTheme.typography.bodySmall, color = Aurora.Muted,
                )
                // Never claim it happened: an empty date is an invitation, not a record.
                Text(
                    m?.note?.takeIf { it.isNotBlank() } ?: if (m?.exists == true) "A photo to remember" else "How did it go? Add a note or a photo",
                    style = MaterialTheme.typography.bodyMedium, color = if (m?.hasNote == true) Aurora.Body else Aurora.Violet,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun LoadMore(loading: Boolean, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
        LaunchedEffect(Unit) { onClick() }
        GhostPillButton(if (loading) "Loading…" else "Show more", onClick)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdeaCard(idea: IdeaDto, onPlan: () -> Unit, onEdit: () -> Unit, onArchive: () -> Unit, onRestore: () -> Unit, onReturn: () -> Unit) {
    AuroraCard(Modifier.fillMaxWidth().padding(bottom = 8.dp), onClick = if (idea.state == "active") onEdit else null) {
        Column(Modifier.padding(14.dp)) {
            Text(idea.title, style = MaterialTheme.typography.titleMedium, color = Aurora.Ink)
            idea.notes?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Aurora.Body, maxLines = 3, overflow = TextOverflow.Ellipsis) }
            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (idea.state) {
                    "active" -> { PillButton("Give it a date", onPlan, icon = Icons.Rounded.CalendarMonth); GhostPillButton("Archive", onArchive) }
                    "scheduled" -> GhostPillButton("Didn't happen: back to Ideas", onReturn)
                    else -> GhostPillButton("Restore", onRestore)
                }
            }
        }
    }
}

@Composable
private fun IdeaDialog(idea: IdeaDto?, onDismiss: () -> Unit, onSave: (String, String?) -> Unit) {
    var title by rememberSaveable { mutableStateOf(idea?.title.orEmpty()) }
    var notes by rememberSaveable { mutableStateOf(idea?.notes.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (idea == null) "New idea" else "Edit idea") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(title, { title = it.take(200) }, label = { Text("What would be lovely?") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(notes, { notes = it.take(5000) }, label = { Text("Notes (optional)") }, minLines = 2,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = { TextButton({ onSave(title, notes) }, enabled = title.isNotBlank()) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ScheduleDialog(idea: IdeaDto, idleOn: Boolean, onDismiss: () -> Unit, onPlan: (String, String?, Boolean) -> Unit) {
    var date by remember { mutableStateOf(UkTime.today().plusDays(7)) }
    var time by remember { mutableStateOf<String?>(null) }
    var kitchen by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("When's “${idea.title}”?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SelectPill(UkTime.shortDate(date), true, { pickDate = true }, leading = Icons.Rounded.Event)
                    SelectPill(time?.let { "At $it" } ?: "Any time", time != null, { pickTime = true }, leading = Icons.Rounded.Schedule)
                }
                Text("It goes in the calendar for the whole household.", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
                if (idleOn) Row(Modifier.clickable { kitchen = !kitchen }, verticalAlignment = Alignment.CenterVertically) {
                    Text("Show on the kitchen screen", Modifier.weight(1f))
                    Switch(kitchen, { kitchen = it }, colors = SwitchDefaults.colors(checkedTrackColor = Aurora.Violet, checkedThumbColor = Aurora.OnAccent))
                }
            }
        },
        confirmButton = { TextButton({ onPlan(date.toString(), time, kitchen) }) { Text("Plan it") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
    if (pickDate) DatePick(date, { pickDate = false }) { d: LocalDate -> date = d; pickDate = false }
    if (pickTime) TimePick(time, { pickTime = false }, onClear = { time = null; pickTime = false }) { t -> time = t; pickTime = false }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun MemorySheet(open: OpenMemory, photosOn: Boolean, vm: GoodStuffViewModel) {
    val o = open.occ
    val m = open.memory
    var note by remember(m?.revision, o.occurrenceKey) { mutableStateOf(m?.note.orEmpty()) }
    var confirmRemove by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> uri?.let(vm::uploadPhoto) }
    ModalBottomSheet(onDismissRequest = vm::closeMemory, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Aurora.Card) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(o.title, style = MaterialTheme.typography.titleLarge, color = Aurora.Ink)
            Text(UkTime.longDate(UkTime.parse(o.date)) + (o.time?.let { " · ${it.take(5)}" } ?: ""), style = MaterialTheme.typography.bodyMedium, color = Aurora.Muted)
            if (photosOn) {
                if (m?.photoUrl != null) {
                    AsyncImage(m.photoUrl, "Photo", Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GhostPillButton(if (m?.hasPhoto == true) "Change photo" else "Add a photo", {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, icon = Icons.Rounded.AddPhotoAlternate)
                    if (m?.hasPhoto == true) GhostPillButton("Remove photo", vm::removePhoto, colour = Aurora.Muted)
                }
            }
            OutlinedTextField(note, { note = it.take(2000) }, label = { Text("What made it good?") }, minLines = 3,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), modifier = Modifier.fillMaxWidth())
            PillButton("Save note", { vm.saveNote(note) }, Modifier.fillMaxWidth(), enabled = !open.busy && note != m?.note.orEmpty(), loading = open.busy)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (m?.hidden == true || o.memory?.hidden == true) GhostPillButton("Show in Happy memories", { vm.restore(o) })
                else GhostPillButton("Didn't happen: hide it", { vm.hide(o) }, colour = Aurora.Muted)
                if (m?.exists == true) GhostPillButton("Remove memory", { confirmRemove = true }, colour = Aurora.Muted)
            }
        }
    }
    if (confirmRemove) AlertDialog(
        onDismissRequest = { confirmRemove = false },
        title = { Text("Remove this memory?") },
        text = { Text("The note and photo for this date will be deleted. The plan itself stays as it is.") },
        confirmButton = { TextButton({ confirmRemove = false; vm.removeMemory(o) }) { Text("Remove") } },
        dismissButton = { TextButton({ confirmRemove = false }) { Text("Keep") } },
    )
}
