package app.pocketkit.ui.tool

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pocketkit.engine.Chip
import app.pocketkit.engine.Comparison
import app.pocketkit.engine.ReportSection
import app.pocketkit.engine.SectionStyle
import app.pocketkit.engine.Summary
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.Tone
import app.pocketkit.engine.ToolResult
import app.pocketkit.ui.components.Banner
import app.pocketkit.ui.components.Overline
import app.pocketkit.ui.components.PkCard
import app.pocketkit.ui.components.PkProgressBar
import app.pocketkit.ui.components.SegmentedControl
import app.pocketkit.ui.components.StatusPill
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.platform.toImageBitmap
import app.pocketkit.ui.theme.CategoryColors
import app.pocketkit.ui.theme.Pk

@Composable
fun toneColor(tone: Tone, colors: CategoryColors): Color = when (tone) {
    Tone.Neutral -> Pk.colors.ink2
    Tone.Success -> Pk.colors.success
    Tone.Warning -> Pk.colors.warning
    Tone.Danger -> Pk.colors.danger
    Tone.Accent -> colors.tone
}

/** Chips row like "Valid JSON · 10 lines · 214 bytes". */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SummaryChips(summary: Summary?, colors: CategoryColors, trailing: @Composable (() -> Unit)? = null) {
    if (summary == null && trailing == null) return
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            summary?.chips?.forEach { ChipView(it, colors) }
            summary?.detail?.let { Text(it, style = Pk.type.caption, color = Pk.colors.ink3) }
        }
        trailing?.invoke()
    }
}

@Composable
fun ChipView(chip: Chip, colors: CategoryColors) {
    val color = if (chip.tone == Tone.Neutral) Pk.colors.ink2 else toneColor(chip.tone, colors)
    StatusPill(chip.label, color)
}

/** Headline block: big value, detail line, meter and notice. */
@Composable
fun SummaryHeader(summary: Summary, colors: CategoryColors, showChips: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        summary.headline?.let { Text(it, style = Pk.type.headline, color = Pk.colors.ink) }
        summary.meter?.let { meter ->
            PkProgressBar(meter.fraction, toneColor(meter.tone, colors), height = 8.dp)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(meter.label, style = Pk.type.bodyStrong.copy(fontWeight = FontWeight.ExtraBold), color = toneColor(meter.tone, colors))
                summary.detail?.let { Text(it, style = Pk.type.caption, color = Pk.colors.ink3) }
            }
        }
        if (summary.meter == null) summary.detail?.let { Text(it, style = Pk.type.caption, color = Pk.colors.ink3) }
        if (showChips && summary.chips.isNotEmpty()) SummaryChips(Summary(chips = summary.chips), colors)
        summary.notice?.let { NoticeBanner(it.text, it.tone, colors) }
    }
}

@Composable
fun NoticeBanner(text: String, tone: Tone, colors: CategoryColors) {
    val c = toneColor(tone, colors)
    Banner(
        icon = if (tone == Tone.Warning || tone == Tone.Danger) PkIcons.Warning else PkIcons.Info,
        title = text,
        tint = c.copy(alpha = 0.12f),
        tone = c,
    )
}

/** Any result, drawn the same way in every tool. */
@Composable
fun ResultView(result: ToolResult, colors: CategoryColors, showSummary: Boolean = true) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        when (result) {
            is ToolResult.Text -> {
                if (showSummary) result.summary?.let { SummaryHeader(it, colors) }
                if (result.value.isNotEmpty()) TextResultCard(result.value, result.format, colors)
                result.sections.forEach { SectionView(it, colors) }
            }
            is ToolResult.Report -> {
                // Stat tiles already say it; keep only chips and notices above them.
                val hasTiles = result.sections.any { it.style == SectionStyle.Metrics }
                if (showSummary) result.summary?.let { SummaryHeader(if (hasTiles) it.copy(headline = null, detail = null) else it, colors) }
                result.sections.forEach { SectionView(it, colors) }
            }
            is ToolResult.Image -> {
                ImagePreview(result)
                if (showSummary) result.summary?.let { SummaryHeader(it, colors) }
            }
            is ToolResult.Files -> {
                if (showSummary) result.summary?.let { SummaryHeader(it, colors) }
                if (result.comparison.isNotEmpty()) ComparisonCard(result.comparison, colors)
            }
        }
    }
}

@Composable
fun TextResultCard(value: String, format: TextFormat, colors: CategoryColors, title: String? = "Result") {
    val hints = LocalResultHints.current
    when (format) {
        TextFormat.Json -> if (hints.jsonTree) JsonTreeCard(value, colors) else CodeView(value, format, colors)
        TextFormat.Csv -> if (hints.csvTable) CsvTableCard(value, hints.csvHeader, colors) else CodeView(value, format, colors)
        TextFormat.Html -> HtmlResult(value, colors)
        TextFormat.Xml, TextFormat.Yaml, TextFormat.Sql, TextFormat.Markdown -> CodeView(value, format, colors)
        TextFormat.Mono, TextFormat.Plain -> PkCard(spacing = 10.dp) {
            if (title != null) Overline(title)
            SelectionContainer {
                Text(
                    value.take(MAX_SHOWN),
                    style = if (format == TextFormat.Mono) Pk.type.mono14 else Pk.type.body15.copy(fontSize = 16.sp, lineHeight = 24.sp),
                    color = Pk.colors.ink,
                )
            }
            if (value.length > MAX_SHOWN) Text("Showing the first ${MAX_SHOWN / 1000}k characters. Copy, Save or Share get all of it.", style = Pk.type.caption, color = Pk.colors.ink3)
        }
    }
}

private const val MAX_SHOWN = 60_000
private const val MAX_CODE_LINES = 1_500
private const val MAX_CODE_CHARS = 80_000

/**
 * Formatted code with line numbers, on the quiet surface, scrolling sideways for long lines.
 * Drawn as two text blocks (numbers and code), not one row per line, so big files stay smooth.
 */
@Composable
fun CodeView(code: String, format: TextFormat, colors: CategoryColors) {
    val palette = codePalette()
    val shown = remember(code) {
        var lines = code.split('\n')
        val totalLines = lines.size
        lines = lines.take(MAX_CODE_LINES)
        var text = lines.joinToString("\n")
        if (text.length > MAX_CODE_CHARS) {
            text = text.take(MAX_CODE_CHARS).substringBeforeLast('\n')
            lines = text.split('\n')
        }
        Triple(text, lines.size, totalLines)
    }
    val (text, lineCount, totalLines) = shown
    val styled = remember(text, palette, format) {
        if (format == TextFormat.Json) {
            buildAnnotatedString {
                text.split('\n').forEachIndexed { i, line ->
                    if (i > 0) append('\n')
                    append(highlightJson(line, palette))
                }
            }
        } else {
            AnnotatedString(text)
        }
    }
    val numbers = remember(lineCount) {
        val width = lineCount.toString().length
        (1..lineCount).joinToString("\n") { it.toString().padStart(width) }
    }
    val style = Pk.type.mono14.copy(fontSize = 13.sp, lineHeight = 22.sp)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Pk.colors.surface2).padding(horizontal = 12.dp, vertical = 14.dp),
    ) {
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            Text(numbers, style = style, color = Pk.colors.ink3)
            Box(Modifier.width(14.dp))
            SelectionContainer {
                Text(styled, style = style, color = Pk.colors.ink, softWrap = false)
            }
        }
        if (lineCount < totalLines) {
            Text("Showing $lineCount of $totalLines lines. Copy, Save or Share get all of it.", style = Pk.type.caption, color = Pk.colors.ink3, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

data class CodePalette(val key: Color, val string: Color, val number: Color, val literal: Color, val punct: Color)

@Composable
fun codePalette(): CodePalette = if (Pk.colors.isDark) {
    CodePalette(Color(0xFF91A7FF), Color(0xFF69DB7C), Color(0xFFFFA94D), Color(0xFFB197FC), Pk.colors.ink3)
} else {
    CodePalette(Color(0xFF3B5BDB), Color(0xFF237032), Color(0xFFB35900), Color(0xFF6741D9), Pk.colors.ink3)
}

/** Colours one line of pretty-printed JSON: keys, strings, numbers, true/false/null, punctuation. */
fun highlightJson(line: String, p: CodePalette): AnnotatedString = buildAnnotatedString {
    var i = 0
    while (i < line.length) {
        val c = line[i]
        when {
            c == '"' -> {
                var j = i + 1
                while (j < line.length && line[j] != '"') j += if (line[j] == '\\') 2 else 1
                j = minOf(j + 1, line.length)
                val rest = line.substring(j).trimStart()
                val isKey = rest.startsWith(":")
                withStyle(SpanStyle(color = if (isKey) p.key else p.string)) { append(line.substring(i, j)) }
                i = j
            }
            c == '-' || c.isDigit() -> {
                var j = i + 1
                while (j < line.length && (line[j].isDigit() || line[j] in ".eE+-")) j++
                withStyle(SpanStyle(color = p.number)) { append(line.substring(i, j)) }
                i = j
            }
            line.startsWith("true", i) || line.startsWith("null", i) -> {
                withStyle(SpanStyle(color = p.literal)) { append(line.substring(i, i + 4)) }
                i += 4
            }
            line.startsWith("false", i) -> {
                withStyle(SpanStyle(color = p.literal)) { append("false") }
                i += 5
            }
            c in "{}[],:" -> {
                withStyle(SpanStyle(color = p.punct)) { append(c) }
                i++
            }
            else -> {
                append(c)
                i++
            }
        }
    }
}

/** Markdown and HTML tools: a native preview (no WebView) and the HTML source. */
@Composable
fun HtmlResult(html: String, colors: CategoryColors) {
    var showSource by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SegmentedControl(listOf(false to "Preview", true to "HTML"), showSource, { showSource = it }, colors.tone)
        if (showSource) {
            CodeView(html, TextFormat.Html, colors)
        } else {
            PkCard {
                SelectionContainer {
                    val mono = Pk.type.mono
                    val link = Pk.colors.accent
                    val codeBg = Pk.colors.surface2
                    val quote = Pk.colors.ink2
                    Text(
                        remember(html, mono, link) { app.pocketkit.ui.util.htmlToAnnotated(html.take(MAX_SHOWN), mono, link, codeBg, quote) },
                        style = Pk.type.body15.copy(fontSize = 16.sp, lineHeight = 24.sp),
                        color = Pk.colors.ink,
                    )
                }
            }
        }
    }
}

private const val MAX_ITEM_CHARS = 4_000

private fun shortForScreen(value: String): String =
    if (value.length <= MAX_ITEM_CHARS) value else value.take(MAX_ITEM_CHARS) + "…"

@Composable
fun SectionView(section: ReportSection, colors: CategoryColors) {
    val section = section.copy(items = section.items.map { it.copy(value = shortForScreen(it.value)) })
    // CSV Charts: line, area and pie charts come as bar sections, scatter as x, y rows; draw them.
    val chart = LocalResultHints.current.chart
    if (chart != null && section.items.isNotEmpty()) {
        when {
            section.style == SectionStyle.Bars && (chart == "line" || chart == "area") -> LineChartCard(section, area = chart == "area", colors)
            section.style == SectionStyle.Bars && chart == "pie" -> {
                PieChartCard(section, colors)
                return
            }
            section.style == SectionStyle.Rows && chart == "scatter" -> ScatterChartCard(section, colors)
        }
    }
    when (section.style) {
        SectionStyle.Metrics -> MetricsGrid(section, colors)
        SectionStyle.Bars -> PkCard(padding = androidx.compose.foundation.layout.PaddingValues(16.dp), spacing = 10.dp) {
            section.title?.let { Overline(it) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                section.items.forEach { item ->
                    Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 32.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(item.label, style = Pk.type.chip, color = Pk.colors.ink, modifier = Modifier.widthIn(min = 84.dp, max = 140.dp), maxLines = 1)
                        PkProgressBar(item.fraction ?: 0f, if (item.tone == Tone.Neutral) colors.tone else toneColor(item.tone, colors), Modifier.weight(1f), height = 8.dp)
                        Text(item.value, style = Pk.type.caption, color = Pk.colors.ink3, modifier = Modifier.widthIn(min = 24.dp))
                    }
                }
            }
        }
        SectionStyle.Rows -> PkCard(padding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 14.dp), spacing = 0.dp) {
            section.title?.let { Overline(it, Modifier.padding(bottom = 6.dp)) }
            section.items.forEach { item ->
                val highlighted = item.tone == Tone.Accent
                Row(
                    Modifier.fillMaxWidth().defaultMinSize(minHeight = 40.dp).clip(RoundedCornerShape(10.dp))
                        .background(if (highlighted) colors.tint else Color.Transparent).padding(horizontal = if (highlighted) 8.dp else 0.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(item.label, style = Pk.type.body15.copy(fontSize = 14.sp), color = Pk.colors.ink2, modifier = Modifier.weight(1f))
                    SelectionContainer {
                        Text(
                            item.value,
                            style = Pk.type.bodyStrong.copy(fontWeight = FontWeight.ExtraBold),
                            color = when {
                                highlighted -> colors.tone
                                item.tone == Tone.Neutral -> Pk.colors.ink
                                else -> toneColor(item.tone, colors)
                            },
                        )
                    }
                }
            }
        }
        SectionStyle.Chips -> PkCard(spacing = 10.dp) {
            section.title?.let { Overline(it) }
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                section.items.forEach { ChipView(Chip(if (it.value.isEmpty()) it.label else "${it.label}: ${it.value}", it.tone), colors) }
            }
        }
        SectionStyle.Copyable -> PkCard(spacing = 12.dp) {
            section.title?.let { Overline(it) }
            section.items.forEach { item ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(item.label, style = Pk.type.small, color = Pk.colors.ink3)
                    SelectionContainer { Text(item.value, style = Pk.type.mono14, color = Pk.colors.ink) }
                }
            }
        }
    }
}

/** 248 Words · 1,412 Characters: big numbers in a three-column grid. */
@Composable
private fun MetricsGrid(section: ReportSection, colors: CategoryColors) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        section.title?.let { Overline(it) }
        section.items.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { item ->
                    PkCard(modifier = Modifier.weight(1f), padding = androidx.compose.foundation.layout.PaddingValues(14.dp), spacing = 2.dp, radius = 20.dp) {
                        Text(item.value, style = Pk.type.metric, color = if (item.tone == Tone.Neutral) Pk.colors.ink else toneColor(item.tone, colors), maxLines = 1)
                        Text(item.label, style = Pk.type.caption, color = Pk.colors.ink3, maxLines = 1)
                    }
                }
                repeat(3 - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** Before → after rows: Size 4.8 MB → 1.1 MB. */
@Composable
fun ComparisonCard(rows: List<Comparison>, colors: CategoryColors) {
    PkCard(padding = androidx.compose.foundation.layout.PaddingValues(14.dp), spacing = 0.dp) {
        Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
            Box(Modifier.weight(1f))
            Text("Before", style = Pk.type.small, color = Pk.colors.ink3)
            Box(Modifier.width(30.dp))
            Text("After", style = Pk.type.small, color = Pk.colors.ink3)
        }
        rows.forEachIndexed { i, row ->
            Row(Modifier.fillMaxWidth().defaultMinSize(minHeight = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(row.label, style = Pk.type.body15.copy(fontSize = 14.sp), color = Pk.colors.ink2, modifier = Modifier.weight(1f))
                Text(row.before, style = Pk.type.body15.copy(fontSize = 14.sp), color = Pk.colors.ink3)
                Icon(PkIcons.ChevronRight, contentDescription = "to", tint = Pk.colors.ink3, modifier = Modifier.padding(horizontal = 8.dp).size(14.dp))
                Text(row.after, style = Pk.type.bodyStrong.copy(fontWeight = FontWeight.ExtraBold), color = if (i == 0) colors.tone else Pk.colors.ink)
            }
        }
    }
}

/** A generated picture on a checker-free card, drawn crisp (QR codes stay sharp). */
@Composable
fun ImagePreview(result: ToolResult.Image) {
    val bitmap = remember(result.image) { result.image.toImageBitmap() }
    PkCard(padding = androidx.compose.foundation.layout.PaddingValues(18.dp)) {
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Image(
                bitmap = bitmap,
                contentDescription = "Preview of ${result.fileName}",
                contentScale = ContentScale.Fit,
                filterQuality = FilterQuality.None,
                modifier = Modifier.widthIn(max = 280.dp).fillMaxWidth().aspectRatio(result.image.width.toFloat() / result.image.height)
                    .heightIn(max = 280.dp).clip(RoundedCornerShape(12.dp)),
            )
        }
        Text("${result.image.width} × ${result.image.height} px", style = Pk.type.caption, color = Pk.colors.ink3, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

/** The big tick and headline at the top of a finished file job. */
@Composable
fun DoneHeader(title: String, subtitle: String?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(Pk.colors.success.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
            Icon(PkIcons.Check, contentDescription = null, tint = Pk.colors.success, modifier = Modifier.size(26.dp))
        }
        Column {
            Text(title, style = Pk.type.sheetTitle.copy(fontSize = 24.sp), color = Pk.colors.ink)
            if (subtitle != null) Text(subtitle, style = Pk.type.caption, color = Pk.colors.ink3)
        }
    }
}
