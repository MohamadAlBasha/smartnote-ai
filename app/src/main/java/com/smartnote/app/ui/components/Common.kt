@file:OptIn(ExperimentalMaterial3Api::class)

package com.smartnote.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartnote.app.ui.theme.Highlighter
import com.smartnote.app.ui.theme.OnHighlighter
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

// ---------- Small helpers ----------

fun parseHex(hex: String?, fallback: Color = Color(0xFF9AA5BD)): Color {
    if (hex.isNullOrBlank()) return fallback
    return try { Color(android.graphics.Color.parseColor(hex)) } catch (e: Exception) { fallback }
}

private val dateFormat = DateTimeFormatter.ofPattern("d MMM yyyy")
fun formatDate(iso: String?): String = try {
    if (iso == null) "" else Instant.parse(iso).atZone(ZoneId.systemDefault()).format(dateFormat)
} catch (e: Exception) { "" }

fun pct(x: Double?): String = if (x == null) "—" else String.format("%.1f%%", x * 100)

val ENGINES = listOf(
    "llm" to "AI vision",
    "google" to "Google Vision",
    "trocr" to "TrOCR",
)
fun engineLabel(id: String?) = ENGINES.firstOrNull { it.first == id }?.second ?: (id ?: "")

// ---------- Highlighter: the app's one bold visual move ----------

/** Draws a slightly tilted yellow highlighter stroke behind the content. */
fun Modifier.highlighter(active: Boolean = true): Modifier = if (!active) this else drawBehind {
    val h = size.height * 0.62f
    drawRoundRect(
        color = Highlighter,
        topLeft = Offset(-3f, size.height * 0.28f),
        size = Size(size.width + 6f, h),
        cornerRadius = CornerRadius(h * 0.45f, h * 0.25f),
    )
}

@Composable
fun HighlightLabel(text: String, active: Boolean, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.highlighter(active).padding(horizontal = 6.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp),
        color = if (active) OnHighlighter else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A row of choices where the selected one is highlighted. */
@Composable
fun <T> ChoiceChips(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (value, label) ->
            FilterChip(
                selected = value == selected,
                onClick = { onSelect(value) },
                label = { Text(label) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = Highlighter,
                    selectedLabelColor = OnHighlighter,
                ),
            )
        }
    }
}

/** Tabs drawn as words; the active one gets the highlighter. */
@Composable
fun TextTabs(tabs: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit, enabled: (String) -> Boolean = { true }) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        tabs.forEach { (id, label) ->
            val on = id == selected
            val ok = enabled(id)
            Box(
                Modifier
                    .clickable(enabled = ok) { onSelect(id) }
                    .padding(horizontal = 6.dp, vertical = 8.dp)
            ) {
                Text(
                    label,
                    modifier = Modifier.highlighter(on).padding(horizontal = 6.dp, vertical = 2.dp),
                    style = MaterialTheme.typography.titleSmall.copy(fontSize = 16.sp),
                    color = when {
                        on -> OnHighlighter
                        !ok -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

// ---------- Labels ----------

@Composable
fun SubjectTag(name: String?, color: String?) {
    if (name.isNullOrBlank()) return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).background(parseHex(color), RoundedCornerShape(2.dp)))
        Spacer(Modifier.width(6.dp))
        Text(name, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
fun StatusPill(status: String) {
    if (status == "ready") return
    val color = if (status == "failed") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Surface(shape = RoundedCornerShape(50), border = BorderStroke(1.5.dp, color), color = Color.Transparent) {
        Text(
            if (status == "failed") "Couldn't read" else "Reading…",
            color = color,
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun ErrorText(message: String?, modifier: Modifier = Modifier) {
    if (message.isNullOrBlank()) return
    Row(modifier.padding(vertical = 6.dp)) {
        Box(Modifier.width(3.dp).height(20.dp).background(MaterialTheme.colorScheme.error))
        Spacer(Modifier.width(10.dp))
        Text(message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold))
    }
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier = modifier, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
}

@Composable
fun Metric(label: String, value: String) {
    Column {
        Text(value, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

// ---------- Dropdown ----------

@Composable
fun Dropdown(label: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    var open by remember { mutableStateOf(false) }
    Column(modifier) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(4.dp))
        Box {
            OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(6.dp)) {
                Text(
                    options.firstOrNull { it.first == selected }?.second ?: "",
                    modifier = Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                options.forEach { (value, text) ->
                    DropdownMenuItem(text = { Text(text) }, onClick = { onSelect(value); open = false })
                }
            }
        }
    }
}

// ---------- Ruled notebook editor ----------

/**
 * A text editor that looks like a page of a notebook: ruled lines and a red margin.
 * Arabic text automatically flows right-to-left.
 */
@Composable
fun RuledEditor(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    placeholder: String = "",
    minLines: Int = 14,
) {
    val lineHeight = 30.sp
    val ruleColor = MaterialTheme.colorScheme.outlineVariant
    val marginColor = MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
    val textColor = MaterialTheme.colorScheme.onSurface
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Box(
            Modifier.drawBehind {
                val step = lineHeight.toPx()
                val top = 14.dp.toPx()
                var y = top + step
                while (y < size.height) {
                    drawLine(ruleColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                    y += step
                }
                val mx = 36.dp.toPx()
                drawLine(marginColor, Offset(mx, 0f), Offset(mx, size.height), strokeWidth = 1.dp.toPx())
            }
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                minLines = minLines,
                textStyle = TextStyle(
                    color = textColor,
                    fontSize = 17.sp,
                    lineHeight = lineHeight,
                    textDirection = TextDirection.Content,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth().padding(start = 46.dp, end = 14.dp, top = 14.dp, bottom = 14.dp),
                decorationBox = { inner ->
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        Text(placeholder, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 17.sp, lineHeight = lineHeight)
                    }
                    inner()
                },
            )
        }
    }
}

// ---------- Rich text ----------

/** Turns **bold** and [S1] citations into styled text. */
fun inlineMarkdown(text: String, citationColor: Color): AnnotatedString = buildAnnotatedString {
    val pattern = Regex("""\*\*(.+?)\*\*|\[S\d+]""")
    var last = 0
    pattern.findAll(text).forEach { m ->
        append(text.substring(last, m.range.first))
        if (m.value.startsWith("**")) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(m.groupValues[1]) }
        } else {
            withStyle(SpanStyle(color = citationColor, fontWeight = FontWeight.Bold, fontSize = 13.sp)) { append(m.value) }
        }
        last = m.range.last + 1
    }
    append(text.substring(last))
}

/** Minimal Markdown for AI output: headings, bullets, numbered lists, bold. */
@Composable
fun MarkdownText(markdown: String, modifier: Modifier = Modifier) {
    val citation = MaterialTheme.colorScheme.secondary
    val bullet = Regex("""^\s*[-*•]\s+(.*)""")
    val numbered = Regex("""^\s*(\d+)[.)]\s+(.*)""")
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        markdown.lines().forEach { raw ->
            val line = raw.trimEnd()
            val b = bullet.find(line)
            val n = numbered.find(line)
            when {
                line.isBlank() -> Spacer(Modifier.height(2.dp))
                line.trimStart().startsWith("#") -> Text(
                    inlineMarkdown(line.trimStart().trimStart('#').trim(), citation),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 8.dp),
                )
                b != null -> Row {
                    Text("•", modifier = Modifier.width(18.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                    Text(inlineMarkdown(b.groupValues[1], citation), style = MaterialTheme.typography.bodyLarge)
                }
                n != null -> Row {
                    Text("${n.groupValues[1]}.", modifier = Modifier.width(26.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                    Text(inlineMarkdown(n.groupValues[2], citation), style = MaterialTheme.typography.bodyLarge)
                }
                else -> Text(inlineMarkdown(line, citation), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** Search snippets mark matches with \u0001 … \u0002; show them highlighted. */
fun highlightedSnippet(text: String): AnnotatedString = buildAnnotatedString {
    val parts = Regex("\u0001([^\u0002]*)\u0002")
    var last = 0
    parts.findAll(text).forEach { m ->
        append(text.substring(last, m.range.first))
        withStyle(SpanStyle(background = Highlighter, color = OnHighlighter)) { append(m.groupValues[1]) }
        last = m.range.last + 1
    }
    append(text.substring(last))
}
