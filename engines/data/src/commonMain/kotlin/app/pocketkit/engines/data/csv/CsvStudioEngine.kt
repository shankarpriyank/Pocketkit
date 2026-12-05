package app.pocketkit.engines.data.csv

import app.pocketkit.engine.ChoiceItem
import app.pocketkit.engine.ChoiceStyle
import app.pocketkit.engine.Chip
import app.pocketkit.engine.Condition
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.JsNumbers
import app.pocketkit.engine.Notice
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.ReportItem
import app.pocketkit.engine.ReportSection
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.SectionStyle
import app.pocketkit.engine.Summary
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.Tone
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolSpec
import app.pocketkit.engine.fail
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * CSV Studio and its presets: CSV Analyzer and Missing Value Analyzer (`tab: columns`), CSV Charts
 * (`tab: chart`), CSV Cleaner, Duplicate Row Finder, Column Splitter and Column Merger
 * (`tab: table, focus: clean`), Sort & Filter Data (`tab: table`) and CSV Studio itself (no preset).
 *
 * - Table: one cleaning step, then search, filter and sort, written out as CSV, TSV or JSON.
 * - Columns: a profile of every column (types, missing values, statistics, most common values).
 * - Chart: grouped values as bars.
 */
class CsvStudioEngine : ToolEngine {
    override val implId: String = "csv-studio"

    override fun spec(preset: Preset): ToolSpec {
        val tab = preset.string("tab")?.takeIf { it in TABS }
        val focusClean = preset.string("focus") == "clean"
        val input = InputSpec.Text(
            placeholder = "Paste CSV or TSV here, or open a file",
            acceptsFiles = listOf("text/csv", ".csv", ".tsv", "text/tab-separated-values"),
            mono = true,
        )
        val note = "Delimiter, column types, missing values and duplicates are detected automatically"
        return when (tab) {
            "columns" -> ToolSpec(implId, input, listOf(headerOption), ToolLayout.Text, RunMode.Live, note = note)
            "chart" -> ToolSpec(implId, input, chartOptions(null) + headerOption, ToolLayout.Text, RunMode.Live, note = note)
            "table" -> ToolSpec(
                implId,
                input,
                tableOptions(defaultOp = if (focusClean) "trim" else "none", onTab = null) + headerOption,
                ToolLayout.Code,
                if (focusClean) RunMode.OnAction("Clean") else RunMode.Live,
                note = note,
            )
            else -> ToolSpec(
                implId,
                input,
                listOf(tabOption) + tableOptions(defaultOp = "none", onTab = Condition(KEY_TAB, setOf("table"))) +
                    chartOptions(Condition(KEY_TAB, setOf("chart"))) + headerOption,
                ToolLayout.Code,
                RunMode.Live,
                note = note,
            )
        }
    }

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val text = when (input) {
            is ToolInput.Text -> input.value
            ToolInput.None -> ""
            is ToolInput.Files -> fail(ToolError.Unsupported("Open the CSV file into the text box first"))
        }
        progress(0f)
        val parsed = CsvData.parse(text, options.bool(KEY_HEADER, true))
        if (parsed.dataset.columns.isEmpty()) fail(ToolError.InvalidInput("There are no rows to read yet. Paste CSV text or open a CSV or TSV file."))
        currentCoroutineContext().ensureActive()
        progress(0.4f)
        val result = when (options.string(KEY_TAB, "table").takeIf { it in TABS } ?: "table") {
            "columns" -> analysis(parsed)
            "chart" -> chart(parsed, options)
            else -> table(parsed, options)
        }
        progress(1f)
        return result
    }

    // ---------------------------------------------------------------------------------------------
    // Table: clean, query, export
    // ---------------------------------------------------------------------------------------------

    private suspend fun table(parsed: Parsed, options: Options): ToolResult.Text {
        val ds = parsed.dataset
        val op = cleanOp(options, ds.columns)
        val cleaned = op?.let {
            try {
                CsvClean.apply(ds, it)
            } catch (e: InvalidPatternException) {
                fail(ToolError.InvalidInput(e.message ?: "The regular expression is invalid"))
            }
        }
        currentCoroutineContext().ensureActive()
        val data = cleaned?.dataset ?: ds
        val profile = CsvData.profile(data, parsed.delimiter)
        val query = query(options, data.columns)
        val indexes = CsvQuery.indexes(data, profile.types, query)
        currentCoroutineContext().ensureActive()
        val format = options.string(KEY_FORMAT, "csv").takeIf { it in FORMATS } ?: "csv"
        val value = if (format == "json") {
            CsvExport.jsonRecords(data, profile.types, indexes)
        } else {
            CsvExport.delimited(data, CsvExport.delimiterFor(format, parsed.delimiter), indexes)
        }
        val status = "${JsText.formatNumber(profile.rowCount)} rows × ${profile.columnCount} columns" +
            if (query.narrows) " · ${JsText.formatNumber(indexes.size)} match" else ""
        val notices = parsed.warnings.toMutableList()
        if (query.narrows && indexes.isEmpty()) notices.add("No rows match the current search and filters.")
        return ToolResult.Text(
            value = value,
            format = if (format == "json") TextFormat.Json else TextFormat.Csv,
            summary = Summary(
                headline = cleaned?.summary ?: status,
                detail = if (cleaned != null) status else null,
                chips = profileChips(profile),
                notice = notices.takeIf { it.isNotEmpty() }?.let { Notice(it.joinToString(" ")) },
            ),
            fileName = "data-clean.$format",
            mimeType = when (format) {
                "json" -> "application/json"
                "tsv" -> "text/tab-separated-values"
                else -> "text/csv"
            },
        )
    }

    private fun profileChips(profile: Profile): List<Chip> = listOf(
        Chip("Duplicates: ${JsText.formatNumber(profile.duplicateRows)}", if (profile.duplicateRows > 0) Tone.Warning else Tone.Neutral),
        Chip("Missing values: ${JsText.formatPercent(profile.missingRatio)}", if (profile.missingRatio > 0.05) Tone.Warning else Tone.Neutral),
        Chip("Delimiter: ${delimiterName(profile.delimiter)}"),
    )

    private fun cleanOp(options: Options, columns: List<String>): CleanOp? {
        fun column(key: String, verb: String): Int =
            resolveColumn(options.string(key), columns) ?: fail(ToolError.InvalidInput("Type the name or number of the column to $verb"))
        return when (options.string(KEY_OP, "none")) {
            "trim" -> CleanOp.Trim
            "dedupe" -> CleanOp.Dedupe
            "removeEmptyRows" -> CleanOp.RemoveEmptyRows
            "removeEmptyColumns" -> CleanOp.RemoveEmptyColumns
            "findReplace" -> {
                val find = options.string(KEY_FIND)
                if (find.isEmpty()) fail(ToolError.InvalidInput("Type the text to find"))
                CleanOp.FindReplace(
                    cols = resolveColumn(options.string(KEY_FIND_COL), columns)?.let { listOf(it) },
                    find = find,
                    replace = options.string(KEY_REPLACE),
                    regex = options.bool(KEY_REGEX),
                    caseSensitive = options.bool(KEY_CASE_SENSITIVE),
                    wholeCell = options.bool(KEY_WHOLE_CELL),
                )
            }
            "rename" -> {
                val col = column(KEY_COL, "rename")
                val name = options.string(KEY_NAME)
                if (JsText.trim(name).isEmpty()) fail(ToolError.InvalidInput("Type the new name for the column"))
                CleanOp.Rename(col, name)
            }
            "case" -> CleanOp.ChangeCase(column(KEY_COL, "change"), options.string(KEY_MODE, "upper").takeIf { it in CASE_MODES } ?: "upper")
            "convert" -> CleanOp.Convert(column(KEY_COL, "convert"), options.string(KEY_TO, "number").takeIf { it in CONVERT_TYPES } ?: "number")
            "fillMissing" -> CleanOp.FillMissing(column(KEY_COL, "fill"), options.string(KEY_VALUE))
            "split" -> {
                val col = column(KEY_COL, "split")
                val delimiter = options.string(KEY_DELIMITER, ",")
                if (delimiter.isEmpty()) fail(ToolError.InvalidInput("Type what to split at, for example a comma"))
                CleanOp.Split(col, delimiter)
            }
            "merge" -> {
                val cols = options.string(KEY_COLS).split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    .map { resolveColumn(it, columns)!! }.distinct()
                if (cols.size < 2) fail(ToolError.InvalidInput("Name at least two columns to merge, separated by commas"))
                CleanOp.Merge(cols, options.string(KEY_SEPARATOR, " "), options.string(KEY_NAME))
            }
            "deleteColumn" -> CleanOp.DeleteColumn(column(KEY_COL, "delete"))
            else -> null
        }
    }

    private fun query(options: Options, columns: List<String>): Query {
        val filters = ArrayList<Filter>()
        val filterCol = resolveColumn(options.string(KEY_FILTER_COL), columns)
        val filterOp = FilterOp.of(options.string(KEY_FILTER_OP, "contains")) ?: FilterOp.Contains
        val filterValue = options.string(KEY_FILTER_VALUE)
        if (filterCol != null && (!filterOp.needsValue || filterValue.isNotEmpty())) filters.add(Filter(filterCol, filterOp, filterValue))
        val sortCol = resolveColumn(options.string(KEY_SORT_COL), columns)
        val sort = sortCol?.let { Sort(it, options.string(KEY_SORT_DIR, "asc") == "desc") }
        return Query(options.string(KEY_SEARCH), filters, sort)
    }

    // ---------------------------------------------------------------------------------------------
    // Columns: the analysis report
    // ---------------------------------------------------------------------------------------------

    private suspend fun analysis(parsed: Parsed): ToolResult.Report {
        val ds = parsed.dataset
        val profile = CsvData.profile(ds, parsed.delimiter)
        val shown = profile.columns.take(MAX_PROFILED_COLUMNS)
        val sections = ArrayList<ReportSection>()
        val plain = StringBuilder()
        sections.add(
            ReportSection(
                title = "Overview",
                style = SectionStyle.Metrics,
                items = listOf(
                    ReportItem("Rows", JsText.formatNumber(profile.rowCount)),
                    ReportItem("Columns", profile.columnCount.toString()),
                    ReportItem("Missing values", JsText.formatPercent(profile.missingRatio), tone = if (profile.missingRatio > 0.05) Tone.Warning else Tone.Neutral),
                    ReportItem("Duplicate rows", JsText.formatNumber(profile.duplicateRows), tone = if (profile.duplicateRows > 0) Tone.Warning else Tone.Neutral),
                ),
            ),
        )
        sections.add(
            ReportSection(
                title = "Missing values by column",
                style = SectionStyle.Bars,
                items = shown.map { c ->
                    val ratio = if (profile.rowCount != 0) c.missing.toDouble() / profile.rowCount else 0.0
                    ReportItem(c.name, JsText.formatPercent(ratio), ratio.toFloat(), if (ratio > 0.1) Tone.Warning else Tone.Neutral)
                },
            ),
        )
        sections.add(
            ReportSection(
                title = "Column types",
                style = SectionStyle.Chips,
                items = shown.map { ReportItem(it.name, it.type.id) },
            ),
        )
        plain.append("${JsText.formatNumber(profile.rowCount)} rows × ${profile.columnCount} columns\n")
        plain.append("Missing values: ${JsText.formatPercent(profile.missingRatio)} · Duplicates: ${JsText.formatNumber(profile.duplicateRows)}")
        plain.append(" · Delimiter: ${delimiterName(profile.delimiter)}\n")
        for (c in shown) {
            currentCoroutineContext().ensureActive()
            val stats = CsvData.columnStats(ds, c.index, c.type)
            val rows = columnRows(stats)
            sections.add(ReportSection(title = c.name, style = SectionStyle.Rows, items = rows))
            plain.append("\n${c.name}\n")
            for (r in rows) plain.append("  ${r.label}: ${r.value}\n")
            val histogram = stats.numbers?.histogram
            if (histogram != null && histogram.size > 1) {
                val top = histogram.maxOf { it.count }.coerceAtLeast(1)
                sections.add(
                    ReportSection(
                        title = "${c.name} · distribution",
                        style = SectionStyle.Bars,
                        items = histogram.map {
                            ReportItem("${statLabel(it.from)}–${statLabel(it.to)}", JsText.formatNumber(it.count), it.count.toFloat() / top)
                        },
                    ),
                )
            }
            if (stats.top.isNotEmpty()) {
                val most = stats.top[0].second
                sections.add(
                    ReportSection(
                        title = "${c.name} · most common",
                        style = SectionStyle.Bars,
                        items = stats.top.map { (value, count) -> ReportItem(value, JsText.formatNumber(count), count.toFloat() / most) },
                    ),
                )
                plain.append("  Most common: ${stats.top.joinToString(", ") { "${it.first} (${JsText.formatNumber(it.second)})" }}\n")
            }
        }
        val notices = parsed.warnings.toMutableList()
        if (profile.columnCount > MAX_PROFILED_COLUMNS) notices.add("Showing the first $MAX_PROFILED_COLUMNS of ${profile.columnCount} columns.")
        return ToolResult.Report(
            sections = sections,
            summary = Summary(
                headline = "${JsText.formatNumber(profile.rowCount)} rows × ${profile.columnCount} columns",
                detail = "Missing values: ${JsText.formatPercent(profile.missingRatio)} · Duplicates: ${JsText.formatNumber(profile.duplicateRows)}",
                chips = listOf(Chip("Delimiter: ${delimiterName(profile.delimiter)}")),
                notice = notices.takeIf { it.isNotEmpty() }?.let { Notice(it.joinToString(" ")) },
            ),
            plainText = plain.toString().trimEnd(),
        )
    }

    /** The column panel's figures, labelled as the site labels them. */
    internal fun columnRows(stats: ColumnStats): List<ReportItem> {
        val rows = mutableListOf(
            ReportItem("Type", stats.type.id),
            ReportItem("Values", JsText.formatNumber(stats.count)),
            ReportItem("Missing", JsText.formatNumber(stats.missing), tone = if (stats.missing > 0) Tone.Warning else Tone.Neutral),
            ReportItem("Unique", JsText.formatNumber(stats.unique)),
        )
        val n = stats.numbers
        if (stats.type.isNumeric) {
            rows += ReportItem("Min", n?.let { statLabel(it.min) } ?: "-")
            rows += ReportItem("Max", n?.let { statLabel(it.max) } ?: "-")
            rows += ReportItem("Mean", n?.let { statLabel(it.mean) } ?: "-")
            rows += ReportItem("Median", n?.let { statLabel(it.median) } ?: "-")
            rows += ReportItem("Std dev", n?.let { statLabel(it.std) } ?: "-")
            rows += ReportItem("Sum", n?.let { statLabel(it.sum) } ?: "-")
        } else {
            rows += ReportItem("Min", stats.minText ?: "-")
            rows += ReportItem("Max", stats.maxText ?: "-")
            rows += ReportItem("Shortest", "${stats.minLength ?: 0} chars")
            rows += ReportItem("Longest", "${stats.maxLength ?: 0} chars")
        }
        return rows
    }

    // ---------------------------------------------------------------------------------------------
    // Chart
    // ---------------------------------------------------------------------------------------------

    private fun chart(parsed: Parsed, options: Options): ToolResult.Report {
        val ds = parsed.dataset
        val profile = CsvData.profile(ds, parsed.delimiter)
        val kind = ChartKind.of(options.string(KEY_KIND, "bar"))
        val agg = Aggregate.of(options.string(KEY_AGG, "count"))
        val x = resolveColumn(options.string(KEY_X), ds.columns)
        val y = resolveColumn(options.string(KEY_Y), ds.columns)
        val spec = CsvChart.spec(profile, kind, x, y, agg)
        if (y != null && spec.y == y && !profile.columns[y].type.isNumeric) {
            fail(ToolError.InvalidInput("“${ds.columns[y]}” isn't a number column. Pick a number column for Y."))
        }
        val numericColumns = profile.columns.count { it.type.isNumeric }
        if ((kind == ChartKind.Histogram || kind == ChartKind.Scatter) && numericColumns == 0) {
            return ToolResult.Report(emptyList(), Summary(headline = "This dataset has no numeric columns to plot."))
        }
        val indexes = CsvQuery.indexes(ds, profile.types, Query(search = options.string(KEY_SEARCH)))
        val data = CsvChart.data(ds, indexes, spec)
        return chartReport(data)
    }

    internal fun chartReport(data: ChartData): ToolResult.Report {
        val title = "${data.yLabel} by ${data.xLabel}".replaceFirstChar { it.uppercaseChar() }
        val notes = buildString {
            if (data.sampled == true) append("Points are sampled evenly for performance. ")
            if (data.truncated > 0) {
                append("${JsText.formatNumber(data.truncated)} more groups not shown${if (data.kind == ChartKind.Pie) " (combined into “Other”)" else ""}.")
            }
        }.trim()
        if (data.points.isEmpty()) {
            return ToolResult.Report(emptyList(), Summary(headline = "No numeric data to plot for this selection.", detail = title))
        }
        val sections: List<ReportSection>
        val plain = StringBuilder("$title\n")
        if (data.kind == ChartKind.Scatter) {
            val shownPoints = data.points.take(MAX_SCATTER_ROWS)
            sections = listOf(
                ReportSection(
                    title = "${data.yLabel} against ${data.xLabel}",
                    style = SectionStyle.Rows,
                    items = shownPoints.map { ReportItem(CsvChart.valueLabel(it.x), CsvChart.valueLabel(it.value)) },
                ),
            )
            for (p in data.points) plain.append("${CsvChart.valueLabel(p.x)}, ${CsvChart.valueLabel(p.value)}\n")
            val listNote = "Scatter plots are listed as x, y pairs" +
                if (data.points.size > MAX_SCATTER_ROWS) " (first $MAX_SCATTER_ROWS of ${JsText.formatNumber(data.points.size)})." else "."
            return ToolResult.Report(
                sections,
                Summary(
                    headline = title,
                    detail = "Scatter · ${JsText.formatNumber(data.points.size)} points",
                    notice = Notice(listOf(notes, listNote).filter { it.isNotEmpty() }.joinToString(" "), Tone.Neutral),
                ),
                plain.toString().trimEnd(),
            )
        }
        val items = if (data.kind == ChartKind.Pie) {
            var total = 0.0
            for (p in data.points) total += maxOf(0.0, p.value)
            if (total == 0.0) total = 1.0
            data.points.map { p ->
                val share = maxOf(0.0, p.value) / total
                ReportItem(p.label, "${CsvChart.valueLabel(p.value)} (${JsNumbers.jsToFixed(100 * share, 1)}%)", share.toFloat())
            }
        } else {
            var top = 0.0
            for (p in data.points) if (p.value > top) top = p.value
            data.points.map { p -> ReportItem(p.label, CsvChart.valueLabel(p.value), if (top > 0) (maxOf(0.0, p.value) / top).toFloat() else 0f) }
        }
        for (item in items) plain.append("${item.label}\t${item.value}\n")
        val unit = when (data.kind) {
            ChartKind.Histogram -> "bins"
            ChartKind.Line, ChartKind.Area -> "points"
            else -> "groups"
        }
        return ToolResult.Report(
            sections = listOf(ReportSection(title = title, style = SectionStyle.Bars, items = items)),
            summary = Summary(
                headline = title,
                detail = "${data.kind.label} chart · ${JsText.formatNumber(data.points.size)} $unit",
                notice = notes.takeIf { it.isNotEmpty() }?.let { Notice(it, Tone.Neutral) },
            ),
            plainText = plain.toString().trimEnd(),
        )
    }

    // ---------------------------------------------------------------------------------------------
    // Options
    // ---------------------------------------------------------------------------------------------

    private val headerOption = OptionSpec.Toggle(KEY_HEADER, "First row is a header", default = true)

    private val tabOption = OptionSpec.Choice(
        KEY_TAB,
        "View",
        listOf(ChoiceItem("table", "Table"), ChoiceItem("columns", "Columns"), ChoiceItem("chart", "Chart")),
        default = "table",
    )

    private fun tableOptions(defaultOp: String, onTab: Condition?): List<OptionSpec> {
        fun whenOp(vararg ops: String) = Condition(KEY_OP, ops.toSet())
        return listOf(
            OptionSpec.Choice(
                KEY_OP,
                "Clean up",
                listOf(
                    ChoiceItem("none", "No change"),
                    ChoiceItem("trim", "Trim spaces"),
                    ChoiceItem("dedupe", "Remove duplicate rows"),
                    ChoiceItem("removeEmptyRows", "Remove empty rows"),
                    ChoiceItem("removeEmptyColumns", "Remove empty columns"),
                    ChoiceItem("findReplace", "Find and replace"),
                    ChoiceItem("rename", "Rename a column"),
                    ChoiceItem("case", "Change case"),
                    ChoiceItem("convert", "Convert a column"),
                    ChoiceItem("fillMissing", "Fill empty cells"),
                    ChoiceItem("split", "Split a column"),
                    ChoiceItem("merge", "Merge columns"),
                    ChoiceItem("deleteColumn", "Delete a column"),
                ),
                default = defaultOp,
                style = ChoiceStyle.Dropdown,
                visibleWhen = onTab,
            ),
            OptionSpec.TextField(KEY_FIND, "Find", visibleWhen = whenOp("findReplace")),
            OptionSpec.TextField(KEY_REPLACE, "Replace with", visibleWhen = whenOp("findReplace")),
            OptionSpec.TextField(KEY_FIND_COL, "Only in column", placeholder = "All columns", visibleWhen = whenOp("findReplace")),
            OptionSpec.Toggle(KEY_CASE_SENSITIVE, "Match case", default = false, visibleWhen = whenOp("findReplace")),
            OptionSpec.Toggle(KEY_WHOLE_CELL, "Whole cell", default = false, subtitle = "Only replace cells that match completely", visibleWhen = whenOp("findReplace")),
            OptionSpec.Toggle(KEY_REGEX, "Regular expression", default = false, subtitle = "Uses Kotlin (Java) regex rules", visibleWhen = whenOp("findReplace")),
            OptionSpec.TextField(
                KEY_COL,
                "Column",
                placeholder = "Name or number, for example price or 3",
                visibleWhen = whenOp("rename", "case", "convert", "fillMissing", "split", "deleteColumn"),
            ),
            OptionSpec.TextField(KEY_NAME, "New column name", placeholder = "Leave blank to join the names", visibleWhen = whenOp("rename", "merge")),
            OptionSpec.Choice(
                KEY_MODE,
                "Case",
                listOf(ChoiceItem("upper", "UPPER"), ChoiceItem("lower", "lower"), ChoiceItem("title", "Title")),
                default = "upper",
                visibleWhen = whenOp("case"),
            ),
            OptionSpec.Choice(
                KEY_TO,
                "Convert to",
                listOf(
                    ChoiceItem("number", "Number"),
                    ChoiceItem("integer", "Whole number"),
                    ChoiceItem("boolean", "True or false"),
                    ChoiceItem("date", "Date (ISO)"),
                    ChoiceItem("text", "Text"),
                ),
                default = "number",
                style = ChoiceStyle.Dropdown,
                visibleWhen = whenOp("convert"),
            ),
            OptionSpec.TextField(KEY_VALUE, "Fill with", placeholder = "Fill missing with…", visibleWhen = whenOp("fillMissing")),
            OptionSpec.TextField(KEY_DELIMITER, "Split at", default = ",", visibleWhen = whenOp("split")),
            OptionSpec.TextField(KEY_COLS, "Columns to merge", placeholder = "first_name, last_name", visibleWhen = whenOp("merge")),
            OptionSpec.TextField(KEY_SEPARATOR, "Join with", default = " ", visibleWhen = whenOp("merge")),
            OptionSpec.TextField(KEY_SEARCH, "Search rows", placeholder = "Search all columns", visibleWhen = onTab),
            OptionSpec.TextField(KEY_FILTER_COL, "Filter column", placeholder = "Name or number", visibleWhen = onTab),
            OptionSpec.Choice(
                KEY_FILTER_OP,
                "Condition",
                FilterOp.entries.map { ChoiceItem(it.id, it.label) },
                default = "contains",
                style = ChoiceStyle.Dropdown,
                visibleWhen = onTab,
            ),
            OptionSpec.TextField(KEY_FILTER_VALUE, "Filter value", placeholder = "Value", visibleWhen = onTab),
            OptionSpec.TextField(KEY_SORT_COL, "Sort by column", placeholder = "Name or number", visibleWhen = onTab),
            OptionSpec.Choice(
                KEY_SORT_DIR,
                "Order",
                listOf(ChoiceItem("asc", "Ascending"), ChoiceItem("desc", "Descending")),
                default = "asc",
                visibleWhen = onTab,
            ),
            OptionSpec.Choice(
                KEY_FORMAT,
                "Save as",
                listOf(ChoiceItem("csv", "CSV"), ChoiceItem("tsv", "TSV"), ChoiceItem("json", "JSON")),
                default = "csv",
                visibleWhen = onTab,
            ),
        )
    }

    private fun chartOptions(onTab: Condition?): List<OptionSpec> {
        val grouped = setOf("bar", "line", "area", "pie")
        return listOf(
            OptionSpec.Choice(KEY_KIND, "Chart", ChartKind.entries.map { ChoiceItem(it.id, it.label) }, default = "bar", visibleWhen = onTab),
            OptionSpec.TextField(KEY_X, "Group by (X)", placeholder = "First text column", visibleWhen = onTab),
            OptionSpec.Choice(
                KEY_AGG,
                "Measure",
                Aggregate.entries.map { ChoiceItem(it.id, it.label) },
                default = "count",
                visibleWhen = onTab ?: Condition(KEY_KIND, grouped),
            ),
            OptionSpec.TextField(KEY_Y, "Y (numeric)", placeholder = "First number column", visibleWhen = onTab ?: Condition(KEY_KIND, grouped + "scatter")),
            OptionSpec.TextField(KEY_SEARCH, "Search rows", placeholder = "Search all columns", visibleWhen = onTab),
        ).let { list ->
            // In CSV Studio the table already offers "Search rows" under the same key.
            if (onTab != null) list.filter { it.key != KEY_SEARCH } else list
        }
    }

    internal companion object {
        const val KEY_TAB = "tab"
        const val KEY_HEADER = "header"
        const val KEY_OP = "op"
        const val KEY_COL = "col"
        const val KEY_COLS = "cols"
        const val KEY_NAME = "name"
        const val KEY_MODE = "mode"
        const val KEY_TO = "to"
        const val KEY_VALUE = "value"
        const val KEY_DELIMITER = "delimiter"
        const val KEY_SEPARATOR = "separator"
        const val KEY_FIND = "find"
        const val KEY_REPLACE = "replace"
        const val KEY_FIND_COL = "findCol"
        const val KEY_REGEX = "regex"
        const val KEY_CASE_SENSITIVE = "caseSensitive"
        const val KEY_WHOLE_CELL = "wholeCell"
        const val KEY_SEARCH = "search"
        const val KEY_FILTER_COL = "filterCol"
        const val KEY_FILTER_OP = "filterOp"
        const val KEY_FILTER_VALUE = "filterValue"
        const val KEY_SORT_COL = "sortCol"
        const val KEY_SORT_DIR = "sortDir"
        const val KEY_FORMAT = "format"
        const val KEY_KIND = "kind"
        const val KEY_X = "x"
        const val KEY_Y = "y"
        const val KEY_AGG = "agg"

        val TABS = setOf("table", "columns", "chart")
        val FORMATS = setOf("csv", "tsv", "json")
        val CASE_MODES = setOf("upper", "lower", "title")
        val CONVERT_TYPES = setOf("number", "integer", "boolean", "date", "text")
        const val MAX_PROFILED_COLUMNS = 100
        const val MAX_SCATTER_ROWS = 200

        /** The site's `X` label for a column statistic. */
        fun statLabel(x: Double): String = JsText.formatNumber(x, 4)

        fun delimiterName(d: String): String = when (d) {
            "\t" -> "Tab"
            "," -> "Comma"
            ";" -> "Semicolon"
            else -> d
        }

        /**
         * A column typed as its exact name, its name ignoring case and outer spaces, or its 1-based
         * number. Blank means none.
         */
        fun resolveColumn(ref: String, columns: List<String>): Int? {
            if (ref.isBlank()) return null
            val r = ref.trim()
            columns.indexOf(ref).takeIf { it >= 0 }?.let { return it }
            columns.indexOf(r).takeIf { it >= 0 }?.let { return it }
            columns.indexOfFirst { it.trim().equals(r, ignoreCase = true) }.takeIf { it >= 0 }?.let { return it }
            r.toIntOrNull()?.let { if (it in 1..columns.size) return it - 1 }
            val examples = columns.take(3).joinToString(", ") { "“$it”" }
            fail(ToolError.InvalidInput("There's no column called “$r”. Use a name such as $examples, or a number from 1 to ${columns.size}."))
        }
    }
}
