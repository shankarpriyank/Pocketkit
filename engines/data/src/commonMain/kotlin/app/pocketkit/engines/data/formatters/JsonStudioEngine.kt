package app.pocketkit.engines.data.formatters

import app.pocketkit.engine.ChoiceItem
import app.pocketkit.engine.Chip
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.JsNumbers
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
import app.pocketkit.engine.Condition
import app.pocketkit.engine.fail

/**
 * JSON Studio and its presets: json-formatter and json-validator (`view: raw`), json-viewer
 * (`view: tree`) and json-schema (`view: schema`). Raw and tree show the formatted JSON;
 * schema, YAML and CSV views show the site's conversions; table shows the rows as CSV.
 */
class JsonStudioEngine : ToolEngine {
    override val implId: String = "json-studio"

    override fun spec(preset: Preset): ToolSpec {
        val options = buildList {
            if (preset["view"] == null) {
                add(
                    OptionSpec.Choice(
                        key = "view",
                        label = "View",
                        choices = VIEWS.map { (value, label) -> ChoiceItem(value, label) },
                        default = "raw",
                    ),
                )
            }
            add(
                OptionSpec.Choice(
                    key = "indent",
                    label = "Indent",
                    choices = listOf(
                        ChoiceItem("2", "2 spaces"),
                        ChoiceItem("4", "4 spaces"),
                        ChoiceItem("tab", "Tab"),
                        ChoiceItem("minify", "Minify"),
                    ),
                    default = "2",
                    visibleWhen = Condition("view", setOf("raw", "tree")),
                ),
            )
            add(OptionSpec.Toggle("sortKeys", "Sort keys A–Z", default = false, visibleWhen = Condition("view", setOf("raw", "tree"))))
            add(OptionSpec.Toggle("lines", "JSON Lines", default = false, subtitle = "One value per line"))
        }
        return ToolSpec(
            implId = implId,
            input = InputSpec.Text(
                placeholder = "Paste JSON here, or open a .json file",
                acceptsFiles = listOf("application/json", ".json", ".jsonl", ".ndjson", ".geojson", "text/plain"),
                mono = true,
            ),
            options = options,
            layout = ToolLayout.Code,
            runMode = RunMode.Live,
            note = when (preset.string("view")) {
                "tree" -> "Shows the formatted JSON with its structure counts"
                "schema" -> "Infers a JSON Schema (draft 2020-12) from your sample"
                else -> null
            },
        )
    }

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val text = (input as? ToolInput.Text)?.value ?: ""
        val lines = options.bool("lines")
        if (text.jsTrim().isEmpty()) {
            return ToolResult.Text("", TextFormat.Json, summary = Summary(detail = "Paste, type or open JSON"))
        }
        val parsed = if (lines) SiteJson.parseLines(text) else SiteJson.parse(text)
        val value = when (parsed) {
            is JsonParseResult.Ok -> parsed.value
            is JsonParseResult.Failed -> fail(ToolError.InvalidInput(parsed.error.message, parsed.error.line, parsed.error.column))
        }
        val stats = JsonStudio.stats(value)
        val label = if (lines) "Valid JSON Lines" else "Valid JSON"
        val view = options.string("view", "raw").takeIf { v -> VIEWS.any { it.first == v } } ?: "raw"
        progress(0.5f)
        return when (view) {
            "schema" -> {
                guardDepth(stats)
                textResult(JsonStudio.schemaText(value), TextFormat.Json, label, "data.schema.json", "application/schema+json")
            }
            "yaml" -> {
                guardDepth(stats)
                textResult(YamlDumper.dump(value, indent = 2, lineWidth = 120), TextFormat.Yaml, label, "data.yaml", "application/yaml")
            }
            "csv", "table" -> {
                val csv = try {
                    JsonStudio.toCsv(value)
                } catch (e: JsonStudio.NotTabular) {
                    fail(ToolError.InvalidInput(e.message ?: "Could not convert."))
                }
                val result = textResult(csv, TextFormat.Csv, label, "data.csv", "text/csv")
                if (view == "table") {
                    val records = JsonStudio.findRecords(value)!!
                    val columns = JsonStudio.toTable(records.records).columns.size
                    val detail = "${JsonStudio.formatNumber(records.records.size.toDouble())} rows from ${records.path} · " +
                        "$columns columns · nested keys flattened with dot notation"
                    result.copy(summary = result.summary?.copy(detail = detail))
                } else {
                    result
                }
            }
            else -> {
                val formatted = format(value, options.string("indent", "2"), options.bool("sortKeys"), lines)
                textResult(formatted, TextFormat.Json, label, "data.json", "application/json", documentSection(text, stats))
            }
        }
    }

    private fun guardDepth(stats: JsonStats) {
        if (stats.depth > MAX_CONVERT_DEPTH) {
            fail(ToolError.Unsupported("This JSON is nested more than 1,000 levels deep, which is too deep for this view."))
        }
    }

    private fun textResult(
        text: String,
        format: TextFormat,
        label: String,
        fileName: String,
        mimeType: String,
        sections: List<ReportSection> = emptyList(),
    ): ToolResult.Text {
        val chip = "$label · ${linesLabel(countLines(text))} · ${sizeLabel(text.utf8Length())}"
        return ToolResult.Text(
            value = text,
            format = format,
            summary = Summary(chips = listOf(Chip(chip, Tone.Success))),
            sections = sections,
            fileName = fileName,
            mimeType = mimeType,
        )
    }

    private fun documentSection(input: String, s: JsonStats): List<ReportSection> {
        val n = { x: Int -> JsonStudio.formatNumber(x.toDouble()) }
        return listOf(
            ReportSection(
                title = "Document",
                style = SectionStyle.Metrics,
                items = listOf(
                    ReportItem("Size", JsonStudio.formatBytes(input.utf8Length().toDouble())),
                    ReportItem("Depth", s.depth.toString()),
                    ReportItem("Keys", n(s.keys)),
                    ReportItem("Unique keys", n(s.uniqueKeys)),
                    ReportItem("Objects", n(s.objects)),
                    ReportItem("Arrays", n(s.arrays)),
                    ReportItem("Values", n(s.strings + s.numbers + s.booleans + s.nulls)),
                ),
            ),
        )
    }

    companion object {
        val VIEWS = listOf(
            "raw" to "Raw",
            "tree" to "Tree",
            "table" to "Table",
            "schema" to "Schema",
            "yaml" to "YAML",
            "csv" to "CSV",
        )

        private const val MAX_CONVERT_DEPTH = 1000

        /** The worker's `format`: indent "2", "4", "tab" or "minify"; JSON Lines minify prints one value per line. */
        fun format(value: JsValue, indent: String, sortKeys: Boolean, lines: Boolean): String {
            val gap = when (indent) {
                "minify" -> ""
                "tab" -> "\t"
                "4" -> "    "
                else -> "  "
            }
            if (lines && value is JsArray && gap.isEmpty()) {
                return value.items.joinToString("\n") { JsonPrinter.stringify(it, "", sortKeys) } + "\n"
            }
            return JsonPrinter.stringify(value, gap, sortKeys)
        }

        internal fun linesLabel(lines: Int): String = "${JsNumbers.jsToLocaleString(lines.toLong())} ${if (lines == 1) "line" else "lines"}"

        internal fun sizeLabel(bytes: Long): String = when {
            bytes == 1L -> "1 byte"
            bytes < 1024 -> "$bytes bytes"
            else -> JsonStudio.formatBytes(bytes.toDouble())
        }
    }
}
