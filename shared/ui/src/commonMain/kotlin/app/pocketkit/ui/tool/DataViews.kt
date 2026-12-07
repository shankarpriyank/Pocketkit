package app.pocketkit.ui.tool

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.pocketkit.engine.Options
import app.pocketkit.engine.ReportSection
import app.pocketkit.engine.TextFormat
import app.pocketkit.ui.components.Overline
import app.pocketkit.ui.components.PkCard
import app.pocketkit.ui.components.SegmentedControl
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.theme.CategoryColors
import app.pocketkit.ui.theme.Pk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * How a result is drawn beyond its text format, as the site shows it: JSON Viewer's tree, the CSV tools'
 * table, and CSV Charts' line, area, pie and scatter charts (bar charts and histograms are bar lists).
 * Engines return text and report sections; the tool and its options say which view fits.
 */
data class ResultHints(
    val jsonTree: Boolean = false,
    val csvTable: Boolean = false,
    val csvHeader: Boolean = true,
    val chart: String? = null,
)

val LocalResultHints = staticCompositionLocalOf { ResultHints() }

fun resultHints(impl: String, options: Options): ResultHints = when (impl) {
    "json-studio" -> ResultHints(jsonTree = options.string("view") == "tree")
    "csv-studio" -> when (options.string("tab", "table")) {
        "chart" -> ResultHints(chart = options.string("kind", "bar"))
        "columns" -> ResultHints()
        else -> ResultHints(csvTable = true, csvHeader = options.bool("header", true))
    }
    else -> ResultHints()
}

// ---- JSON tree ----

/** A collapsible tree of the JSON, with a switch to the formatted text. */
@Composable
fun JsonTreeCard(json: String, colors: CategoryColors) {
    val root = remember(json) { runCatching { Json.parseToJsonElement(json) }.getOrNull() }
    if (root == null) {
        CodeView(json, TextFormat.Json, colors)
        return
    }
    var asText by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SegmentedControl(listOf(false to "Tree", true to "Text"), asText, { asText = it }, colors.tone)
        if (asText) {
            CodeView(json, TextFormat.Json, colors)
        } else {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Pk.colors.surface2)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            ) {
                Box(Modifier.horizontalScroll(rememberScrollState())) {
                    Column { JsonNode(key = null, value = root, depth = 0, siblings = 1, palette = codePalette()) }
                }
            }
        }
    }
}

private const val TREE_PAGE = 100

@Composable
private fun JsonNode(key: String?, value: JsonElement, depth: Int, siblings: Int, palette: CodePalette) {
    val style = Pk.type.mono14.copy(fontSize = 13.sp, lineHeight = 20.sp)
    val indent = Modifier.padding(start = (depth * 16).dp)
    val label = buildAnnotatedString {
        if (key != null) {
            withStyle(SpanStyle(color = palette.key)) { append(key) }
            withStyle(SpanStyle(color = palette.punct)) { append(": ") }
        }
    }
    when (value) {
        is JsonObject, is JsonArray -> {
            val isObject = value is JsonObject
            val size = if (value is JsonObject) value.size else (value as JsonArray).size
            // The root and small first levels start open; everything deeper starts closed.
            var open by remember { mutableStateOf(depth == 0 || (depth == 1 && siblings <= 10)) }
            var shown by remember { mutableIntStateOf(TREE_PAGE) }
            val summary = if (isObject) "{ $size ${if (size == 1) "key" else "keys"} }" else "[ $size ${if (size == 1) "item" else "items"} ]"
            Row(
                indent.defaultMinSize(minHeight = 32.dp).clip(RoundedCornerShape(8.dp))
                    .clickable(enabled = size > 0, onClickLabel = if (open) "Collapse" else "Expand", role = Role.Button) { open = !open }
                    .padding(end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    PkIcons.ChevronRight,
                    contentDescription = null,
                    tint = if (size > 0) Pk.colors.ink3 else Color.Transparent,
                    modifier = Modifier.size(16.dp).rotate(if (open && size > 0) 90f else 0f),
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    buildAnnotatedString {
                        append(label)
                        withStyle(SpanStyle(color = Pk.colors.ink3)) { append(summary) }
                    },
                    style = style,
                    softWrap = false,
                )
            }
            if (open && size > 0) {
                val entries: List<Pair<String?, JsonElement>> = if (value is JsonObject) {
                    value.entries.take(shown).map { it.key to it.value }
                } else {
                    (value as JsonArray).take(shown).mapIndexed { i, v -> i.toString() to v }
                }
                for ((k, v) in entries) JsonNode(if (isObject) "\"$k\"" else k, v, depth + 1, size, palette)
                if (size > shown) {
                    val more = minOf(TREE_PAGE, size - shown)
                    Text(
                        "Show $more more of ${size - shown}",
                        style = Pk.type.chip,
                        color = Pk.colors.accent,
                        modifier = Modifier.padding(start = ((depth + 1) * 16 + 20).dp).defaultMinSize(minHeight = 40.dp)
                            .clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { shown += TREE_PAGE }.padding(horizontal = 4.dp, vertical = 10.dp),
                    )
                }
            }
        }
        is JsonPrimitive -> {
            val color = when {
                value is JsonNull -> palette.literal
                value.isString -> palette.string
                value.content == "true" || value.content == "false" -> palette.literal
                else -> palette.number
            }
            val text = if (value.isString) jsonQuote(value.content) else value.content
            Row(indent.defaultMinSize(minHeight = 28.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    buildAnnotatedString {
                        append(label)
                        withStyle(SpanStyle(color = color)) { append(if (text.length > 200) text.take(200) + "…" else text) }
                    },
                    style = style,
                    softWrap = false,
                )
            }
        }
    }
}

private fun jsonQuote(s: String): String = buildString {
    append('"')
    for (c in s) when (c) {
        '"' -> append("\\\"")
        '\\' -> append("\\\\")
        '\n' -> append("\\n")
        '\t' -> append("\\t")
        '\r' -> append("\\r")
        else -> append(c)
    }
    append('"')
}

// ---- CSV table ----

private const val TABLE_ROWS = 200
private const val TABLE_COLUMNS = 50

/** CSV or TSV text parsed back into rows (quotes, doubled quotes and line breaks inside quotes). */
object DelimitedText {
    /** The delimiter of [text]: the one of `, ; tab |` that appears most on its first line outside quotes. */
    fun sniff(text: String): Char {
        val counts = IntArray(4)
        val candidates = ",;\t|"
        var quoted = false
        for (c in text) {
            if (c == '"') quoted = !quoted
            if (!quoted && c == '\n') break
            if (!quoted) candidates.indexOf(c).takeIf { it >= 0 }?.let { counts[it]++ }
        }
        val best = counts.indices.maxByOrNull { counts[it] }!!
        return if (counts[best] == 0) ',' else candidates[best]
    }

    /** The first [maxRows] records, and how many records there are in all. */
    fun parse(text: String, delimiter: Char, maxRows: Int): Pair<List<List<String>>, Int> {
        val rows = ArrayList<List<String>>()
        var total = 0
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        fun endRow() {
            row.add(cell.toString())
            cell.setLength(0)
            if (total < maxRows) rows.add(row)
            total++
            row = ArrayList()
        }
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && i + 1 < text.length && text[i + 1] == '"' -> {
                    cell.append('"')
                    i++
                }
                c == '"' && (quoted || cell.isEmpty()) -> quoted = !quoted
                !quoted && c == delimiter -> {
                    row.add(cell.toString())
                    cell.setLength(0)
                }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && i + 1 < text.length && text[i + 1] == '\n') i++
                    endRow()
                }
                else -> if (total < maxRows) cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows to total
    }
}

/** The table, header row first, scrolling sideways; a switch shows the text. */
@Composable
fun CsvTableCard(csv: String, header: Boolean, colors: CategoryColors) {
    val parsed = remember(csv) { DelimitedText.parse(csv, DelimitedText.sniff(csv), TABLE_ROWS + 1) }
    val (rows, total) = parsed
    var asText by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SegmentedControl(listOf(false to "Table", true to "Text"), asText, { asText = it }, colors.tone)
        if (asText || rows.isEmpty()) {
            CodeView(csv, TextFormat.Csv, colors)
            return@Column
        }
        val columns = minOf(TABLE_COLUMNS, rows.maxOf { it.size })
        val dataRows = if (header) rows.drop(1).take(TABLE_ROWS) else rows.take(TABLE_ROWS)
        val dataTotal = if (header) total - 1 else total
        // Column widths from the longest cell shown (capped), so columns line up without measuring.
        val widths = remember(rows) {
            (0 until columns).map { c ->
                val longest = rows.maxOf { r -> r.getOrNull(c)?.length ?: 0 }
                (minOf(28, maxOf(3, longest)) * 8 + 28).dp
            }
        }
        PkCard(padding = PaddingValues(0.dp), spacing = 0.dp) {
            Box(Modifier.horizontalScroll(rememberScrollState())) {
                Column(Modifier.padding(vertical = 6.dp)) {
                    if (header) TableRow(rows.first(), widths, columns, head = true, shaded = false)
                    dataRows.forEachIndexed { i, r -> TableRow(r, widths, columns, head = false, shaded = i % 2 == 1) }
                }
            }
            val note = buildString {
                append("${formatCount(dataTotal)} ${if (dataTotal == 1) "row" else "rows"}")
                if (dataRows.size < dataTotal) append(" · showing the first ${dataRows.size}. Copy, Save or Share get all of them.")
            }
            Text(note, style = Pk.type.caption, color = Pk.colors.ink3, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp))
        }
    }
}

@Composable
private fun TableRow(cells: List<String>, widths: List<androidx.compose.ui.unit.Dp>, columns: Int, head: Boolean, shaded: Boolean) {
    Row(
        Modifier.background(if (head) Pk.colors.surface2 else if (shaded) Pk.colors.surface2.copy(alpha = 0.45f) else Color.Transparent)
            .padding(horizontal = 10.dp),
    ) {
        for (c in 0 until columns) {
            Text(
                cells.getOrNull(c) ?: "",
                style = if (head) Pk.type.chip.copy(fontSize = 13.sp) else Pk.type.mono14.copy(fontSize = 13.sp),
                fontWeight = if (head) FontWeight.SemiBold else null,
                color = if (head) Pk.colors.ink else Pk.colors.ink2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.width(widths[c]).padding(horizontal = 6.dp, vertical = 9.dp),
            )
        }
    }
}

private fun formatCount(n: Int): String = n.toString().reversed().chunked(3).joinToString(",").reversed()

// ---- Charts ----

/** Distinct series colours: the design's category tones. */
private val chartColors = listOf(
    Color(0xFF3B5BDB), Color(0xFFC2410C), Color(0xFF4D7C0F), Color(0xFF6741D9), Color(0xFF0B7285), Color(0xFFC2255C),
    Color(0xFF946200), Color(0xFF1971C2), Color(0xFF9C36B5), Color(0xFF237032), Color(0xFF8B5E34), Color(0xFFC92A2A),
)

/** A line or area chart of a bar section (labels along the bottom, values as bar fractions of the largest). */
@Composable
fun LineChartCard(section: ReportSection, area: Boolean, colors: CategoryColors) {
    val items = section.items
    val tone = colors.tone
    val fill = colors.tone.copy(alpha = 0.18f)
    val grid = Pk.colors.ink3.copy(alpha = 0.25f)
    PkCard(padding = PaddingValues(16.dp), spacing = 10.dp) {
        section.title?.let { Overline(it) }
        val top = items.firstOrNull { (it.fraction ?: 0f) >= 1f }?.value ?: ""
        Text("Highest: $top", style = Pk.type.caption, color = Pk.colors.ink3)
        Canvas(
            Modifier.fillMaxWidth().height(200.dp).semantics {
                contentDescription = "${if (area) "Area" else "Line"} chart, ${items.size} points, from ${items.firstOrNull()?.label} to ${items.lastOrNull()?.label}"
            },
        ) {
            val w = size.width
            val h = size.height
            for (k in 0..4) drawLine(grid, Offset(0f, h * k / 4f), Offset(w, h * k / 4f), strokeWidth = 1.dp.toPx())
            if (items.isEmpty()) return@Canvas
            val step = if (items.size > 1) w / (items.size - 1) else 0f
            val points = items.mapIndexed { i, it -> Offset(if (items.size > 1) i * step else w / 2, h - (it.fraction ?: 0f).coerceIn(0f, 1f) * h) }
            val line = Path().apply {
                moveTo(points[0].x, points[0].y)
                for (p in points.drop(1)) lineTo(p.x, p.y)
            }
            if (area) {
                val shape = Path().apply {
                    addPath(line)
                    lineTo(points.last().x, h)
                    lineTo(points.first().x, h)
                    close()
                }
                drawPath(shape, fill)
            }
            drawPath(line, tone, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
            if (points.size <= 60) for (p in points) drawCircle(tone, radius = 3.5.dp.toPx(), center = p)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(items.firstOrNull()?.label ?: "", style = Pk.type.caption, color = Pk.colors.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(items.lastOrNull()?.label ?: "", style = Pk.type.caption, color = Pk.colors.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A donut of shares (bar fractions are shares of the total), with a legend. */
@Composable
fun PieChartCard(section: ReportSection, colors: CategoryColors) {
    val items = section.items
    PkCard(padding = PaddingValues(16.dp), spacing = 14.dp) {
        section.title?.let { Overline(it) }
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(200.dp).semantics { contentDescription = "Pie chart, ${items.size} slices" }) {
                val stroke = 44.dp.toPx()
                val d = size.minDimension - stroke
                val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
                var start = -90f
                items.forEachIndexed { i, item ->
                    val sweep = (item.fraction ?: 0f).coerceIn(0f, 1f) * 360f
                    if (sweep > 0f) drawArc(chartColors[i % chartColors.size], start, sweep, useCenter = false, topLeft = topLeft, size = Size(d, d), style = Stroke(width = stroke))
                    start += sweep
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items.forEachIndexed { i, item ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(Modifier.size(12.dp).clip(CircleShape).background(chartColors[i % chartColors.size]))
                    Text(item.label, style = Pk.type.chip, color = Pk.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(item.value, style = Pk.type.caption, color = Pk.colors.ink3)
                }
            }
        }
    }
}

/** Scatter: the section lists x, y pairs (as the site's labels); plotted on their ranges. */
@Composable
fun ScatterChartCard(section: ReportSection, colors: CategoryColors) {
    val points = remember(section) {
        section.items.mapNotNull { item ->
            val x = item.label.replace(",", "").toDoubleOrNull()
            val y = item.value.replace(",", "").toDoubleOrNull()
            if (x != null && y != null) x to y else null
        }
    }
    if (points.isEmpty()) return
    val tone = colors.tone
    val grid = Pk.colors.ink3.copy(alpha = 0.25f)
    PkCard(padding = PaddingValues(16.dp), spacing = 10.dp) {
        section.title?.let { Overline(it) }
        val minX = points.minOf { it.first }
        val maxX = points.maxOf { it.first }
        val minY = points.minOf { it.second }
        val maxY = points.maxOf { it.second }
        Canvas(Modifier.fillMaxWidth().height(220.dp).semantics { contentDescription = "Scatter chart, ${points.size} points" }) {
            val w = size.width
            val h = size.height
            for (k in 0..4) drawLine(grid, Offset(0f, h * k / 4f), Offset(w, h * k / 4f), strokeWidth = 1.dp.toPx())
            val r = 4.dp.toPx()
            for ((x, y) in points) {
                val px = if (maxX > minX) ((x - minX) / (maxX - minX)).toFloat() * (w - 2 * r) + r else w / 2
                val py = if (maxY > minY) h - (((y - minY) / (maxY - minY)).toFloat() * (h - 2 * r) + r) else h / 2
                drawCircle(tone.copy(alpha = 0.75f), radius = r, center = Offset(px, py))
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("x ${shortNumber(minX)} to ${shortNumber(maxX)}", style = Pk.type.caption, color = Pk.colors.ink3)
            Text("y ${shortNumber(minY)} to ${shortNumber(maxY)}", style = Pk.type.caption, color = Pk.colors.ink3)
        }
    }
}

private fun shortNumber(v: Double): String {
    val r = kotlin.math.round(v * 100) / 100
    return if (r == kotlin.math.floor(r) && kotlin.math.abs(r) < 1e15) r.toLong().toString() else r.toString()
}
