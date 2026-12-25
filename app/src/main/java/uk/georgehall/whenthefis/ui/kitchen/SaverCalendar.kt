package uk.georgehall.whenthefis.ui.kitchen

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import uk.georgehall.whenthefis.ui.theme.colourFor
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** Maps a fraction of the 16:9 slide to the screen, the way ContentScale.Crop draws it. */
internal data class ScreenRect(val x: Dp, val y: Dp, val w: Dp, val h: Dp)

internal fun areaOnScreen(f: uk.georgehall.whenthefis.data.remote.AreaFraction, screenW: Dp, screenH: Dp): ScreenRect {
    val drawnW = maxOf(screenW.value, screenH.value * 16f / 9f)
    val drawnH = drawnW * 9f / 16f
    val ox = (screenW.value - drawnW) / 2f
    val oy = (screenH.value - drawnH) / 2f
    var x = ox + f.x * drawnW; var y = oy + f.y * drawnH
    var w = f.width * drawnW; var h = f.height * drawnH
    // The slow Ken Burns zoom moves the picture a little, so keep a margin inside the space.
    val ix = w * 0.06f; val iy = h * 0.06f
    x += ix; y += iy; w -= 2 * ix; h -= 2 * iy
    // And never off the screen (a 16:10 tablet trims the slide's edges).
    val margin = 16f
    val l = x.coerceIn(margin, screenW.value - margin); val t = y.coerceIn(margin, screenH.value - margin)
    val r = (x + w).coerceIn(l, screenW.value - margin); val b = (y + h).coerceIn(t, screenH.value - margin)
    return ScreenRect(l.dp, t.dp, (r - l).dp, (b - t).dp)
}

/**
 * The calendar on the screensaver, sized to whatever space the photo leaves: a month grid with a dot on days
 * that have something, or an upcoming list. Everything scales from the space it's given, so it fits a small
 * corner as well as half the screen.
 */
@Composable
internal fun SaverCalendar(lines: List<CalendarLine>, today: LocalDate, month: Boolean, opacity: Float, modifier: Modifier = Modifier) {
    BoxWithConstraints(modifier.clip(RoundedCornerShape(22.dp)).background(Color.Black.copy(alpha = opacity)).border(1.dp, Color.White.copy(alpha = .12f), RoundedCornerShape(22.dp))) {
        if (month) MonthGrid(lines, today, maxWidth, maxHeight) else Upcoming(lines, today, maxWidth, maxHeight)
    }
}

@Composable
private fun MonthGrid(lines: List<CalendarLine>, today: LocalDate, w: Dp, h: Dp) {
    val density = LocalDensity.current
    val pad = min(w, h) * 0.06f
    val cell = min((w - pad * 2) / 7, (h - pad * 2) / 8.2f)
    val font = with(density) { (cell * 0.42f).toSp() }
    val first = today.withDayOfMonth(1)
    val lead = first.dayOfWeek.value - 1 // Monday first
    val weeks = (lead + today.lengthOfMonth() + 6) / 7
    val byDay = lines.groupBy { it.date }
    Column(Modifier.fillMaxSize().padding(pad), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            today.month.getDisplayName(TextStyle.FULL, Locale.UK) + " " + today.year,
            color = Color.White, fontFamily = HeadFont, fontWeight = FontWeight.Bold, fontSize = font * 1.35f, maxLines = 1,
            modifier = Modifier.height(cell * 1.2f),
        )
        Row {
            listOf("M", "T", "W", "T", "F", "S", "S").forEach {
                Box(Modifier.size(cell, cell * 0.8f), contentAlignment = Alignment.Center) { Text(it, color = Color.White.copy(alpha = .6f), fontSize = font * 0.85f, fontWeight = FontWeight.SemiBold) }
            }
        }
        for (week in 0 until weeks) Row {
            for (dow in 0 until 7) {
                val n = week * 7 + dow - lead + 1
                Box(Modifier.size(cell), contentAlignment = Alignment.Center) {
                    if (n in 1..today.lengthOfMonth()) {
                        val d = first.withDayOfMonth(n)
                        val isToday = d == today
                        val items = byDay[d].orEmpty()
                        Box(
                            Modifier.size(cell * 0.86f).clip(CircleShape).background(if (isToday) Color.White else Color.Transparent),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                "$n", fontSize = font, fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium,
                                color = when { isToday -> Color.Black; d < today -> Color.White.copy(alpha = .4f); else -> Color.White },
                            )
                        }
                        if (items.isNotEmpty()) Row(Modifier.align(Alignment.BottomCenter).padding(bottom = cell * 0.04f), horizontalArrangement = Arrangement.spacedBy(cell * 0.05f)) {
                            items.take(3).forEach { l ->
                                Box(Modifier.size(cell * 0.11f).clip(CircleShape).background(l.colour?.let(::colourFor) ?: if (l.isEvent) Color(0xFFFFD166) else Color.White.copy(alpha = .7f)))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Upcoming(lines: List<CalendarLine>, today: LocalDate, w: Dp, h: Dp) {
    val density = LocalDensity.current
    val pad = min(w, h) * 0.07f
    val row = min((h - pad * 2) / 7.5f, w / 10f)
    val font = with(density) { (row * 0.5f).toSp() }
    // Day headings and items each take a row; show as many as fit.
    val rowsFit = (((h - pad * 2) / row) - 1.6f).toInt().coerceAtLeast(1)
    val out = mutableListOf<Pair<LocalDate, CalendarLine?>>()
    var lastDay: LocalDate? = null
    for (l in lines.filter { it.date >= today }) {
        if (l.date != lastDay) { if (out.size + 2 > rowsFit) break; out += l.date to null; lastDay = l.date }
        if (out.size + 1 > rowsFit) break
        out += l.date to l
    }
    Column(Modifier.fillMaxSize().padding(pad)) {
        Text("Coming up", color = Color.White, fontFamily = HeadFont, fontWeight = FontWeight.Bold, fontSize = font * 1.35f, maxLines = 1, modifier = Modifier.height(row * 1.4f))
        if (out.isEmpty()) Text("Nothing in the diary", color = Color.White.copy(alpha = .7f), fontSize = font)
        out.forEach { (d, l) ->
            if (l == null) {
                Text(
                    dayLabel(d, today).uppercase(Locale.UK), color = Color.White.copy(alpha = .6f), fontSize = font * 0.8f,
                    fontWeight = FontWeight.Bold, letterSpacing = font * 0.06f, maxLines = 1,
                    modifier = Modifier.height(row).padding(top = row * 0.25f),
                )
            } else Row(Modifier.fillMaxWidth().height(row), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(row * 0.28f).clip(CircleShape).background(l.colour?.let(::colourFor) ?: if (l.isEvent) Color(0xFFFFD166) else Color.White.copy(alpha = .6f)))
                Spacer(Modifier.width(row * 0.3f))
                Text(
                    l.time ?: "All day", color = Color.White.copy(alpha = .8f), fontSize = font * 0.9f, maxLines = 1,
                    textAlign = TextAlign.Start, modifier = Modifier.width(row * 2.4f),
                )
                Text(
                    l.title, color = if (l.isEvent) Color.White else Color.White.copy(alpha = .85f), fontSize = font,
                    fontWeight = if (l.isEvent) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private val dayFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)

private fun dayLabel(d: LocalDate, today: LocalDate) = when (d) {
    today -> "Today"
    today.plusDays(1) -> "Tomorrow"
    else -> d.format(dayFmt)
}
