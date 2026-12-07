package uk.georgehall.whenthefis.ui.kitchen

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.derivedStateOf
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.domain.Slot
import uk.georgehall.whenthefis.domain.SlotStatus
import uk.georgehall.whenthefis.ui.LocalSnackbar
import uk.georgehall.whenthefis.ui.components.rememberHaptics
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.Poppins
import uk.georgehall.whenthefis.ui.theme.colourFor
import uk.georgehall.whenthefis.ui.theme.statusColours

private val DoneGreen = Color(0xFF22A06B)

/** Base (size M) metrics; everything scales with the chosen display size. */
private const val TITLE_SP = 19f
private const val META_SP = 13f
private const val CARD_PAD_DP = 12f
private const val CARD_GAP_DP = 8f
private const val MIN_COL_DP = 150f

/** Roughly how tall one job card is at this scale, used to say how many fit per column. */
private fun cardHeightDp(scale: Float): Float =
    (CARD_PAD_DP * 2 + TITLE_SP * 1.3f + META_SP * 1.4f + 4f) * scale + CARD_GAP_DP * scale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KitchenScreen(onBack: () -> Unit, vm: KitchenViewModel = hiltViewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val snackbar = LocalSnackbar.current
    // Kitchen display: asks "Who did this?" before ticking either/person tasks.
    val tick = uk.georgehall.whenthefis.ui.components.rememberTickGate(vm::toggle)
    var showPrefs by remember { mutableStateOf(false) }
    var columnHeightPx by remember { mutableIntStateOf(0) }
    val scale = ui.prefs.size.scale

    KeepAwakeAndImmersive(ui.prefs.keepAwake)
    BackHandler(onBack = onBack)
    LaunchedEffect(ui.error) {
        ui.error?.let { snackbar.showSnackbar(it); vm.clearError() }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Aurora.Background).windowInsetsPadding(WindowInsets.safeDrawing)) {
        val landscape = maxWidth > maxHeight
        val compact = maxWidth < 480.dp || maxHeight < 420.dp
        val showSwitcher = !landscape || maxHeight >= 480.dp
        Column(Modifier.fillMaxSize()) {
            KitchenHeader(ui, landscape, compact = compact, onRefresh = { vm.refresh() }, onPrefs = { showPrefs = true }, onBack = onBack)
            KitchenColumns(
                ui, scale, showSwitcher,
                modifier = Modifier.weight(1f).fillMaxWidth().onSizeChanged { columnHeightPx = it.height },
                onToggle = tick,
            )
        }
    }

    if (showPrefs) {
        val density = LocalDensity.current
        val heightDp = with(density) { columnHeightPx.toDp().value }
        ModalBottomSheet(onDismissRequest = { showPrefs = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Aurora.Card) {
            DisplayPrefs(ui.prefs, heightDp, vm)
        }
    }
}

@Composable
private fun KeepAwakeAndImmersive(keepAwake: Boolean) {
    val view = LocalView.current
    DisposableEffect(keepAwake) {
        view.keepScreenOn = keepAwake
        onDispose { view.keepScreenOn = false }
    }
    DisposableEffect(Unit) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }
}

@Composable
private fun KitchenHeader(ui: KitchenUi, landscape: Boolean, compact: Boolean, onRefresh: () -> Unit, onPrefs: () -> Unit, onBack: () -> Unit) {
    val pct = if (ui.total == 0) 0f else ui.done.toFloat() / ui.total
    val animated by animateFloatAsState(pct, spring(dampingRatio = 0.8f), label = "kitchen-progress")
    val time = "%02d:%02d".format(ui.now.hour, ui.now.minute)

    val dateBlock: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Text(if (compact) UkTime.shortDate(ui.date) else UkTime.longDate(ui.date), fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = if (compact) 19.sp else if (landscape) 26.sp else 22.sp, lineHeight = if (compact) 22.sp else 30.sp, color = Aurora.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (compact) time else "When The F Is · $time") + if (ui.pending > 0) " · ${ui.pending} to sync" else "", style = MaterialTheme.typography.bodyMedium, color = Aurora.Muted, maxLines = 1)
        }
    }
    val progress: @Composable (Modifier) -> Unit = { m ->
        Row(m, verticalAlignment = Alignment.CenterVertically) {
            Text("${ui.done} / ${ui.total}", fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = Aurora.Ink)
            Spacer(Modifier.width(12.dp))
            LinearProgressIndicator(
                progress = { animated },
                modifier = Modifier.weight(1f).height(12.dp).clip(CircleShape),
                color = DoneGreen, trackColor = Aurora.VioletWash, drawStopIndicator = {}, gapSize = 0.dp,
            )
        }
    }
    val buttons: @Composable () -> Unit = {
        Row(verticalAlignment = Alignment.CenterVertically) {
            HeaderButton(onRefresh, "Refresh", compact) {
                if (ui.refreshing) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.5.dp, color = Aurora.Violet)
                else Icon(Icons.Rounded.Refresh, null, tint = Aurora.Violet)
            }
            HeaderButton(onPrefs, "Display preferences", compact) { Icon(Icons.Rounded.Tune, null, tint = Aurora.Violet) }
            HeaderButton(onBack, "Close kitchen display", compact) { Icon(Icons.Rounded.Close, null, tint = Aurora.Ink) }
        }
    }

    Column(Modifier.fillMaxWidth().background(Aurora.Card.copy(alpha = .85f)).padding(horizontal = 16.dp, vertical = 10.dp)) {
        if (landscape) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                dateBlock(Modifier.weight(1.1f))
                Spacer(Modifier.width(16.dp))
                progress(Modifier.weight(1f))
                Spacer(Modifier.width(12.dp))
                buttons()
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                dateBlock(Modifier.weight(1f))
                buttons()
            }
            Spacer(Modifier.height(8.dp))
            progress(Modifier.fillMaxWidth())
        }
    }
    Box(Modifier.fillMaxWidth().height(3.dp).background(Aurora.Banner))
}

@Composable
private fun HeaderButton(onClick: () -> Unit, label: String, compact: Boolean, content: @Composable () -> Unit) {
    Box(
        Modifier.padding(start = if (compact) 4.dp else 6.dp).size(if (compact) 40.dp else 44.dp).clip(CircleShape).background(Aurora.VioletWash)
            .clickable(onClickLabel = label, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) { content() }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun KitchenColumns(ui: KitchenUi, scale: Float, showSwitcher: Boolean, modifier: Modifier, onToggle: (Slot) -> Unit) {
    BoxWithConstraints(modifier.padding(horizontal = 8.dp, vertical = 8.dp)) {
        val n = ui.columns.size.coerceAtLeast(1)
        val minCol = (MIN_COL_DP * scale.coerceAtMost(1.3f)).dp
        val fitAll = maxWidth / n >= minCol
        if (fitAll) {
            // Landscape (and wide portrait): every column side by side, equal width.
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ui.columns.forEach { c -> KitchenColumnView(c, ui, scale, Modifier.weight(1f).fillMaxHeight(), onToggle) }
            }
        } else {
            // Narrow portrait: as many whole columns as fit, swipe sideways for the rest.
            val perScreen = (maxWidth / minCol).toInt().coerceIn(1, n)
            val width: Dp = (maxWidth - 8.dp * (perScreen - 1)) / perScreen
            val state = rememberLazyListState()
            val scope = rememberCoroutineScope()
            Column(Modifier.fillMaxSize()) {
            // Column switcher, so it's obvious the other people are a swipe away.
            if (showSwitcher) LazyRow(Modifier.fillMaxWidth().padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(ui.columns.size) { i ->
                    val c = ui.columns[i]
                    val visible = i in state.firstVisibleItemIndex until state.firstVisibleItemIndex + perScreen
                    val colour = colourFor(c.colour)
                    Text(
                        "${c.name} ${c.done}/${c.total}",
                        fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1,
                        color = if (visible) Color.White else colour,
                        modifier = Modifier.clip(CircleShape).background(if (visible) colour else colour.copy(alpha = .12f))
                            .clickable { scope.launch { state.animateScrollToItem(i) } }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    )
                }
            }
            LazyRow(
                state = state, modifier = Modifier.weight(1f).fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                flingBehavior = rememberSnapFlingBehavior(state),
            ) {
                items(ui.columns, key = { it.id }) { c -> KitchenColumnView(c, ui, scale, Modifier.width(width).fillMaxHeight(), onToggle) }
            }
            }
        }
    }
}

@Composable
private fun KitchenColumnView(c: KitchenColumn, ui: KitchenUi, scale: Float, modifier: Modifier, onToggle: (Slot) -> Unit) {
    val colour = colourFor(c.colour)
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(Aurora.CanvasSoft.copy(alpha = .7f)).border(1.dp, Aurora.Border, RoundedCornerShape(20.dp))) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp * scale, vertical = 8.dp * scale)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(c.name, fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = (22 * scale).sp, color = colour, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${c.done} of ${c.total}", fontSize = (13 * scale).sp, color = Aurora.Muted, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height((5 * scale).coerceAtLeast(4f).dp).clip(CircleShape).background(colour))
        }
        if (c.overdue.isEmpty() && c.today.isEmpty()) {
            Text(if (c.total > 0) "All done 🎉" else "Nothing today", fontSize = (15 * scale).sp, color = Aurora.Muted, modifier = Modifier.padding(14.dp * scale))
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 8.dp, end = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy((CARD_GAP_DP * scale).dp),
            ) {
                items(c.overdue, key = { "o" + it.key }) { KitchenCard(it, scale, overdue = true, onToggle) }
                items(c.today, key = { it.key }) { KitchenCard(it, scale, overdue = false, onToggle) }
            }
        }
    }
}

@Composable
private fun KitchenCard(s: Slot, scale: Float, overdue: Boolean, onToggle: (Slot) -> Unit) {
    val haptics = rememberHaptics()
    val accent = colourFor(s.categoryColour ?: s.ownerColour)
    val bg by animateColorAsState(if (s.completed) Color(0xFFF0FAF4) else if (overdue) Color(0xFFFFF4F2) else Aurora.Card, label = "card-bg")
    val ring by animateColorAsState(if (s.completed) DoneGreen else Color(0xFFC9C6D6), label = "ring")
    val circle = (30 * scale).dp
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp * scale.coerceAtMost(1.3f))).background(bg)
            .border(1.dp, if (overdue && !s.completed) Color(0xFFF5C2BB) else Aurora.Border, RoundedCornerShape(16.dp * scale.coerceAtMost(1.3f)))
            .clickable(role = Role.Checkbox, onClickLabel = if (s.completed) "Mark not done" else "Mark done") {
                if (s.completed) haptics.undo() else haptics.complete()
                onToggle(s)
            }
            .padding(CARD_PAD_DP.dp * scale),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width((4 * scale).dp).height(circle).clip(CircleShape).background(accent))
        Spacer(Modifier.width((10 * scale).dp))
        Column(Modifier.weight(1f).alpha(if (s.completed) .6f else 1f)) {
            Text(
                s.title, fontSize = (TITLE_SP * scale).sp, lineHeight = (TITLE_SP * scale * 1.2f).sp, fontWeight = FontWeight.SemiBold, color = Aurora.Ink,
                textDecoration = if (s.completed) TextDecoration.LineThrough else null, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            val meta = buildList {
                if (overdue) add("Missed " + runCatching { UkTime.shortDate(UkTime.parse(s.dueDate)) }.getOrDefault(s.dueDate))
                UkTime.hhmm(s.dueTime)?.let { add(it) }
                if (s.completed) s.completedBy?.let { add("Done by ${it.substringBefore(' ')}") }
                else if (s.status == SlotStatus.Waiting) s.waitingOn?.let { add("Waiting on $it") }
                s.categoryName?.let { add(it) }
            }
            if (meta.isNotEmpty()) Text(
                meta.joinToString(" · "), fontSize = (META_SP * scale).sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (overdue && !s.completed) statusColours(SlotStatus.Overdue).fg else Aurora.Muted,
            )
        }
        Spacer(Modifier.width((10 * scale).dp))
        Box(
            Modifier.size(circle).clip(CircleShape).background(if (s.completed) DoneGreen else Color.Transparent).border((2 * scale.coerceAtLeast(1f)).dp, ring, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (s.completed) Icon(Icons.Rounded.Check, null, tint = Color.White, modifier = Modifier.size(circle * 0.7f))
        }
    }
}

@Composable
private fun DisplayPrefs(p: KitchenPrefs, columnHeightDp: Float, vm: KitchenViewModel) {
    Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
        Text("Display preferences", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))
        Text("Size", style = MaterialTheme.typography.titleSmall, color = Aurora.Ink)
        Text("Smaller fits more jobs in each column. Bigger is easier to read from across the room.", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KitchenSize.entries.forEach { s ->
                val selected = s == p.size
                Box(
                    Modifier.weight(1f).height(48.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (selected) Aurora.Violet else Aurora.VioletWash)
                        .clickable(role = Role.RadioButton) { vm.setSize(s) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(s.label, fontFamily = Poppins, fontWeight = FontWeight.Bold, fontSize = (11 + 3 * s.ordinal).coerceAtMost(20).sp, color = if (selected) Color.White else Aurora.Violet)
                }
            }
        }
        if (columnHeightDp > 0) {
            val fits = ((columnHeightDp - 60f * p.size.scale) / cardHeightDp(p.size.scale)).toInt().coerceAtLeast(1)
            Spacer(Modifier.height(8.dp))
            Text("About $fits jobs fit in each column at this size", style = MaterialTheme.typography.bodyMedium, color = Aurora.Violet)
        }
        Spacer(Modifier.height(20.dp))
        PrefSwitch("Show done jobs", "Ticked jobs stay at the bottom of each column", p.showDone, vm::setShowDone)
        PrefSwitch("Show missed jobs", "Overdue jobs from earlier days go at the top", p.showOverdue, vm::setShowOverdue)
        PrefSwitch("Keep screen awake", "The screen won't sleep while the kitchen display is open", p.keepAwake, vm::setKeepAwake)
    }
}

@Composable
private fun PrefSwitch(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable { onChange(!checked) }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Aurora.Ink)
            Text(body, style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        }
        Switch(checked, onChange, colors = SwitchDefaults.colors(checkedTrackColor = Aurora.Violet))
    }
}
