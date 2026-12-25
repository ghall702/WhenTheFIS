package uk.georgehall.whenthefis.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Notes
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Undo
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.domain.Slot
import uk.georgehall.whenthefis.domain.SlotStatus
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.colourFor
import uk.georgehall.whenthefis.ui.theme.statusColours
import uk.georgehall.whenthefis.ui.theme.Themes
import uk.georgehall.whenthefis.ui.theme.CardShape
import uk.georgehall.whenthefis.ui.theme.DoneColour
import uk.georgehall.whenthefis.ui.theme.themedCard
import androidx.compose.ui.graphics.compositeOver

/**
 * One tick box on the checklist. Swipe right to complete (or undo), swipe left for snooze / hand over.
 * Tapping the circle ticks; tapping the card opens the task.
 */
@Composable
fun TaskCard(
    slot: Slot,
    onToggle: (Slot) -> Unit,
    onOpen: (Slot) -> Unit,
    onSwipeLeft: ((Slot) -> Unit)?,
    modifier: Modifier = Modifier,
    showDate: Boolean = false,
) {
    val haptics = rememberHaptics()
    val currentSlot by rememberUpdatedState(slot)
    val density = LocalDensity.current
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { v ->
            when (v) {
                SwipeToDismissBoxValue.StartToEnd -> { if (currentSlot.completed) haptics.undo() else haptics.complete(); onToggle(currentSlot) }
                SwipeToDismissBoxValue.EndToStart -> { haptics.tick(); onSwipeLeft?.invoke(currentSlot) }
                else -> Unit
            }
            false // always spring back; the list itself reflects the new state
        },
        positionalThreshold = { with(density) { 96.dp.toPx() } },
    )

    SwipeToDismissBox(
        state = state,
        modifier = modifier,
        enableDismissFromEndToStart = onSwipeLeft != null,
        backgroundContent = {
            val dir = state.dismissDirection
            val reached = state.targetValue != SwipeToDismissBoxValue.Settled
            LaunchedEffect(reached) { if (reached) haptics.threshold() }
            val (bg, icon, label, align) = when (dir) {
                SwipeToDismissBoxValue.StartToEnd -> if (slot.completed)
                    Quad(Color(0xFF8A8D99), Icons.Rounded.Undo, "Undo", Alignment.CenterStart)
                else Quad(Color(0xFF22A06B), Icons.Rounded.TaskAlt, "Done", Alignment.CenterStart)
                SwipeToDismissBoxValue.EndToStart -> Quad(Aurora.VioletLight, Icons.Rounded.Snooze, "Snooze · Hand over", Alignment.CenterEnd)
                else -> Quad(Color.Transparent, Icons.Rounded.Check, "", Alignment.Center)
            }
            val iconScale by animateFloatAsState(if (reached) 1.25f else 0.9f, spring(Spring.DampingRatioMediumBouncy, Spring.StiffnessMedium), label = "icon")
            Box(Modifier.fillMaxSize().clip(CardShape).background(bg).padding(horizontal = 22.dp), contentAlignment = align) {
                if (dir != SwipeToDismissBoxValue.Settled) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (dir == SwipeToDismissBoxValue.EndToStart) Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge)
                    Icon(icon, null, tint = Color.White, modifier = Modifier.graphicsLayer { scaleX = iconScale; scaleY = iconScale })
                    if (dir == SwipeToDismissBoxValue.StartToEnd) Text(label, color = Color.White, style = MaterialTheme.typography.labelLarge)
                }
            }
        },
    ) {
        CardBody(slot, showDate, onToggle = { onToggle(slot) }, onOpen = { onOpen(slot) })
    }
}

private data class Quad(val a: Color, val b: androidx.compose.ui.graphics.vector.ImageVector, val c: String, val d: Alignment)

@Composable
private fun CardBody(slot: Slot, showDate: Boolean, onToggle: () -> Unit, onOpen: () -> Unit) {
    val sc = statusColours(slot.status)
    val bounce = remember { Animatable(1f) }
    val first = remember { booleanArrayOf(true) }
    LaunchedEffect(slot.completed) {
        if (first[0]) { first[0] = false; return@LaunchedEffect }
        bounce.snapTo(0.95f)
        bounce.animateTo(1f, spring(dampingRatio = 0.38f, stiffness = Spring.StiffnessMediumLow))
    }
    val bg by animateColorAsState(if (slot.completed) sc.bg else if (slot.status == SlotStatus.Todo) Aurora.Card else sc.bg.copy(alpha = .55f).compositeOver(Aurora.Card), label = "bg")
    val accent = colourFor(slot.categoryColour ?: slot.ownerColour)

    val theme = Themes.current
    val shape = CardShape
    val overdueEdge = slot.status == SlotStatus.Overdue && !slot.completed
    Surface(
        shape = shape,
        color = bg,
        border = if (theme.borderWidth > 0.dp || overdueEdge) BorderStroke(maxOf(theme.borderWidth, 1.dp), if (overdueEdge) sc.fg.copy(alpha = .35f) else Aurora.Border) else null,
        modifier = Modifier.fillMaxWidth().graphicsLayer { scaleX = bounce.value; scaleY = bounce.value }.themedCard(shape),
    ) {
        Row(Modifier.clickable(onClick = onOpen).padding(start = 0.dp, end = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(5.dp).height(64.dp).background(accent.copy(alpha = if (slot.completed) .35f else 1f)))
            Spacer(Modifier.width(10.dp))
            if (slot.isGoodStuff) Box(Modifier.size(30.dp), contentAlignment = Alignment.Center) {
                Icon(androidx.compose.material.icons.Icons.Rounded.Favorite, "The Good Stuff", tint = Aurora.Violet, modifier = Modifier.size(24.dp))
            } else CheckCircle(slot.completed, sc.fg, onToggle)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f).padding(vertical = 12.dp)) {
                Text(
                    slot.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    color = if (slot.completed) Aurora.Muted else Aurora.Ink,
                    textDecoration = if (slot.completed) TextDecoration.LineThrough else null,
                )
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (showDate) MetaText(UkTime.relative(UkTime.parse(slot.dueDate)), Icons.Rounded.Event)
                    slot.dueTime?.let { MetaText(it.take(5), Icons.Rounded.Schedule) }
                    when (slot.kind) {
                        "appointment" -> MetaText(if (slot.isGoodStuff) "Good Stuff" else "Appt", Icons.Rounded.Event)
                        "deadline" -> MetaText("Deadline", Icons.Rounded.Flag)
                    }
                    slot.owner?.let { Chip(it, slot.ownerColour) }
                    slot.categoryName?.let { Chip(it, slot.categoryColour) }
                }
                val extra = buildList {
                    if (slot.completed && slot.completedBy != null) add("Done by ${slot.completedBy}")
                    else if (slot.status != SlotStatus.Todo && slot.status != SlotStatus.Done) add(statusText(slot.status))
                    slot.waitingOn?.let { add("Waiting on $it") }
                    if (slot.steps.isNotEmpty()) add("${slot.steps.size} step${if (slot.steps.size == 1) "" else "s"}")
                }
                if (extra.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(extra.joinToString(" · "), style = MaterialTheme.typography.bodySmall, color = if (slot.completed) Aurora.Muted else sc.fg, maxLines = 1)
                }
            }
            if (slot.pending) Icon(Icons.Rounded.CloudUpload, "Waiting to sync", Modifier.size(16.dp), tint = Aurora.Muted.copy(alpha = .6f))
            else if (slot.waitingOn != null) Icon(Icons.Rounded.HourglassTop, null, Modifier.size(16.dp), tint = statusColours(SlotStatus.Waiting).fg)
            else if (!slot.notes.isNullOrBlank()) Icon(Icons.AutoMirrored.Rounded.Notes, null, Modifier.size(16.dp), tint = Aurora.Muted.copy(alpha = .6f))
        }
    }
}

fun statusText(s: SlotStatus) = when (s) {
    SlotStatus.Done -> "Done"
    SlotStatus.Overdue -> "Overdue"
    SlotStatus.DueSoon -> "Due soon"
    SlotStatus.Waiting -> "Waiting for"
    SlotStatus.Todo -> "To do"
    SlotStatus.NotDue -> "Not due today"
}

private fun Color.compositeOverWhite(): Color = Color(
    red = red * alpha + (1 - alpha), green = green * alpha + (1 - alpha), blue = blue * alpha + (1 - alpha), alpha = 1f,
)

@Composable
private fun MetaText(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(13.dp), tint = Aurora.Muted)
        Spacer(Modifier.width(3.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = Aurora.Muted)
    }
}

/** Round tick boxes, except in the square-cornered themes. */
private val CheckShape: androidx.compose.ui.graphics.Shape get() = if (Themes.current.radius < 4.dp) RoundedCornerShape(3.dp) else CircleShape

@Composable
fun CheckCircle(checked: Boolean, colour: Color, onClick: () -> Unit, size: Int = 30) {
    val haptics = rememberHaptics()
    val done = DoneColour
    val fill by animateColorAsState(if (checked) done else Color.Transparent, label = "fill")
    Box(
        Modifier.size(44.dp).clip(CircleShape).clickable {
            if (checked) haptics.undo() else haptics.complete()
            onClick()
        }.semantics { contentDescription = if (checked) "Mark not done" else "Mark done" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(size.dp).clip(CheckShape).background(fill)
                .border(2.dp, if (checked) done else colour.copy(alpha = .45f).takeIf { colour != Aurora.Muted } ?: Aurora.Muted.copy(alpha = .45f), CheckShape),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedVisibility(checked, enter = scaleIn(spring(dampingRatio = 0.35f, stiffness = Spring.StiffnessMedium)), exit = scaleOut()) {
                Icon(Icons.Rounded.Check, null, tint = uk.georgehall.whenthefis.ui.theme.OnStrong, modifier = Modifier.size((size - 10).dp))
            }
        }
    }
}

