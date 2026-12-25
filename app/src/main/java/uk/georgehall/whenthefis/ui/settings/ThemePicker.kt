package uk.georgehall.whenthefis.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uk.georgehall.whenthefis.ui.theme.AppTheme
import uk.georgehall.whenthefis.ui.theme.Aurora
import uk.georgehall.whenthefis.ui.theme.Themes

/** A sideways row of small previews, each drawn in its own theme's colours, type and shapes. */
@Composable
fun ThemePicker(selectedId: String, onPick: (String) -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(Unit) {
        val i = Themes.all.indexOfFirst { it.id == selectedId }
        if (i > 0) state.scrollToItem((i - 1).coerceAtLeast(0))
    }
    LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(end = 8.dp)) {
        items(Themes.all, key = { it.id }) { t -> ThemePreview(t, t.id == selectedId) { onPick(t.id) } }
    }
}

@Composable
private fun ThemePreview(t: AppTheme, selected: Boolean, onClick: () -> Unit) {
    val r = RoundedCornerShape(minOf(t.radius, 18.dp))
    val inner = RoundedCornerShape(minOf(t.radius, 10.dp))
    Column(
        Modifier.width(132.dp).clip(RoundedCornerShape(18.dp))
            .border(if (selected) 3.dp else 1.dp, if (selected) Aurora.Violet else Aurora.Border, RoundedCornerShape(18.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { this.selected = selected; contentDescription = "${t.name} theme" }
            .padding(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(112.dp).clip(r).background(Brush.verticalGradient(listOf(t.canvasSoft, t.canvas))).padding(8.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Box(Modifier.fillMaxWidth().height(26.dp).clip(inner).background(Brush.linearGradient(if (t.banner.size == 1) listOf(t.banner[0], t.banner[0]) else t.banner)).padding(horizontal = 6.dp), contentAlignment = Alignment.CenterStart) {
                    Text("Today", style = TextStyle(fontFamily = t.head, fontWeight = t.headWeight, fontSize = 12.sp), color = t.onBanner, maxLines = 1)
                }
                listOf(0 to false, 1 to false, 2 to true).forEach { (i, done) ->
                    Row(
                        Modifier.fillMaxWidth().height(19.dp).clip(inner).background(t.card)
                            .then(if (t.borderWidth > 0.dp) Modifier.border(minOf(t.borderWidth, 1.5.dp), t.border, inner) else Modifier)
                            .padding(horizontal = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(9.dp).clip(if (t.radius < 4.dp) RoundedCornerShape(2.dp) else CircleShape).background(if (done) t.people[i] else t.card).border(1.5.dp, t.people[i], if (t.radius < 4.dp) RoundedCornerShape(2.dp) else CircleShape))
                        Spacer(Modifier.width(5.dp))
                        Box(Modifier.height(5.dp).width((52 - i * 10).dp).clip(CircleShape).background(t.ink.copy(alpha = if (done) .25f else .6f)))
                    }
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(t.name, style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = Aurora.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            if (selected) Icon(Icons.Rounded.Check, null, tint = Aurora.Violet, modifier = Modifier.size(16.dp))
        }
    }
}
