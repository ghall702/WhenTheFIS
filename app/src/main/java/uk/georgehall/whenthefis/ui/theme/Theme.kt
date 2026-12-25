package uk.georgehall.whenthefis.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.georgehall.whenthefis.R
import uk.georgehall.whenthefis.domain.SlotStatus

/** The current theme's colours, by their original Aurora names, so every screen follows the chosen theme. */
object Aurora {
    private val t get() = Themes.current
    val Canvas get() = t.canvas
    val CanvasSoft get() = t.canvasSoft
    val Violet get() = t.accent
    val VioletLight get() = t.accentLight
    val VioletWash get() = t.accentWash
    val OnAccent get() = t.onAccent
    val Pink get() = t.banner.first()
    val Sky get() = t.banner.last()
    val Border get() = t.border
    val Ink get() = t.ink
    val Body get() = t.body
    val Muted get() = t.muted
    val Card get() = t.card
    val OnBanner get() = t.onBanner

    val Banner: Brush get() = if (t.banner.size == 1) androidx.compose.ui.graphics.SolidColor(t.banner[0]) else Brush.linearGradient(t.banner)
    val BannerSoft get() = Brush.linearGradient(t.banner.map { it.copy(alpha = .18f) } + (if (t.banner.size == 1) listOf(t.banner[0].copy(alpha = .18f)) else emptyList()))
    val Background get() = Brush.verticalGradient(listOf(CanvasSoft, Canvas))
}

/** The theme's background: its canvas colour, plus maple planks for the wood theme. */
fun Modifier.themedBackground(): Modifier = drawBehind {
    val t = Themes.current
    drawRect(Brush.verticalGradient(listOf(t.canvasSoft, t.canvas)))
    if (t.texture == Texture.Wood) drawWoodGrain(size)
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawWoodGrain(size: Size) {
    val grain = Color(0x12784B23)
    var y = 0f
    var i = 0
    while (y < size.height) {
        drawLine(grain, Offset(0f, y), Offset(size.width, y + ((i * 7) % 5 - 2)), strokeWidth = 1f)
        y += 5.dp.toPx() + (i % 3)
        i++
    }
    val seam = Color(0x1F5A3719)
    val plank = 150.dp.toPx()
    var x = plank
    while (x < size.width) { drawLine(seam, Offset(x, 0f), Offset(x, size.height), strokeWidth = 2.dp.toPx()); x += plank }
}

/** Card look for the current theme: rounded corners, border, and a solid offset shadow where the theme has one. */
fun Modifier.themedCard(shape: Shape = RoundedCornerShape(Themes.current.radius)): Modifier {
    val t = Themes.current
    val shadow = t.hardShadow ?: return this
    return drawBehind {
        val o = t.shadowOffset.toPx()
        val outline = shape.createOutline(size.copy(), layoutDirection, this)
        translate(o, o) { drawOutline(outline, shadow) }
    }
}

/** Status colours from the web app (done / overdue / due soon / waiting / not due). */
data class StatusColours(val fg: Color, val bg: Color)

fun statusColours(s: SlotStatus): StatusColours = if (Themes.current.dark) when (s) {
    SlotStatus.Done -> StatusColours(Color(0xFF7FD9A4), Color(0xFF7FD9A4).copy(alpha = .14f).compositeOver(Aurora.Card))
    SlotStatus.Overdue -> StatusColours(Color(0xFFFF9A8A), Color(0xFFFF9A8A).copy(alpha = .14f).compositeOver(Aurora.Card))
    SlotStatus.DueSoon -> StatusColours(Color(0xFFF2C66D), Color(0xFFF2C66D).copy(alpha = .14f).compositeOver(Aurora.Card))
    SlotStatus.Waiting -> StatusColours(Color(0xFF8FB8FF), Color(0xFF8FB8FF).copy(alpha = .14f).compositeOver(Aurora.Card))
    SlotStatus.Todo -> StatusColours(Aurora.Muted, Aurora.Card)
    SlotStatus.NotDue -> StatusColours(Aurora.Muted, Aurora.Card)
} else when (s) {
    SlotStatus.Done -> StatusColours(Color(0xFF2E8B57), Color(0xFFE3F5EA))
    SlotStatus.Overdue -> StatusColours(Color(0xFFC2362B), Color(0xFFFDECEA))
    SlotStatus.DueSoon -> StatusColours(Color(0xFFB7791F), Color(0xFFFCF3DA))
    SlotStatus.Waiting -> StatusColours(Color(0xFF2B6CD4), Color(0xFFE7EFFB))
    SlotStatus.Todo -> StatusColours(Aurora.Muted, Aurora.Card)
    SlotStatus.NotDue -> StatusColours(Color(0xFF858896), Color(0xFFF0F0F4))
}

/** Tick colour: green on light themes, a brighter green on dark ones. */
val DoneColour: Color get() = if (Themes.current.dark) Color(0xFF5FCF8E) else Color(0xFF22A06B)

/** Ticks and labels drawn on top of [DoneColour] or a person's colour. */
val OnStrong: Color get() = if (Themes.current.dark) Themes.current.canvas else Color.White

/** Person/category colour names used by the server (teal, indigo, slate, amber, rose, green) or a hex value. */
fun colourFor(name: String?): Color {
    val p = Themes.current.people
    return when (name?.lowercase()) {
        "slate" -> p[0]
        "teal" -> p[1]
        "indigo" -> p[2]
        "amber" -> p[3]
        "rose" -> p[4]
        "green" -> p[5]
        null, "" -> p[0]
        else -> runCatching { Color(android.graphics.Color.parseColor(if (name.startsWith("#")) name else "#$name")) }.getOrDefault(p[0])
    }
}

val PALETTE = listOf("slate", "teal", "indigo", "amber", "rose", "green")

val Poppins = FontFamily(
    Font(R.font.poppins_regular, FontWeight.Normal),
    Font(R.font.poppins_medium, FontWeight.Medium),
    Font(R.font.poppins_semibold, FontWeight.SemiBold),
    Font(R.font.poppins_bold, FontWeight.Bold),
)

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private fun inter(w: Int) = Font(R.font.inter_var, FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))

val Inter = FontFamily(inter(400), inter(500), inter(600), inter(700))

private fun typographyFor(t: AppTheme): Typography {
    val h = t.head
    val b = t.bodyFont
    val hw = t.headWeight
    return Typography(
        displaySmall = TextStyle(fontFamily = h, fontWeight = hw, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
        headlineMedium = TextStyle(fontFamily = h, fontWeight = hw, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.4).sp),
        headlineSmall = TextStyle(fontFamily = h, fontWeight = hw, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
        titleLarge = TextStyle(fontFamily = h, fontWeight = hw, fontSize = 20.sp, lineHeight = 26.sp),
        titleMedium = TextStyle(fontFamily = b, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.1).sp),
        titleSmall = TextStyle(fontFamily = b, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
        bodyLarge = TextStyle(fontFamily = b, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 23.sp),
        bodyMedium = TextStyle(fontFamily = b, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = TextStyle(fontFamily = b, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
        labelLarge = TextStyle(fontFamily = b, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
        labelMedium = TextStyle(fontFamily = b, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
        labelSmall = TextStyle(fontFamily = b, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
    )
}

private fun coloursFor(t: AppTheme) = (if (t.dark) darkColorScheme() else lightColorScheme()).copy(
    primary = t.accent,
    onPrimary = t.onAccent,
    primaryContainer = t.accentWash,
    onPrimaryContainer = t.ink,
    secondary = t.accentLight,
    onSecondary = t.onAccent,
    secondaryContainer = t.accentWash,
    onSecondaryContainer = t.ink,
    tertiary = t.banner.last(),
    background = t.canvas,
    onBackground = t.ink,
    surface = t.card,
    onSurface = t.ink,
    surfaceVariant = t.accentWash.copy(alpha = .5f).compositeOver(t.card),
    onSurfaceVariant = t.muted,
    surfaceContainer = t.card,
    surfaceContainerLow = t.canvasSoft,
    surfaceContainerHigh = t.card,
    surfaceContainerHighest = t.accentWash.copy(alpha = .6f).compositeOver(t.card),
    surfaceContainerLowest = t.card,
    outline = t.border,
    outlineVariant = t.border.copy(alpha = .6f),
    error = if (t.dark) Color(0xFFFF9A8A) else Color(0xFFC2362B),
)

private fun shapesFor(t: AppTheme): Shapes {
    fun r(d: Float) = RoundedCornerShape(minOf(d.dp, t.radius + 4.dp))
    return Shapes(extraSmall = r(8f), small = r(12f), medium = r(16f), large = r(24f), extraLarge = r(28f))
}

/** Card / pill shapes from the current theme. */
val CardShape: Shape get() = RoundedCornerShape(Themes.current.radius)
val PillShape: Shape get() = if (Themes.current.isRound) androidx.compose.foundation.shape.CircleShape else RoundedCornerShape(Themes.current.pill)

@Composable
fun AuroraTheme(content: @Composable () -> Unit) {
    val t = Themes.current
    val typography = remember(t) { typographyFor(t) }
    val colours = remember(t) { coloursFor(t) }
    val shapes = remember(t) { shapesFor(t) }
    MaterialTheme(colorScheme = colours, typography = typography, shapes = shapes, content = content)
}
