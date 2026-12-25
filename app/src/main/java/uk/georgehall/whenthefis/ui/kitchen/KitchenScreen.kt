package uk.georgehall.whenthefis.ui.kitchen

import androidx.compose.material.icons.rounded.Event

import uk.georgehall.whenthefis.ui.theme.Motion

import androidx.compose.ui.graphics.graphicsLayer

import androidx.compose.ui.draw.drawBehind

import android.app.Activity
import uk.georgehall.whenthefis.ui.theme.motionItem
import java.time.LocalDate
import kotlinx.coroutines.delay
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.material.icons.rounded.Slideshow
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.rounded.Favorite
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
import uk.georgehall.whenthefis.ui.theme.themedBackground
import uk.georgehall.whenthefis.ui.theme.Themes
import uk.georgehall.whenthefis.ui.theme.Texture
import uk.georgehall.whenthefis.ui.theme.CardShape
import uk.georgehall.whenthefis.ui.theme.OnStrong
import uk.georgehall.whenthefis.ui.theme.themedCard
import androidx.compose.ui.graphics.compositeOver
import uk.georgehall.whenthefis.ui.theme.colourFor
import uk.georgehall.whenthefis.ui.theme.statusColours

private val DoneGreen: Color get() = uk.georgehall.whenthefis.ui.theme.DoneColour
internal val HeadFont get() = Themes.current.head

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
    val saverData by vm.saver.collectAsStateWithLifecycle()
    // While this screen is open it's a display: keep checking for changes, and rest overnight.
    androidx.compose.runtime.DisposableEffect(Unit) { vm.setDisplayOpen(true); onDispose { vm.setDisplayOpen(false) } }
    var resting by rememberSaveable { mutableStateOf(false) }
    // Bumped on every touch; the screensaver starts after the chosen minutes without one.
    var lastTouch by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val minutes = ui.prefs.screensaverMinutes
    LaunchedEffect(lastTouch, minutes, resting, showPrefs) {
        if (minutes <= 0 || resting || showPrefs) return@LaunchedEffect
        delay(minutes * 60_000L)
        resting = true
    }
    LaunchedEffect(resting) { if (resting) vm.loadSaver() }
    // While resting, keep the photos and countdowns fresh (links expire; days tick over).
    LaunchedEffect(resting) { while (resting) { delay(10 * 60_000L); vm.loadSaver() } }

    KeepAwakeAndImmersive(ui.prefs.keepAwake || resting)
    BackHandler(onBack = onBack)
    LaunchedEffect(ui.error) {
        ui.error?.let { snackbar.showSnackbar(it); vm.clearError() }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().themedBackground()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) { awaitPointerEvent(PointerEventPass.Initial); lastTouch = System.currentTimeMillis() }
                }
            }
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val landscape = maxWidth > maxHeight
        val compact = maxWidth < 480.dp || maxHeight < 420.dp
        val showSwitcher = !landscape || maxHeight >= 480.dp
        Column(Modifier.fillMaxSize()) {
            KitchenHeader(ui, landscape, compact = compact, onRefresh = { vm.refresh() }, onPrefs = { showPrefs = true }, onRest = { resting = true }, onBack = onBack)
            KitchenColumns(
                ui, scale, showSwitcher,
                modifier = Modifier.weight(1f).fillMaxWidth().onSizeChanged { columnHeightPx = it.height },
                onToggle = tick,
            )
        }
    }

    // The screensaver fades in slowly over the board and lifts away quickly when touched.
    androidx.compose.animation.AnimatedVisibility(
        resting,
        enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(1200, easing = uk.georgehall.whenthefis.ui.theme.Motion.Emphasized)),
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(380, easing = uk.georgehall.whenthefis.ui.theme.Motion.EmphasizedAccelerate)) +
            androidx.compose.animation.scaleOut(androidx.compose.animation.core.tween(380), targetScale = 1.04f),
    ) {
        Screensaver(ui, saverData) { resting = false; lastTouch = System.currentTimeMillis() }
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
private fun KitchenHeader(ui: KitchenUi, landscape: Boolean, compact: Boolean, onRefresh: () -> Unit, onPrefs: () -> Unit, onRest: () -> Unit, onBack: () -> Unit) {
    val pct = if (ui.total == 0) 0f else ui.done.toFloat() / ui.total
    val animated by animateFloatAsState(pct, spring(dampingRatio = 0.8f), label = "kitchen-progress")
    val time = "%02d:%02d".format(ui.now.hour, ui.now.minute)

    val dateBlock: @Composable (Modifier) -> Unit = { m ->
        Column(m) {
            Text(if (compact) UkTime.shortDate(ui.date) else UkTime.longDate(ui.date), fontFamily = HeadFont, fontWeight = FontWeight.Bold, fontSize = if (compact) 19.sp else if (landscape) 26.sp else 22.sp, lineHeight = if (compact) 22.sp else 30.sp, color = Aurora.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (compact) time else "When The F Is · $time") + if (ui.pending > 0) " · ${ui.pending} to sync" else "", style = MaterialTheme.typography.bodyMedium, color = Aurora.Muted, maxLines = 1)
            uk.georgehall.whenthefis.ui.components.SyncStatusLine(MaterialTheme.typography.labelSmall, Aurora.Muted)
        }
    }
    val progress: @Composable (Modifier) -> Unit = { m ->
        Row(m, verticalAlignment = Alignment.CenterVertically) {
            Row {
                val st = androidx.compose.ui.text.TextStyle(fontFamily = HeadFont, fontWeight = FontWeight.Bold, fontSize = 24.sp)
                uk.georgehall.whenthefis.ui.components.RollingNumber(ui.done, st, Aurora.Ink)
                Text(" / ${ui.total}", style = st, color = Aurora.Ink)
            }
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
            HeaderButton(onRest, "Screensaver", compact) { Icon(Icons.Rounded.Slideshow, null, tint = Aurora.Violet) }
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
                        color = if (visible) OnStrong else colour,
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
    val theme = Themes.current
    val shape = CardShape
    val columnBg = when {
        theme.texture == Texture.Wood -> theme.accentWash
        theme.dark -> colour.copy(alpha = .10f).compositeOver(theme.card)
        else -> colour.copy(alpha = .09f).compositeOver(theme.card)
    }
    Column(
        modifier.themedCard(shape).clip(shape).background(columnBg)
            .then(if (theme.borderWidth > 0.dp) Modifier.border(theme.borderWidth, Aurora.Border, shape) else Modifier),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp * scale, vertical = 8.dp * scale)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(c.name, fontFamily = HeadFont, fontWeight = FontWeight.Bold, fontSize = (22 * scale).sp, color = colour, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("${c.done} of ${c.total}", fontSize = (13 * scale).sp, color = Aurora.Muted, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height((5 * scale).coerceAtLeast(4f).dp).clip(CircleShape).background(colour))
        }
        if (c.overdue.isEmpty() && c.today.isEmpty() && c.later.isEmpty()) {
            Text(
                if (c.total > 0) "All done for today. 🎉" else if (ui.prefs.ahead == KitchenAhead.Today) "Nothing today" else "Nothing ${ui.prefs.ahead.label.lowercase()}",
                fontSize = (15 * scale).sp, color = Aurora.Muted, modifier = Modifier.padding(14.dp * scale),
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 8.dp, end = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy((CARD_GAP_DP * scale).dp),
            ) {
                items(c.overdue, key = { "o" + it.key }) {  androidx.compose.foundation.layout.Box(motionItem()) {KitchenCard(it, scale, overdue = true, onToggle, leaves = !ui.prefs.showDone) } }
                items(c.today, key = { it.key }) {  androidx.compose.foundation.layout.Box(motionItem()) {KitchenCard(it, scale, overdue = false, onToggle, leaves = !ui.prefs.showDone) } }
                if (c.later.isNotEmpty() && c.overdue.isEmpty() && c.today.isEmpty()) item(key = "nothing-today") {
                    Text(if (c.total > 0) "All done for today. 🎉" else "Nothing today", fontSize = (14 * scale).sp, color = Aurora.Muted, modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp))
                }
                c.later.forEach { (day, slots) ->
                    item(key = "d$day") { DayHeader(day, ui.date, scale) }
                    items(slots, key = { "l" + it.key + day }) {  androidx.compose.foundation.layout.Box(motionItem()) {KitchenCard(it, scale, overdue = false, onToggle, leaves = !ui.prefs.showDone) } }
                }
            }
        }
    }
}

/** A calendar event on the kitchen display: a date tile, the title, and "Calendar · Sat 27 Dec · 14:00". No tick. */
@Composable
private fun EventCard(s: Slot, scale: Float) {
    val theme = Themes.current
    val accent = colourFor(s.categoryColour ?: s.ownerColour)
    val cardShape = RoundedCornerShape(minOf(16.dp * scale.coerceAtMost(1.3f), theme.radius))
    val date = runCatching { UkTime.parse(s.dueDate) }.getOrNull()
    Row(
        Modifier.fillMaxWidth().themedCard(cardShape).clip(cardShape)
            .background(Aurora.VioletWash.copy(alpha = .55f).compositeOver(Aurora.Card))
            .border(maxOf(1.dp, theme.borderWidth.coerceAtMost(2.5.dp)), Aurora.Violet.copy(alpha = .35f), cardShape)
            .semantics(mergeDescendants = true) {}
            .padding(CARD_PAD_DP.dp * scale),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Little tear-off calendar tile: month on top, day number underneath.
        val tile = (44 * scale).dp
        Column(
            Modifier.width(tile).clip(RoundedCornerShape((10 * scale).dp)).background(Aurora.Card)
                .border(1.dp, Aurora.Violet.copy(alpha = .3f), RoundedCornerShape((10 * scale).dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().background(accent.takeIf { s.categoryColour != null } ?: Aurora.Violet), contentAlignment = Alignment.Center) {
                Text(
                    date?.month?.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.UK)?.uppercase().orEmpty(),
                    fontSize = (9.5f * scale).sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1,
                )
            }
            Text(
                date?.dayOfMonth?.toString().orEmpty(), fontFamily = HeadFont, fontWeight = FontWeight.Bold,
                fontSize = (19 * scale).sp, lineHeight = (22 * scale).sp, color = Aurora.Ink,
                modifier = Modifier.padding(vertical = (2 * scale).dp),
            )
        }
        Spacer(Modifier.width((12 * scale).dp))
        Column(Modifier.weight(1f)) {
            Text(
                s.title, fontSize = (TITLE_SP * scale).sp, lineHeight = (TITLE_SP * scale * 1.2f).sp, fontWeight = FontWeight.SemiBold,
                color = Aurora.Ink, maxLines = 3, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Event, null, tint = Aurora.Violet, modifier = Modifier.size((META_SP * scale * 1.25f).dp))
                Spacer(Modifier.width(4.dp))
                Text(
                    listOfNotNull(
                        "Calendar",
                        date?.let { UkTime.shortDate(it) },
                        UkTime.hhmm(s.dueTime) ?: "All day",
                        s.categoryName,
                    ).joinToString(" · "),
                    fontSize = (META_SP * scale).sp, color = Aurora.Violet, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun DayHeader(day: LocalDate, today: LocalDate, scale: Float) {
    val label = if (day == today.plusDays(1)) "Tomorrow" else UkTime.shortDate(day)
    Text(
        label, fontFamily = HeadFont, fontWeight = FontWeight.Bold, fontSize = (15 * scale).sp, color = Aurora.Ink,
        modifier = Modifier.padding(start = 6.dp, top = (10 * scale).dp, bottom = 2.dp),
    )
}

@Composable
private fun KitchenCard(s: Slot, scale: Float, overdue: Boolean, onToggle: (Slot) -> Unit, leaves: Boolean = true) {
    // A calendar event (an appointment) isn't something to tick: it gets its own calendar box instead.
    if (s.kind == "appointment" && !s.isGoodStuff) { EventCard(s, scale); return }
    val haptics = rememberHaptics()
    // The moment a job becomes done: the card glows, the tick pops, sparkles burst from it, then (when done jobs
    // are hidden) it floats up and fades away while the list closes the gap underneath.
    val party = remember(s.key) { androidx.compose.animation.core.Animatable(if (s.completed) 1f else 0f) }
    var wasDone by remember(s.key) { androidx.compose.runtime.mutableStateOf(s.completed) }
    LaunchedEffect(s.completed) {
        if (s.completed && !wasDone) {
            party.snapTo(0f)
            party.animateTo(1f, androidx.compose.animation.core.tween(CELEBRATE_MS.toInt() - 80, easing = androidx.compose.animation.core.LinearEasing))
        } else if (!s.completed) party.snapTo(0f)
        wasDone = s.completed
    }
    val t = party.value
    val celebrating = s.completed && t < 1f
    fun seg(a: Float, b: Float) = ((t - a) / (b - a)).coerceIn(0f, 1f)
    val glow = if (celebrating) (if (t < 0.25f) seg(0f, 0.25f) else 1f - seg(0.25f, 0.75f)) else 0f
    val pop = if (celebrating) { val x = seg(0f, 0.3f); 1f + 0.35f * kotlin.math.sin(x * Math.PI).toFloat() } else 1f
    val out = if (celebrating && leaves) Motion.EmphasizedAccelerate.transform(seg(0.58f, 1f)) else 0f
    val accent = colourFor(s.categoryColour ?: s.ownerColour)
    val theme = Themes.current
    val bg by animateColorAsState(
        if (s.completed) statusColours(SlotStatus.Done).bg.copy(alpha = .6f).compositeOver(Aurora.Card)
        else if (overdue) statusColours(SlotStatus.Overdue).bg.copy(alpha = .7f).compositeOver(Aurora.Card) else Aurora.Card,
        label = "card-bg",
    )
    val ring by animateColorAsState(if (s.completed) DoneGreen else Aurora.Muted.copy(alpha = .45f), label = "ring")
    val cardShape = RoundedCornerShape(minOf(16.dp * scale.coerceAtMost(1.3f), theme.radius))
    val circle = (30 * scale).dp
    Row(
        Modifier.fillMaxWidth()
            .graphicsLayer {
                alpha = 1f - out
                val sc = 1f - 0.06f * out
                scaleX = sc; scaleY = sc
                translationY = -18.dp.toPx() * out
            }
            .themedCard(cardShape).clip(cardShape).background(bg)
            .drawBehind { if (glow > 0f) drawRect(DoneGreen.copy(alpha = 0.28f * glow)) }
            .border(maxOf(1.dp, theme.borderWidth.coerceAtMost(2.5.dp)), if (overdue && !s.completed) statusColours(SlotStatus.Overdue).fg.copy(alpha = .35f) else Aurora.Border, cardShape)
            .then(
                // A Good Stuff plan is something to look forward to: it never needs a tick.
                if (s.isGoodStuff) Modifier
                else Modifier.clickable(role = Role.Checkbox, onClickLabel = if (s.completed) "Mark not done" else "Mark done") {
                    if (s.completed) haptics.undo() else haptics.complete()
                    onToggle(s)
                },
            )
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
        if (s.isGoodStuff) {
            Icon(Icons.Rounded.Favorite, "The Good Stuff", tint = Aurora.Violet, modifier = Modifier.size(circle * 0.8f))
            return@Row
        }
        Box(
            Modifier.size(circle)
                .drawBehind {
                    // Sparkles: a ring of little stars flying out from the tick and fading.
                    if (celebrating) {
                        val burst = seg(0f, 0.55f)
                        val fade = 1f - seg(0.2f, 0.6f)
                        if (fade > 0f) for (i in 0 until 12) {
                            val ang = (i / 12f) * 2f * Math.PI.toFloat() + 0.3f
                            val dist = size.minDimension * (0.55f + 1.1f * Motion.EmphasizedDecelerate.transform(burst)) * (if (i % 2 == 0) 1f else 0.75f)
                            val c = center + androidx.compose.ui.geometry.Offset(kotlin.math.cos(ang) * dist, kotlin.math.sin(ang) * dist)
                            val r = size.minDimension * (if (i % 3 == 0) 0.09f else 0.06f) * (1f - 0.5f * burst)
                            val colour = listOf(DoneGreen, Color(0xFFFFD166), Color(0xFFFF8FB1), Color(0xFF8EC5FF))[i % 4]
                            drawCircle(colour.copy(alpha = fade), r, c)
                        }
                    }
                }
                .graphicsLayer { scaleX = pop; scaleY = pop }
                .clip(if (theme.radius < 4.dp) RoundedCornerShape(3.dp) else CircleShape).background(if (s.completed) DoneGreen else Color.Transparent).border((2 * scale.coerceAtLeast(1f)).dp, ring, if (theme.radius < 4.dp) RoundedCornerShape(3.dp) else CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (s.completed) Icon(Icons.Rounded.Check, null, tint = OnStrong, modifier = Modifier.size(circle * 0.7f))
        }
    }
}

@Composable
private fun DisplayPrefs(p: KitchenPrefs, columnHeightDp: Float, vm: KitchenViewModel) {
    Column(Modifier.fillMaxWidth().verticalScroll(androidx.compose.foundation.rememberScrollState()).navigationBarsPadding().padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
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
                    Text(s.label, fontFamily = HeadFont, fontWeight = FontWeight.Bold, fontSize = (11 + 3 * s.ordinal).coerceAtMost(20).sp, color = if (selected) Aurora.OnAccent else Aurora.Violet)
                }
            }
        }
        if (columnHeightDp > 0) {
            val fits = ((columnHeightDp - 60f * p.size.scale) / cardHeightDp(p.size.scale)).toInt().coerceAtLeast(1)
            Spacer(Modifier.height(8.dp))
            Text("About $fits jobs fit in each column at this size", style = MaterialTheme.typography.bodyMedium, color = Aurora.Violet)
        }
        Spacer(Modifier.height(20.dp))
        Text("How far ahead", style = MaterialTheme.typography.titleSmall, color = Aurora.Ink)
        Text("Today's jobs always come first. Further ahead adds the days after, up to the end of the week, month or year.", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            KitchenAhead.entries.forEach { a ->
                val selected = p.ahead == a
                Box(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (selected) Aurora.Violet else Aurora.VioletWash)
                        .clickable(role = Role.RadioButton) { vm.setAhead(a) },
                    contentAlignment = Alignment.Center,
                ) { Text(a.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Aurora.OnAccent else Aurora.Violet, maxLines = 1) }
            }
        }
        Spacer(Modifier.height(20.dp))
        PrefSwitch("Show done jobs", "Ticked jobs stay at the bottom of each column", p.showDone, vm::setShowDone)
        PrefSwitch("Show missed jobs", "Overdue jobs from earlier days go at the top", p.showOverdue, vm::setShowOverdue)
        PrefSwitch("Keep screen awake", "The screen won't sleep while the kitchen display is open", p.keepAwake, vm::setKeepAwake)
        Spacer(Modifier.height(12.dp))
        val refreshingPhotos by vm.refreshingPhotos.collectAsStateWithLifecycle()
        val photosMessage by vm.photosMessage.collectAsStateWithLifecycle()
        uk.georgehall.whenthefis.ui.components.GhostPillButton(
            if (refreshingPhotos) "Refreshing photos…" else "Refresh screensaver photos", { vm.refreshPhotos() },
            Modifier.fillMaxWidth(), icon = Icons.Rounded.Refresh,
        )
        photosMessage?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Aurora.Violet, modifier = Modifier.padding(top = 6.dp, start = 4.dp)) }
        Spacer(Modifier.height(16.dp))
        Text("Screensaver", style = MaterialTheme.typography.titleSmall, color = Aurora.Ink)
        Text("Shows your slideshow photos, the time and what's next after a while without a touch. Tap to wake it.", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(5 to "5 min", 15 to "15 min", 30 to "30 min", 60 to "1 hour", 0 to "Never").forEach { (m, label) ->
                val selected = p.screensaverMinutes == m
                Box(
                    Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(14.dp))
                        .background(if (selected) Aurora.Violet else Aurora.VioletWash)
                        .clickable(role = Role.RadioButton) { vm.setScreensaverMinutes(m) },
                    contentAlignment = Alignment.Center,
                ) { Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Aurora.OnAccent else Aurora.Violet, maxLines = 1) }
            }
        }
        Spacer(Modifier.height(12.dp))
        PrefSwitch("Calendar on the screensaver", "Placed on each photo where it won't cover faces, pets or what the picture is of", p.calendar, vm::setCalendar)
        if (p.calendar) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(false to "Coming up", true to "Month").forEach { (m, label) ->
                    val selected = p.calendarMonth == m
                    Box(
                        Modifier.weight(1f).height(44.dp).clip(RoundedCornerShape(14.dp))
                            .background(if (selected) Aurora.Violet else Aurora.VioletWash)
                            .clickable(role = Role.RadioButton) { vm.setCalendarMonth(m) },
                        contentAlignment = Alignment.Center,
                    ) { Text(label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = if (selected) Aurora.OnAccent else Aurora.Violet, maxLines = 1) }
                }
            }
            PrefSwitch(
                "Include jobs", if (p.calendarMonth) "Days with jobs get a dot too, not just calendar events" else "List jobs alongside calendar events, not just events",
                p.calendarTasks, vm::setCalendarTasks,
            )
            Text("Background: ${(p.calendarOpacity * 100).toInt()}%", style = MaterialTheme.typography.titleSmall, color = Aurora.Ink, modifier = Modifier.padding(top = 4.dp))
            Text("Lower lets more of the photo show through.", style = MaterialTheme.typography.bodySmall, color = Aurora.Muted)
            androidx.compose.material3.Slider(
                p.calendarOpacity, vm::setCalendarOpacity, valueRange = 0.1f..0.9f, steps = 7,
                colors = androidx.compose.material3.SliderDefaults.colors(thumbColor = Aurora.Violet, activeTrackColor = Aurora.Violet),
            )
        }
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
