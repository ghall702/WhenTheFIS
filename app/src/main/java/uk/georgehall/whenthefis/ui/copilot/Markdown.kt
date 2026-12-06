package uk.georgehall.whenthefis.ui.copilot

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import uk.georgehall.whenthefis.ui.theme.Aurora

/** Small Markdown renderer for Copilot replies: headings, bullet / numbered lists, bold, italic, code. */
@Composable
fun MarkdownText(text: String, colour: Color = Aurora.Ink, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        val lines = text.trim().lines()
        var inCode = false
        val code = StringBuilder()
        for (raw in lines) {
            val line = raw.trimEnd()
            if (line.trimStart().startsWith("```")) {
                if (inCode) {
                    Text(code.toString().trimEnd(), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = colour)
                    code.clear()
                }
                inCode = !inCode
                continue
            }
            if (inCode) { code.appendLine(line); continue }
            val t = line.trimStart()
            val indent = (line.length - t.length) / 2
            when {
                t.isEmpty() -> Text("", style = MaterialTheme.typography.bodySmall)
                t.startsWith("### ") -> Text(inline(t.drop(4)), style = MaterialTheme.typography.titleSmall, color = colour)
                t.startsWith("## ") -> Text(inline(t.drop(3)), style = MaterialTheme.typography.titleMedium, color = colour)
                t.startsWith("# ") -> Text(inline(t.drop(2)), style = MaterialTheme.typography.titleLarge, color = colour)
                t.startsWith("- [ ] ") || t.startsWith("- [x] ") -> Bullet(if (t[3] == 'x') "☑" else "☐", t.drop(6), indent, colour)
                t.startsWith("- ") || t.startsWith("* ") || t.startsWith("• ") -> Bullet("•", t.drop(2), indent, colour)
                Regex("^\\d+[.)] ").containsMatchIn(t) -> Bullet(t.substringBefore(' '), t.substringAfter(' '), indent, colour)
                t == "---" || t == "***" -> Text("", style = MaterialTheme.typography.bodySmall)
                else -> Text(inline(t), style = MaterialTheme.typography.bodyLarge, color = colour)
            }
        }
        if (inCode && code.isNotEmpty()) Text(code.toString(), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = colour)
    }
}

@Composable
private fun Bullet(mark: String, body: String, indent: Int, colour: Color) {
    Row(Modifier.padding(start = (indent * 14).dp)) {
        Text(mark, style = MaterialTheme.typography.bodyLarge, color = Aurora.Violet, modifier = Modifier.width(if (mark.length > 2) 30.dp else 18.dp))
        Text(inline(body), style = MaterialTheme.typography.bodyLarge, color = colour)
    }
}

/** **bold**, __bold__, *italic*, _italic_, `code` */
fun inline(s: String): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < s.length) {
        fun span(delim: String, style: SpanStyle): Boolean {
            if (!s.startsWith(delim, i)) return false
            val end = s.indexOf(delim, i + delim.length)
            if (end <= i + delim.length) return false
            withStyle(style) { append(s.substring(i + delim.length, end)) }
            i = end + delim.length
            return true
        }
        if (span("**", SpanStyle(fontWeight = FontWeight.SemiBold))) continue
        if (span("__", SpanStyle(fontWeight = FontWeight.SemiBold))) continue
        if (span("`", SpanStyle(fontFamily = FontFamily.Monospace, background = Aurora.VioletWash))) continue
        if ((i == 0 || s[i - 1] == ' ') && span("*", SpanStyle(fontStyle = FontStyle.Italic))) continue
        if ((i == 0 || s[i - 1] == ' ') && span("_", SpanStyle(fontStyle = FontStyle.Italic))) continue
        append(s[i]); i++
    }
}
