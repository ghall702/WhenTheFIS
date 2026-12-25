package uk.georgehall.whenthefis.ui.components

import androidx.compose.runtime.remember
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.ui.composed
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Icon
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.colourFor
import uk.georgehall.whenthefis.ui.theme.Themes
import uk.georgehall.whenthefis.ui.theme.CardShape
import uk.georgehall.whenthefis.ui.theme.PillShape
import uk.georgehall.whenthefis.ui.theme.themedCard

/** Deep violet pill call-to-action. */
@Composable
fun PillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, loading: Boolean = false, icon: ImageVector? = null) {
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Button(
        onClick = onClick, enabled = enabled && !loading, modifier = modifier.pressScale(press).height(52.dp), shape = PillShape, interactionSource = press,
        colors = ButtonDefaults.buttonColors(containerColor = Aurora.Violet, contentColor = Aurora.OnAccent),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 22.dp),
    ) {
        if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = Aurora.OnAccent, strokeWidth = 2.dp)
        else {
            if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun GhostPillButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, colour: Color = Aurora.Violet) {
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    OutlinedButton(onClick = onClick, modifier = modifier.pressScale(press).height(48.dp), shape = PillShape, interactionSource = press, border = BorderStroke(maxOf(1.dp, Themes.current.borderWidth.coerceAtMost(2.dp)), Aurora.Border),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = colour)) {
        if (icon != null) { Icon(icon, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)) }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** White rounded card with a hairline border. */
@Composable
fun AuroraCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, colour: Color = Aurora.Card, border: Color = Aurora.Border, content: @Composable () -> Unit) {
    val t = Themes.current
    val shape = CardShape
    val press = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Surface(
        modifier = modifier.then(if (onClick != null) Modifier.pressScale(press, 0.985f) else Modifier).themedCard(shape)
            .then(if (onClick != null) Modifier.clip(shape).clickable(interactionSource = press, indication = androidx.compose.material3.ripple(), onClick = onClick) else Modifier),
        shape = shape, color = colour,
        border = if (t.borderWidth > 0.dp) BorderStroke(t.borderWidth, border) else null, shadowElevation = 0.dp,
    ) { content() }
}

/** Pink → violet → sky banner with a slow aurora shimmer. */
@Composable
fun AuroraBanner(modifier: Modifier = Modifier, animated: Boolean = true, content: @Composable () -> Unit) {
    val theme = Themes.current
    val t = rememberInfiniteTransition(label = "aurora")
    val shift by t.animateFloat(0f, 1f, infiniteRepeatable(tween(9000), RepeatMode.Reverse), label = "shift")
    val x = if (animated && theme.bannerAnimated) shift * 600f else 0f
    val colours = if (theme.banner.size == 1) listOf(theme.banner[0], theme.banner[0]) else theme.banner
    val brush = Brush.linearGradient(
        colours,
        start = androidx.compose.ui.geometry.Offset(x - 200f, 0f),
        end = androidx.compose.ui.geometry.Offset(x + 900f, 500f),
    )
    val shape = RoundedCornerShape(minOf(28.dp, theme.radius + 6.dp))
    Box(
        modifier.themedCard(shape).clip(shape).background(brush)
            .then(if (theme.borderWidth > 0.dp && theme.hardShadow != null) Modifier.border(theme.borderWidth, theme.border, shape) else Modifier),
    ) { content() }
}

@Composable
fun ColourDot(colour: String?, size: Int = 10, modifier: Modifier = Modifier) {
    Box(modifier.size(size.dp).clip(CircleShape).background(colourFor(colour)))
}

@Composable
fun Avatar(name: String, colour: String?, size: Int = 32) {
    Box(Modifier.size(size.dp).clip(CircleShape).background(colourFor(colour).copy(alpha = .15f)), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), color = colourFor(colour), style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun Chip(text: String, colour: String? = null, modifier: Modifier = Modifier, fg: Color? = null, bg: Color? = null) {
    val c = fg ?: colourFor(colour)
    Row(
        modifier.clip(CircleShape).background(bg ?: c.copy(alpha = .1f)).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text, color = c, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
fun SectionHeader(title: String, count: Int? = null, colour: Color = Aurora.Muted, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = androidx.compose.ui.unit.TextUnit(1.2f, androidx.compose.ui.unit.TextUnitType.Sp)), color = colour)
        if (count != null) {
            Spacer(Modifier.width(8.dp))
            Text("$count", style = MaterialTheme.typography.labelMedium, color = colour.copy(alpha = .7f))
        }
    }
}

@Composable
fun EmptyState(emoji: String, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(modifier.fillMaxWidth().padding(vertical = 40.dp, horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(10.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Aurora.Muted, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(16.dp)); action() }
    }
}

/** Selectable pill used in filter rows and pickers. */
@Composable
fun SelectPill(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, dot: String? = null, leading: ImageVector? = null) {
    val bg = if (selected) Aurora.Violet else Aurora.Card
    val fg = if (selected) Aurora.OnAccent else Aurora.Ink
    val shape = PillShape
    val t = Themes.current
    Row(
        modifier.clip(shape).background(bg)
            .then(if (!selected) Modifier.border(maxOf(1.dp, t.borderWidth.coerceAtMost(2.dp)), Aurora.Border, shape) else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (leading != null) Icon(leading, null, Modifier.size(16.dp), tint = fg)
        if (dot != null) Box(Modifier.size(8.dp).clip(CircleShape).background(if (selected) Aurora.OnAccent else colourFor(dot)))
        Text(text, color = fg, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** Sinks a touch while pressed and springs back: the small give that makes a tap feel physical. */
fun Modifier.pressScale(source: androidx.compose.foundation.interaction.InteractionSource, pressed: Float = 0.96f): Modifier = composed {
    val down by source.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) pressed else 1f, spring(dampingRatio = 0.6f, stiffness = 600f), label = "press")
    graphicsLayer { scaleX = s; scaleY = s }
}

/** A number that rolls up or down to its new value instead of blinking. */
@Composable
fun RollingNumber(value: Int, style: androidx.compose.ui.text.TextStyle, color: Color, modifier: Modifier = Modifier) {
    androidx.compose.animation.AnimatedContent(
        value, modifier,
        transitionSpec = {
            val up = targetState > initialState
            (androidx.compose.animation.slideInVertically(tween(420, easing = uk.georgehall.whenthefis.ui.theme.Motion.EmphasizedDecelerate)) { if (up) it else -it } +
                androidx.compose.animation.fadeIn(tween(300))) togetherWith
                (androidx.compose.animation.slideOutVertically(tween(280, easing = uk.georgehall.whenthefis.ui.theme.Motion.EmphasizedAccelerate)) { if (up) -it else it } +
                    androidx.compose.animation.fadeOut(tween(200))) using androidx.compose.animation.SizeTransform(clip = true)
        },
        label = "number",
    ) { Text("$it", style = style, color = color) }
}

@Composable
fun Pressable(scale: Float, content: @Composable () -> Unit) {
    Box(Modifier.graphicsLayer { scaleX = scale; scaleY = scale }) { content() }
}
