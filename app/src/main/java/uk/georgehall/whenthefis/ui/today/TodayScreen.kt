package uk.georgehall.whenthefis.ui.today

import androidx.compose.animation.animateContentSize
import uk.georgehall.whenthefis.ui.theme.motionItem
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Kitchen
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.domain.PersonFilter
import uk.georgehall.whenthefis.domain.Slot
import uk.georgehall.whenthefis.ui.LocalSnackbar
import uk.georgehall.whenthefis.ui.components.AuroraBanner
import uk.georgehall.whenthefis.ui.components.DatePick
import uk.georgehall.whenthefis.ui.components.EmptyState
import uk.georgehall.whenthefis.ui.components.HandOverSheet
import uk.georgehall.whenthefis.ui.components.SectionHeader
import uk.georgehall.whenthefis.ui.components.SelectPill
import uk.georgehall.whenthefis.ui.components.SlotActionsSheet
import uk.georgehall.whenthefis.ui.components.TaskCard
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.statusColours
import uk.georgehall.whenthefis.domain.SlotStatus

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TodayScreen(
    onOpenTask: (Slot) -> Unit,
    onAdd: (String) -> Unit,
    onNotifications: () -> Unit,
    onKitchen: () -> Unit,
    vm: TodayViewModel = hiltViewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    // Kitchen display: asks "Who did this?" before ticking either/person tasks.
    val tick = uk.georgehall.whenthefis.ui.components.rememberTickGate(vm::toggle)
    var actionFor by remember { mutableStateOf<Slot?>(null) }
    var handOverFor by remember { mutableStateOf<Slot?>(null) }
    var pickDate by remember { mutableStateOf(false) }
    var showDone by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val fabExpanded by remember { derivedStateOf { listState.firstVisibleItemIndex == 0 } }

    LaunchedEffect(Unit) {
        vm.uiEvents.collect { e ->
            if (e is UiEvent.Message) {
                val r = snackbar.showSnackbar(e.text, actionLabel = if (e.undo != null) "Undo" else null, duration = SnackbarDuration.Short)
                if (r == SnackbarResult.ActionPerformed && e.undo != null) vm.toggle(e.undo)
            }
        }
    }

    val isToday = ui.date == UkTime.today()
    val todo = ui.board.today.filter { !it.completed }
    val done = ui.board.today.filter { it.completed }
    val overdue = if (isToday) ui.board.overdue.filter { !it.completed } else emptyList()

    Box(Modifier.fillMaxSize()) {
        PullToRefreshBox(isRefreshing = ui.refreshing, onRefresh = { vm.refresh() }, modifier = Modifier.fillMaxSize()) {
            LazyColumn(state = listState, contentPadding = PaddingValues(bottom = 120.dp), modifier = Modifier.fillMaxSize()) {
                item(key = "header") {
                    Header(ui, isToday, onNotifications, onKitchen, onPrev = { vm.shiftDay(-1) }, onNext = { vm.shiftDay(1) }, onPickDate = { pickDate = true }, onToday = { vm.setDate(UkTime.today()) })
                }
                stickyHeader(key = "filters") {
                    FilterRow(ui, onFilter = vm::setFilter)
                }
                if (overdue.isNotEmpty()) {
                    item(key = "h-overdue") { SectionHeader("Overdue", overdue.size, statusColours(SlotStatus.Overdue).fg, Modifier.padding(horizontal = 16.dp)) }
                    items(overdue, key = { "o-" + it.key }) { s -> androidx.compose.foundation.layout.Box(motionItem()) { Card(s, tick, onOpenTask) { actionFor = it } } }
                }
                item(key = "h-today") { SectionHeader(if (isToday) "Today" else UkTime.relative(ui.date), todo.size, modifier = Modifier.padding(horizontal = 16.dp)) }
                if (todo.isEmpty()) item(key = "empty") {
                    if (!ui.loadedOnce && ui.refreshing) Box(Modifier.fillMaxWidth().height(120.dp))
                    else if (ui.board.total == 0) EmptyState("🌤️", "Nothing due", if (isToday) "A clear day. Add something, or enjoy it." else "Nothing scheduled for ${UkTime.shortDate(ui.date)}.")
                    else EmptyState("🎉", "All done for today.", "Every tick box ticked. Nice work.")
                }
                items(todo, key = { "t-" + it.key }) { s -> androidx.compose.foundation.layout.Box(motionItem()) { Card(s, tick, onOpenTask) { actionFor = it } } }
                // Ticked items fold away under "Done today (n)" so what's left stays on top.
                if (done.isNotEmpty()) {
                    item(key = "h-done") {
                        Row(Modifier.fillMaxWidth().clickable { showDone = !showDone }, verticalAlignment = Alignment.CenterVertically) {
                            SectionHeader((if (isToday) "Done today" else "Done") + " (${done.size})" + if (showDone) "  ▴" else "  ▾", null, statusColours(SlotStatus.Done).fg, Modifier.padding(horizontal = 16.dp))
                        }
                    }
                    if (showDone) items(done, key = { "d-" + it.key }) { s -> androidx.compose.foundation.layout.Box(motionItem()) { Card(s, tick, onOpenTask) { actionFor = it } } }
                }
                val upcoming = ui.board.upcoming
                if (isToday && upcoming.isNotEmpty()) {
                    item(key = "h-up") { SectionHeader("Coming up", upcoming.size, modifier = Modifier.padding(horizontal = 16.dp)) }
                    items(upcoming, key = { "u-" + it.key }) { s -> androidx.compose.foundation.layout.Box(motionItem()) { Card(s, tick, onOpenTask, showDate = true, swipe = false) { actionFor = it } } }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { onAdd(ui.date.toString()) },
            expanded = fabExpanded,
            icon = { Icon(Icons.Rounded.Add, null) },
            text = { Text("Add") },
            containerColor = Aurora.Violet, contentColor = Aurora.OnAccent, shape = CircleShape,
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    actionFor?.let { s ->
        SlotActionsSheet(s, onDismiss = { actionFor = null }, onSnooze = { m -> vm.snooze(s, m); actionFor = null }, onHandOver = { handOverFor = s; actionFor = null })
    }
    handOverFor?.let { s ->
        HandOverSheet(s.title, ui.people, s.ownerId, s.dueDate, onDismiss = { handOverFor = null }) { to, until, perm ->
            vm.handOver(s, to, until, perm); handOverFor = null
        }
    }
    if (pickDate) DatePick(ui.date, { pickDate = false }) { vm.setDate(it) }
}

@Composable
private fun Card(s: Slot, tick: (Slot) -> Unit, onOpen: (Slot) -> Unit, showDate: Boolean = false, swipe: Boolean = true, onSwipeLeft: (Slot) -> Unit) {
    TaskCard(
        slot = s, onToggle = tick, onOpen = onOpen, onSwipeLeft = if (swipe && !s.completed) onSwipeLeft else null,
        showDate = showDate, modifier = Modifier.padding(horizontal = 16.dp, vertical = 5.dp).animateContentSize(),
    )
}

@Composable
private fun Header(ui: TodayUi, isToday: Boolean, onNotifications: () -> Unit, onKitchen: () -> Unit, onPrev: () -> Unit, onNext: () -> Unit, onPickDate: () -> Unit, onToday: () -> Unit) {
    val progress = if (ui.board.total == 0) 0f else ui.board.done.toFloat() / ui.board.total
    val animated by animateFloatAsState(progress, spring(dampingRatio = 0.7f), label = "progress")
    Column(Modifier.statusBarsPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("${UkTime.greeting()}${ui.meName.takeIf { it.isNotBlank() }?.let { ", ${it.substringBefore(' ')}" } ?: ""}", style = MaterialTheme.typography.bodyMedium, color = Aurora.Muted)
                Text("When The F Is", style = MaterialTheme.typography.headlineSmall)
                uk.georgehall.whenthefis.ui.components.SyncStatusLine(MaterialTheme.typography.labelSmall, Aurora.Muted)
            }
            if (ui.pending > 0) Icon(Icons.Rounded.CloudOff, "${ui.pending} changes waiting to sync", tint = Aurora.Muted, modifier = Modifier.padding(end = 4.dp).size(20.dp))
            IconButton(onClick = onKitchen) { Icon(Icons.Rounded.Kitchen, "Kitchen display", tint = Aurora.Ink) }
            IconButton(onClick = onNotifications) {
                BadgedBox(badge = { if (ui.unread > 0) Badge(containerColor = Aurora.Pink) { Text(if (ui.unread > 99) "99+" else "${ui.unread}") } }) {
                    Icon(Icons.Rounded.Notifications, "Notifications", tint = Aurora.Ink)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        AuroraBanner(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onPrev, modifier = Modifier.size(32.dp)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, "Previous day", tint = Aurora.OnBanner) }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(onClick = onPickDate).padding(horizontal = 6.dp, vertical = 2.dp)) {
                        Text(if (isToday) "Today" else UkTime.relative(ui.date), style = MaterialTheme.typography.labelLarge, color = Aurora.OnBanner.copy(alpha = .85f))
                        Text(UkTime.longDate(ui.date), style = MaterialTheme.typography.titleLarge.copy(fontSize = 21.sp, lineHeight = 25.sp), color = Aurora.OnBanner, maxLines = 2)
                    }
                    if (!isToday) Text("Today", color = Aurora.OnBanner, style = MaterialTheme.typography.labelLarge, modifier = Modifier.clip(CircleShape).background(Aurora.OnBanner.copy(alpha = .22f)).clickable(onClick = onToday).padding(horizontal = 12.dp, vertical = 6.dp))
                    IconButton(onClick = onNext, modifier = Modifier.size(32.dp)) { Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, "Next day", tint = Aurora.OnBanner) }
                }
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    uk.georgehall.whenthefis.ui.components.RollingNumber(ui.board.done, MaterialTheme.typography.displaySmall, Aurora.OnBanner)
                    Text(" / ${ui.board.total} done", style = MaterialTheme.typography.titleMedium, color = Aurora.OnBanner.copy(alpha = .9f), modifier = Modifier.padding(bottom = 6.dp))
                    Spacer(Modifier.weight(1f))
                    val left = ui.board.total - ui.board.done
                    androidx.compose.animation.AnimatedContent(
                        when { ui.board.total == 0 -> "Clear day"; left == 0 -> "All done ✨"; else -> "$left to go" },
                        transitionSpec = { uk.georgehall.whenthefis.ui.theme.Motion.fadeThrough() }, label = "left",
                    ) { label ->
                        Text(label, color = Aurora.OnBanner, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(bottom = 8.dp))
                    }
                }
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { animated }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(CircleShape),
                    color = Aurora.OnBanner, trackColor = Aurora.OnBanner.copy(alpha = .3f), drawStopIndicator = {},
                )
            }
        }
    }
}

@Composable
private fun FilterRow(ui: TodayUi, onFilter: (PersonFilter) -> Unit) {
    Row(Modifier.fillMaxWidth().background(Aurora.Canvas.copy(alpha = .97f)).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        LazyRow(Modifier.weight(1f), contentPadding = PaddingValues(start = 16.dp, end = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            item { SelectPill("Me", ui.filter == PersonFilter.Me, { onFilter(PersonFilter.Me) }) }
            item { SelectPill("Household", ui.filter == PersonFilter.Shared, { onFilter(PersonFilter.Shared) }) }
            items(ui.people.filter { it.id != ui.meId }, key = { it.id }) { p ->
                SelectPill(p.name.substringBefore(' '), ui.filter == PersonFilter.Of(p.id), { onFilter(PersonFilter.Of(p.id)) }, dot = p.colour)
            }
            item { SelectPill("Everyone", ui.filter == PersonFilter.Everyone, { onFilter(PersonFilter.Everyone) }) }
        }
        Row(Modifier.padding(end = 16.dp).clip(CircleShape).background(Aurora.VioletWash).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Text("${ui.board.done}/${ui.board.total} done", style = MaterialTheme.typography.labelLarge, color = Aurora.Violet)
        }
    }
}

