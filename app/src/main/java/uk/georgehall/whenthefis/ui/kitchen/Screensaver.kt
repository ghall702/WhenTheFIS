package uk.georgehall.whenthefis.ui.kitchen

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import uk.georgehall.whenthefis.core.UkTime
import uk.georgehall.whenthefis.data.repo.countdown
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.Motion
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateContentSize

private const val SLIDE_MS = 12_000L

/**
 * The kitchen display at rest: the household's slideshow (or the theme's colours when there are no photos),
 * a big clock, the next job with a dot when any were missed, and the Good Stuff countdowns chosen for the kitchen.
 * Everything drifts a little each minute so nothing burns into the screen. A tap anywhere wakes it.
 */
@Composable
fun Screensaver(ui: KitchenUi, saver: SaverData, onWake: () -> Unit) {
    BackHandler(onBack = onWake)
    var index by remember { mutableIntStateOf(0) }
    val slides = saver.slides
    LaunchedEffect(slides.size) {
        while (slides.size > 1) { delay(SLIDE_MS); index = (index + 1) % slides.size }
    }
    // Slow drift against burn-in: a few dp each minute, gliding rather than jumping.
    val minute = ui.now.hour * 60 + ui.now.minute
    val dx by androidx.compose.animation.core.animateDpAsState(((minute % 7 - 3) * 6).dp, tween(8000, easing = Motion.Emphasized), label = "dx")
    val dy by androidx.compose.animation.core.animateDpAsState(((minute % 5 - 2) * 6).dp, tween(8000, easing = Motion.Emphasized), label = "dy")
    // Words arrive a beat after the picture.
    var shown by remember { androidx.compose.runtime.mutableStateOf(false) }
    LaunchedEffect(Unit) { delay(500); shown = true }

    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onWake)
            .semantics { contentDescription = "Screensaver. Tap to wake." },
    ) {
        if (slides.isEmpty()) {
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Aurora.Pink, Aurora.Violet, Aurora.Sky))).graphicsLayer { alpha = .55f })
        } else {
            Crossfade(index.coerceIn(0, slides.lastIndex), animationSpec = tween(2200, easing = Motion.Emphasized), label = "slide") { i ->
                // Ken Burns: each slide slowly zooms and pans, alternating direction so no two feel the same.
                val t = rememberInfiniteTransition(label = "kenburns")
                val p by t.animateFloat(0f, 1f, infiniteRepeatable(tween(SLIDE_MS.toInt() + 4000, easing = LinearEasing), RepeatMode.Reverse), label = "p")
                val dir = if (i % 2 == 0) 1f else -1f
                AsyncImage(
                    (slides.getOrNull(i) ?: slides.first()).url, null,
                    Modifier.fillMaxSize().graphicsLayer {
                        val z = 1.04f + 0.07f * p
                        scaleX = z; scaleY = z
                        translationX = dir * (p - 0.5f) * size.width * 0.03f
                        translationY = (p - 0.5f) * size.height * 0.02f
                    },
                    contentScale = ContentScale.Crop,
                )
            }
        }
        // Soft shade at the bottom so the words read over any photo.
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.45f to Color.Transparent, 1f to Color.Black.copy(alpha = .7f))))

        androidx.compose.animation.AnimatedVisibility(
            shown,
            enter = androidx.compose.animation.fadeIn(tween(900, easing = Motion.EmphasizedDecelerate)) +
                androidx.compose.animation.slideInVertically(tween(900, easing = Motion.EmphasizedDecelerate)) { it / 24 },
        ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // The calendar sits in the space the server found on this photo, so it never covers faces or the subject.
            val prefs = ui.prefs
            val area = slides.getOrNull(index.coerceIn(0, (slides.size - 1).coerceAtLeast(0)))?.area ?: DefaultCalendarArea
            val rect = areaOnScreen(area, maxWidth, maxHeight)
            val calRight = area.x + area.width / 2 > 0.5f
            if (prefs.calendar) {
                val spec = tween<androidx.compose.ui.unit.Dp>(2200, easing = Motion.Emphasized)
                val cx by androidx.compose.animation.core.animateDpAsState(rect.x, spec, label = "cx")
                val cy by androidx.compose.animation.core.animateDpAsState(rect.y, spec, label = "cy")
                val cw by androidx.compose.animation.core.animateDpAsState(rect.w, spec, label = "cw")
                val ch by androidx.compose.animation.core.animateDpAsState(rect.h, spec, label = "ch")
                SaverCalendar(
                    saver.calendar, ui.date, prefs.calendarMonth, prefs.calendarOpacity,
                    Modifier.offset(cx, cy).size(cw, ch),
                )
            }
            // The clock and countdowns move to the other side from the calendar.
            val clockAlign = if (prefs.calendar && !calRight) Alignment.BottomEnd else Alignment.BottomStart
            val countAlign = if (prefs.calendar && calRight) Alignment.TopStart else Alignment.TopEnd
        BoxWithConstraints(Modifier.fillMaxSize().padding(40.dp).offset(dx, dy)) {
            val big = maxWidth > 700.dp
            Column(Modifier.align(clockAlign), horizontalAlignment = if (clockAlign == Alignment.BottomEnd) Alignment.End else Alignment.Start) {
                // Each digit rolls up on its own when it changes, like a split-flap clock but softer.
                Row {
                    "%02d:%02d".format(ui.now.hour, ui.now.minute).forEachIndexed { i, ch ->
                        androidx.compose.animation.AnimatedContent(
                            ch, label = "digit$i",
                            transitionSpec = {
                                (androidx.compose.animation.slideInVertically(tween(600, easing = Motion.EmphasizedDecelerate)) { it / 2 } + androidx.compose.animation.fadeIn(tween(600))) togetherWith
                                    (androidx.compose.animation.slideOutVertically(tween(400, easing = Motion.EmphasizedAccelerate)) { -it / 2 } + androidx.compose.animation.fadeOut(tween(300)))
                            },
                        ) { c -> Text(c.toString(), color = Color.White, fontFamily = HeadFont, fontWeight = FontWeight.Bold, fontSize = if (big) 120.sp else 76.sp, lineHeight = if (big) 120.sp else 76.sp) }
                    }
                }
                Text(UkTime.longDate(ui.date), color = Color.White.copy(alpha = .9f), fontSize = if (big) 28.sp else 20.sp)
                saver.next?.let { n ->
                    Spacer(Modifier.size(16.dp))
                    Row(
                        Modifier.animateContentSize(Motion.settle()).then(
                        Modifier.clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = .45f)).padding(horizontal = 16.dp, vertical = 10.dp)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (saver.missed > 0) {
                            Box(Modifier.size(12.dp).clip(CircleShape).background(Color(0xFFFF8A65)))
                            Spacer(Modifier.width(10.dp))
                        }
                        Text(
                            "Next: $n" + if (saver.missed > 0) " · ${saver.missed} missed" else "",
                            color = Color.White, fontSize = if (big) 22.sp else 17.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = if (big) 640.dp else 320.dp),
                        )
                    }
                }
            }
            if (saver.countdowns.isNotEmpty()) Column(Modifier.align(countAlign), horizontalAlignment = if (countAlign == Alignment.TopEnd) Alignment.End else Alignment.Start, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                saver.countdowns.take(3).forEachIndexed { i, c ->
                    // Countdowns float in one after another.
                    var on by remember(c.title) { androidx.compose.runtime.mutableStateOf(false) }
                    LaunchedEffect(c.title) { delay(700L + i * 220L); on = true }
                    androidx.compose.animation.AnimatedVisibility(
                        on,
                        enter = androidx.compose.animation.fadeIn(tween(700, easing = Motion.EmphasizedDecelerate)) +
                            androidx.compose.animation.slideInHorizontally(tween(700, easing = Motion.EmphasizedDecelerate)) { it / 5 },
                    ) {
                    Column(
                        Modifier.clip(RoundedCornerShape(18.dp)).background(Color.Black.copy(alpha = .45f)).padding(horizontal = 18.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.End,
                    ) {
                        Text(countdown(c.daysUntil), color = Color.White, fontFamily = HeadFont, fontWeight = FontWeight.Bold, fontSize = if (big) 30.sp else 22.sp)
                        Text(c.title, color = Color.White.copy(alpha = .9f), fontSize = if (big) 18.sp else 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 320.dp))
                    }
                    }
                }
            }
        }
        }
        }
    }
}
