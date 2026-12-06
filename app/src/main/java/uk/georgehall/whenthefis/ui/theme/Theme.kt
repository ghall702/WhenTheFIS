package uk.georgehall.whenthefis.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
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

object Aurora {
    val Canvas = Color(0xFFF5F3FF)
    val CanvasSoft = Color(0xFFFAF8FF)
    val Violet = Color(0xFF7C3AED)
    val VioletLight = Color(0xFF8B5CF6)
    val VioletWash = Color(0xFFEDE9FE)
    val Pink = Color(0xFFF472B6)
    val Sky = Color(0xFF38BDF8)
    val Border = Color(0xFFE4E4E7)
    val Ink = Color(0xFF1E1B2E)
    val Body = Color(0xFF474459)
    val Muted = Color(0xFF6B6880)
    val Card = Color.White

    val Banner = Brush.linearGradient(listOf(Pink, VioletLight, Sky))
    val BannerSoft = Brush.linearGradient(listOf(Pink.copy(alpha = .18f), VioletLight.copy(alpha = .14f), Sky.copy(alpha = .18f)))
    val Background = Brush.verticalGradient(listOf(CanvasSoft, Canvas))
}

/** Status colours from the web app (done / overdue / due soon / waiting / not due). */
data class StatusColours(val fg: Color, val bg: Color)

fun statusColours(s: SlotStatus): StatusColours = when (s) {
    SlotStatus.Done -> StatusColours(Color(0xFF2E8B57), Color(0xFFE3F5EA))
    SlotStatus.Overdue -> StatusColours(Color(0xFFC2362B), Color(0xFFFDECEA))
    SlotStatus.DueSoon -> StatusColours(Color(0xFFB7791F), Color(0xFFFCF3DA))
    SlotStatus.Waiting -> StatusColours(Color(0xFF2B6CD4), Color(0xFFE7EFFB))
    SlotStatus.Todo -> StatusColours(Aurora.Muted, Aurora.Card)
    SlotStatus.NotDue -> StatusColours(Color(0xFF858896), Color(0xFFF0F0F4))
}

/** Person/category colour names used by the server (teal, indigo, slate, amber, rose, green) or a hex value. */
fun colourFor(name: String?): Color = when (name?.lowercase()) {
    "teal" -> Color(0xFF2B6CD4)
    "indigo" -> Color(0xFFE0622A)
    "slate" -> Color(0xFF7C3AED)
    "amber" -> Color(0xFFB7791F)
    "rose" -> Color(0xFFBE3A5C)
    "green" -> Color(0xFF2F7D4A)
    null, "" -> Color(0xFF7C3AED)
    else -> runCatching { Color(android.graphics.Color.parseColor(if (name.startsWith("#")) name else "#$name")) }.getOrDefault(Color(0xFF7C3AED))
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

private val typography = Typography(
    displaySmall = TextStyle(fontFamily = Poppins, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 38.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = Poppins, fontWeight = FontWeight.SemiBold, fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontFamily = Poppins, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.2).sp),
    titleLarge = TextStyle(fontFamily = Poppins, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.1).sp),
    titleSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    labelMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)

private val colours = lightColorScheme(
    primary = Aurora.Violet,
    onPrimary = Color.White,
    primaryContainer = Aurora.VioletWash,
    onPrimaryContainer = Color(0xFF3B1785),
    secondary = Aurora.VioletLight,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF1ECFF),
    onSecondaryContainer = Color(0xFF3B1785),
    tertiary = Aurora.Sky,
    background = Aurora.Canvas,
    onBackground = Aurora.Ink,
    surface = Aurora.Card,
    onSurface = Aurora.Ink,
    surfaceVariant = Color(0xFFF3F1FA),
    onSurfaceVariant = Aurora.Muted,
    surfaceContainer = Color(0xFFF7F5FD),
    surfaceContainerLow = Aurora.CanvasSoft,
    surfaceContainerHigh = Color(0xFFF1EEFB),
    surfaceContainerHighest = Color(0xFFEAE6F7),
    outline = Aurora.Border,
    outlineVariant = Color(0xFFEDEBF3),
    error = Color(0xFFC2362B),
)

private val shapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun AuroraTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colours, typography = typography, shapes = shapes, content = content)
}
