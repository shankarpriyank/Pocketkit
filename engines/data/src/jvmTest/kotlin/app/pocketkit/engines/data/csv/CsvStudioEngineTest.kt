package app.pocketkit.engines.data.csv

import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.SectionStyle
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolException
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.isVisible
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** The engine as the shell drives it: presets from tools/registry/registry.json, options, results. */
class CsvStudioEngineTest {
    private val engine = CsvStudioEngine()

    private val presets = mapOf(
        "csv-studio" to Preset.Empty,
        "csv-analyzer" to Preset(mapOf("tab" to "columns")),
        "csv-missing" to Preset(mapOf("tab" to "columns")),
        "csv-chart" to Preset(mapOf("tab" to "chart")),
        "csv-cleaner" to Preset(mapOf("tab" to "table", "focus" to "clean")),
        "csv-duplicates" to Preset(mapOf("tab" to "table", "focus" to "clean")),
        "csv-split-column" to Preset(mapOf("tab" to "table", "focus" to "clean")),
        "csv-merge-columns" to Preset(mapOf("tab" to "table", "focus" to "clean")),
        "csv-sort-filter" to Preset(mapOf("tab" to "table")),
    )

    private fun run(tool: String, text: String, user: Map<String, Any?> = emptyMap()): ToolResult {
        val preset = presets.getValue(tool)
        val options = Options.merge(engine.spec(preset), preset, user)
        return runBlocking { engine.run(ToolInput.Text(text), options) }
    }

    private fun invalid(block: () -> Unit): ToolError.InvalidInput {
        val e = assertFailsWith<ToolException> { block() }
        return assertIs<ToolError.InvalidInput>(e.error)
    }

    @Test fun specsFollowThePresets() {
        assertEquals("csv-studio", engine.implId)
        assertEquals(1, csvEngines.size)
        for ((tool, preset) in presets) {
            val spec = engine.spec(preset)
            val input = assertIs<app.pocketkit.engine.InputSpec.Text>(spec.input, tool)
            assertTrue(input.mono, tool)
            assertEquals(listOf("text/csv", ".csv", ".tsv", "text/tab-separated-values"), input.acceptsFiles, tool)
            assertEquals(spec.options.map { it.key }.distinct(), spec.options.map { it.key }, "$tool has repeated keys")
            assertTrue(spec.options.any { it.key == "header" }, tool)
        }
        val studio = engine.spec(Preset.Empty)
        assertEquals(ToolLayout.Code, studio.layout)
        assertEquals(RunMode.Live, studio.runMode)
        assertEquals("table", (studio.options.first { it.key == "tab" } as OptionSpec.Choice).default)

        val analyzer = engine.spec(presets.getValue("csv-analyzer"))
        assertEquals(RunMode.Live, analyzer.runMode)
        assertEquals(listOf("header"), analyzer.options.map { it.key })

        val chart = engine.spec(presets.getValue("csv-chart"))
        assertEquals(listOf("kind", "x", "agg", "y", "search", "header"), chart.options.map { it.key })

        val cleaner = engine.spec(presets.getValue("csv-cleaner"))
        assertEquals(RunMode.OnAction("Clean"), cleaner.runMode)
        assertEquals("trim", (cleaner.options.first { it.key == "op" } as OptionSpec.Choice).default)

        val sortFilter = engine.spec(presets.getValue("csv-sort-filter"))
        assertEquals(RunMode.Live, sortFilter.runMode)
        assertEquals("none", (sortFilter.options.first { it.key == "op" } as OptionSpec.Choice).default)

        // Op fields show only for their operation.
        val options = Options.merge(cleaner, presets.getValue("csv-cleaner"), mapOf("op" to "split"))
        val visible = cleaner.options.filter { options.isVisible(it) }.map { it.key }
        assertTrue("delimiter" in visible && "col" in visible && "find" !in visible && "cols" !in visible, visible.toString())
    }

    @Test fun tableExportsWhatTheSiteDownloads() {
        val m = Mismatches("table export")
        for (c in CsvFixtures.cases("export.json")) {
            if (c["dataset"] != null || c["q"] != null) continue
            val text = CsvFixtures.corpus.getValue(c["name"].str!!)
            val format = c["format"].str!!
            val result = assertIs<ToolResult.Text>(run("csv-studio", text, mapOf("format" to format)))
            m.check("${c["name"].str} $format", c["text"].str, result.value)
            m.check("${c["name"].str} $format file", "data-clean.$format", result.fileName)
            m.check(
                "${c["name"].str} $format mime",
                mapOf("csv" to "text/csv", "tsv" to "text/tab-separated-values", "json" to "application/json")[format],
                result.mimeType,
            )
            m.check("${c["name"].str} $format text format", if (format == "json") TextFormat.Json else TextFormat.Csv, result.format)
        }
        m.assertNone()
    }

    @Test fun cleaningThroughOptionsMatchesTheSite() {
        val m = Mismatches("clean via options")
        for (c in CsvFixtures.cases("clean.json")) {
            val name = c["name"].str!!
            val (parsed, _) = CsvFixtures.loads.getValue(name)
            val columns = parsed.dataset.columns
            val op = c["op"]!!.jsonObject
            val col = op["col"]?.jsonPrimitive?.int
            val user = mutableMapOf<String, Any?>("op" to op["op"].str)
            if (col != null) user["col"] = columns[col]
            when (op["op"].str) {
                "rename" -> {
                    if (op["name"].str!!.isBlank()) continue
                    user["name"] = op["name"].str
                }
                "case" -> user["mode"] = op["mode"].str
                "convert" -> user["to"] = op["to"].str
                "fillMissing" -> user["value"] = op["value"].str
                "split" -> user["delimiter"] = op["delimiter"].str
                "merge" -> {
                    val cols = op["cols"]!!.ints
                    if (cols.any { columns[it].contains(',') || columns[it].isBlank() || columns.indexOf(columns[it]) != it }) continue
                    user["cols"] = cols.joinToString(", ") { columns[it] }
                    user["separator"] = op["separator"].str
                    user["name"] = op["name"].str
                }
                "findReplace" -> {
                    user["find"] = op["find"].str
                    user["replace"] = op["replace"].str
                    user["regex"] = op["regex"]!!.bool
                    user["caseSensitive"] = op["caseSensitive"]!!.bool
                    user["wholeCell"] = op["wholeCell"]!!.bool
                    (op["cols"] as? JsonArray)?.let { user["findCol"] = columns[it[0].jsonPrimitive.int] }
                }
            }
            // A column typed by name must name that column (the first match wins otherwise).
            if (col != null && columns.indexOf(columns[col]) != col) continue
            val result = assertIs<ToolResult.Text>(run("csv-cleaner", CsvFixtures.corpus.getValue(name), user))
            val expected = CsvExport.delimited(Dataset(c["columns"]!!.strings, c["rows"]!!.rows), CsvExport.delimiterFor("csv", parsed.delimiter))
            m.check("$name $op text", expected, result.value)
            m.check("$name $op headline", c["summary"].str, result.summary?.headline)
        }
        m.assertNone()
    }

    @Test fun sortAndFilterThroughOptionsMatchTheSite() {
        val m = Mismatches("sort & filter via options")
        for (c in CsvFixtures.cases("query.json")) {
            val name = c["name"].str!!
            val (parsed, _) = CsvFixtures.loads.getValue(name)
            val columns = parsed.dataset.columns
            val q = c["q"]!!.jsonObject
            val filters = q["filters"]!!.jsonArray.map { it.jsonObject }
            if (filters.size > 1) continue
            val user = mutableMapOf<String, Any?>("search" to (q["search"].str ?: ""))
            filters.firstOrNull()?.let { f ->
                val op = FilterOp.of(f["op"].str!!)!!
                if (op.needsValue && f["value"].str!!.isEmpty()) return@let
                user["filterCol"] = columns[f["col"]!!.jsonPrimitive.int]
                user["filterOp"] = op.id
                user["filterValue"] = f["value"].str
            }
            if (filters.isNotEmpty() && user["filterCol"] == null) continue
            (q["sort"] as? kotlinx.serialization.json.JsonObject)?.let { s ->
                user["sortCol"] = columns[s["col"]!!.jsonPrimitive.int]
                user["sortDir"] = s["dir"].str
            }
            val referenced = listOfNotNull(user["filterCol"], user["sortCol"]).map { it as String }
            if (referenced.any { columns.indexOf(it) != columns.lastIndexOf(it) }) continue
            val result = assertIs<ToolResult.Text>(run("csv-sort-filter", CsvFixtures.corpus.getValue(name), user))
            val expected = CsvExport.delimited(parsed.dataset, CsvExport.delimiterFor("csv", parsed.delimiter), c["indexes"]!!.ints)
            m.check("$name $q", expected, result.value)
        }
        m.assertNone()
    }

    @Test fun analysisReportsTheColumnPanelFigures() {
        val report = assertIs<ToolResult.Report>(run("csv-analyzer", CsvFixtures.corpus.getValue("simple")))
        assertEquals("4 rows × 3 columns", report.summary?.headline)
        assertEquals("Missing values: 8.3% · Duplicates: 0", report.summary?.detail)
        val overview = report.sections.first { it.title == "Overview" }
        assertEquals(SectionStyle.Metrics, overview.style)
        assertEquals(listOf("4", "3", "8.3%", "0"), overview.items.map { it.value })
        val missing = report.sections.first { it.title == "Missing values by column" }
        assertEquals(listOf("name" to "0.0%", "age" to "25.0%", "city" to "0.0%"), missing.items.map { it.label to it.value })
        assertEquals(0.25f, missing.items[1].fraction)
        val types = report.sections.first { it.title == "Column types" }
        assertEquals(SectionStyle.Chips, types.style)
        assertEquals(listOf("text", "integer", "text"), types.items.map { it.value })
        val age = report.sections.first { it.title == "age" }
        assertEquals(
            listOf("Type" to "integer", "Values" to "3", "Missing" to "1", "Unique" to "3", "Min" to "25", "Max" to "35",
                "Mean" to "30", "Median" to "30", "Std dev" to "5", "Sum" to "90"),
            age.items.map { it.label to it.value },
        )
        val city = report.sections.first { it.title == "city" }
        assertEquals(listOf("Min" to "Berlin", "Max" to "Paris", "Shortest" to "5 chars", "Longest" to "6 chars"), city.items.drop(4).map { it.label to it.value })
        val common = report.sections.first { it.title == "city · most common" }
        assertEquals(listOf("London" to "2", "Paris" to "1", "Berlin" to "1"), common.items.map { it.label to it.value })
        assertEquals(listOf(1f, 0.5f, 0.5f), common.items.map { it.fraction })
        assertNotNull(report.plainText)

        // Numbers use the site's four-decimal label, and distributions appear for spread-out number columns.
        val sales = assertIs<ToolResult.Report>(run("csv-missing", CsvFixtures.corpus.getValue("sales")))
        val (parsed, profile) = CsvFixtures.loads.getValue("sales")
        val priceIndex = parsed.dataset.columns.indexOf("price")
        val stats = CsvData.columnStats(parsed.dataset, priceIndex, profile.columns[priceIndex].type)
        val price = sales.sections.first { it.title == "price" }
        assertEquals(CsvStudioEngine.statLabel(stats.numbers!!.mean), price.items.first { it.label == "Mean" }.value)
        assertEquals(20, sales.sections.first { it.title == "price · distribution" }.items.size)
    }

    @Test fun ragged_rows_and_bad_quotes_show_the_site_warnings() {
        val result = assertIs<ToolResult.Text>(run("csv-studio", CsvFixtures.corpus.getValue("ragged")))
        assertEquals("3 rows had a different number of fields and were padded or trimmed.", result.summary?.notice?.text)
        val semicolon = assertIs<ToolResult.Text>(run("csv-duplicates", CsvFixtures.corpus.getValue("semicolon"), mapOf("op" to "dedupe")))
        assertEquals("Removed 1 duplicate rows", semicolon.summary?.headline)
        assertEquals("3 rows × 3 columns", semicolon.summary?.detail)
        assertEquals(listOf("Duplicates: 0", "Missing values: 0.0%", "Delimiter: Semicolon"), semicolon.summary?.chips?.map { it.label })
        assertTrue(semicolon.value.startsWith("Name;Preis;Datum\n"))
        val before = assertIs<ToolResult.Text>(run("csv-duplicates", CsvFixtures.corpus.getValue("semicolon"), mapOf("op" to "none")))
        assertEquals("Duplicates: 1", before.summary?.chips?.first()?.label)
    }

    @Test fun chartsBecomeBars() {
        val m = Mismatches("chart via options")
        for (c in CsvFixtures.cases("chart.json")) {
            val name = c["name"].str!!
            val q = c["q"]!!.jsonObject
            if (q["filters"]!!.jsonArray.isNotEmpty() || q["sort"] !is kotlinx.serialization.json.JsonNull) continue
            val (parsed, profile) = CsvFixtures.loads.getValue(name)
            val columns = parsed.dataset.columns
            val state = c["state"]!!.jsonObject
            val user = mutableMapOf<String, Any?>("search" to (q["search"].str ?: ""))
            state["kind"]?.let { user["kind"] = it.str }
            state["agg"]?.let { user["agg"] = it.str }
            state["x"]?.let { user["x"] = columns[it.jsonPrimitive.int] }
            state["y"]?.let { user["y"] = columns[it.jsonPrimitive.int] }
            val refs = listOfNotNull(user["x"], user["y"]).map { it as String }
            if (refs.any { columns.indexOf(it) != columns.lastIndexOf(it) }) continue
            val result = try {
                run("csv-chart", CsvFixtures.corpus.getValue(name), user)
            } catch (e: ToolException) {
                // Y must be a number column, as in the site's Y picker.
                val y = state["y"]?.jsonPrimitive?.int
                m.check("$name $state rejected", true, y != null && !profile.columns[y].type.isNumeric)
                continue
            }
            val report = assertIs<ToolResult.Report>(result)
            val points = c["result"]!!.jsonObject["points"]!!.jsonArray.map { it.jsonObject }
            val kind = c["spec"]!!.jsonObject["kind"].str
            val numeric = profile.columns.count { it.type.isNumeric }
            if ((kind == "histogram" || kind == "scatter") && numeric == 0) {
                m.check("$name $state", "This dataset has no numeric columns to plot.", report.summary?.headline)
                continue
            }
            if (points.isEmpty()) {
                m.check("$name $state", "No numeric data to plot for this selection.", report.summary?.headline)
                continue
            }
            val section = report.sections.single()
            val labels = c["labels"]!!.strings
            when (kind) {
                "scatter" -> {
                    m.check("$name $state style", SectionStyle.Rows, section.style)
                    m.check("$name $state y", labels.take(CsvStudioEngine.MAX_SCATTER_ROWS), section.items.map { it.value })
                }
                "pie" -> {
                    m.check("$name $state style", SectionStyle.Bars, section.style)
                    m.check("$name $state labels", points.map { it["label"].str }, section.items.map { it.label })
                    m.check("$name $state values", labels, section.items.map { it.value.substringBefore(" (") })
                }
                else -> {
                    m.check("$name $state style", SectionStyle.Bars, section.style)
                    m.check("$name $state labels", points.map { it["label"].str }, section.items.map { it.label })
                    m.check("$name $state values", labels, section.items.map { it.value })
                    m.check("$name $state fractions", true, section.items.all { (it.fraction ?: -1f) in 0f..1f })
                }
            }
        }
        m.assertNone()

        val pie = assertIs<ToolResult.Report>(run("csv-chart", CsvFixtures.corpus.getValue("simple"), mapOf("kind" to "pie", "x" to "city")))
        assertEquals(listOf("London" to "2 (50.0%)", "Paris" to "1 (25.0%)", "Berlin" to "1 (25.0%)"), pie.sections.single().items.map { it.label to it.value })
        assertEquals("Count by city", pie.summary?.headline)
        val bars = assertIs<ToolResult.Report>(run("csv-chart", CsvFixtures.corpus.getValue("sales"), mapOf("x" to "product")))
        val groups = CsvFixtures.loads.getValue("sales").first.dataset.rows.map { it[3] }.distinct().size
        assertEquals("${groups - 30} more groups not shown.", bars.summary?.notice?.text)
        assertEquals(30, bars.sections.single().items.size)
    }

    @Test fun problemsThePersonCanFix() {
        assertTrue(invalid { run("csv-studio", "") }.message.startsWith("There are no rows"))
        assertTrue(invalid { run("csv-studio", "  \n\n") }.message.startsWith("There are no rows"))
        assertEquals(
            "There's no column called “nope”. Use a name such as “name”, “age”, “city”, or a number from 1 to 3.",
            invalid { run("csv-sort-filter", CsvFixtures.corpus.getValue("simple"), mapOf("sortCol" to "nope")) }.message,
        )
        assertEquals(
            "The regular expression is invalid",
            invalid { run("csv-cleaner", CsvFixtures.corpus.getValue("simple"), mapOf("op" to "findReplace", "find" to "(", "regex" to true)) }.message,
        )
        assertEquals("Type the text to find", invalid { run("csv-cleaner", "a\n1", mapOf("op" to "findReplace")) }.message)
        assertEquals(
            "Name at least two columns to merge, separated by commas",
            invalid { run("csv-merge-columns", CsvFixtures.corpus.getValue("simple"), mapOf("op" to "merge", "cols" to "name")) }.message,
        )
        assertEquals(
            "Type the name or number of the column to split",
            invalid { run("csv-split-column", CsvFixtures.corpus.getValue("simple"), mapOf("op" to "split")) }.message,
        )
        assertEquals(
            "“city” isn't a number column. Pick a number column for Y.",
            invalid { run("csv-chart", CsvFixtures.corpus.getValue("simple"), mapOf("agg" to "sum", "y" to "city")) }.message,
        )
    }

    @Test fun columnsCanBeNamedLoosely() {
        val cols = listOf("Name", " Age ", "3", "city")
        assertEquals(0, CsvStudioEngine.resolveColumn("Name", cols))
        assertEquals(0, CsvStudioEngine.resolveColumn("name", cols))
        assertEquals(1, CsvStudioEngine.resolveColumn("age", cols))
        assertEquals(2, CsvStudioEngine.resolveColumn("3", cols))
        assertEquals(3, CsvStudioEngine.resolveColumn("4", cols))
        assertEquals(null, CsvStudioEngine.resolveColumn("  ", cols))
    }

    @Test fun studioSwitchesViews() {
        val text = CsvFixtures.corpus.getValue("simple")
        assertIs<ToolResult.Text>(run("csv-studio", text))
        assertIs<ToolResult.Report>(run("csv-studio", text, mapOf("tab" to "columns")))
        assertIs<ToolResult.Report>(run("csv-studio", text, mapOf("tab" to "chart")))
        val json = assertIs<ToolResult.Text>(run("csv-studio", text, mapOf("format" to "json", "sortCol" to "age", "sortDir" to "desc")))
        assertTrue(json.value.startsWith("[\n  {\n    \"name\": \"Carol\",\n    \"age\": 35,"), json.value)
        val headerless = assertIs<ToolResult.Text>(run("csv-studio", "1,2\n3,4\n", mapOf("header" to false)))
        assertEquals("Column 1,Column 2\n1,2\n3,4", headerless.value)
    }
}
