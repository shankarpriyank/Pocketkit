package app.pocketkit.engines.utilities.units

import app.pocketkit.engine.ChoiceStyle
import app.pocketkit.engine.Condition
import app.pocketkit.engine.EngineCatalog
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.Keyboard
import app.pocketkit.engine.Notice
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.ReportItem
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.SectionStyle
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolException
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.Tone
import app.pocketkit.engine.isVisible
import app.pocketkit.engines.utilities.units.UnitFixtures.Mismatches
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The engines' specs and whole results, against what the site's component renders. */
class UnitConverterEngineTest {
    private val engine = UnitConverterEngine()
    private val tools = UnitFixtures.load("tools.json")

    private fun run(engine: ToolEngine, preset: Preset, user: Map<String, Any?>): ToolResult = runBlocking {
        engine.run(ToolInput.None, Options.merge(engine.spec(preset), preset, user))
    }

    private fun userOptions(state: JsonObject): Map<String, Any?> {
        val category = state["category"]!!.str
        return mapOf(
            "category" to category,
            "from_$category" to state["from"]!!.str,
            "to_$category" to state["to"]!!.str,
            "value" to state["value"]!!.str,
        )
    }

    @Test fun everyRenderedViewMatchesTheSite() {
        val cases = UnitFixtures.load("views.json")["cases"]!!.arr
        val m = Mismatches("view")
        for (case in cases) {
            val state = case.obj["state"]!!.obj
            val expected = case.obj["expected"]!!.obj
            val where = state.toString()
            if (!expected["valid"]!!.bool) {
                val error = assertFailsWith<ToolException>(where) { run(engine, Preset.Empty, userOptions(state)) }.error
                m.check(error == ToolError.InvalidInput("Enter a number")) { "$where: wrong error $error" }
                continue
            }
            val report = assertIs<ToolResult.Report>(run(engine, Preset.Empty, userOptions(state)), where)
            val rows = expected["rows"]!!.arr.map { it.obj }
            val toName = rows.first { it["id"]!!.str == expected["to"]!!.str }["name"]!!.str
            val summary = assertNotNull(report.summary, where)
            m.check(summary.headline == expected["result"]!!.str) { "$where: headline ${summary.headline} != ${expected["result"]}" }
            m.check(summary.detail == toName) { "$where: detail ${summary.detail} != $toName" }
            val note = expected["note"]!!.strOrNull
            m.check(summary.notice == note?.let { Notice(it, Tone.Neutral) }) { "$where: notice ${summary.notice}" }

            val section = report.sections.single()
            m.check(section.style == SectionStyle.Rows) { "$where: style ${section.style}" }
            m.check(section.title == expected["heading"]!!.str) { "$where: title ${section.title} != ${expected["heading"]}" }
            val expectedItems = rows.map {
                ReportItem(
                    label = it["name"]!!.str,
                    value = "${it["value"]!!.str} ${it["symbol"]!!.str}",
                    tone = if (it["current"]!!.bool) Tone.Accent else Tone.Neutral,
                )
            }
            m.check(section.items == expectedItems) { "$where: rows\n  ${section.items}\n  $expectedItems" }

            val expectedText = buildString {
                appendLine(expected["status"]!!.str)
                appendLine()
                appendLine(expected["heading"]!!.str)
                rows.forEach { appendLine("${it["name"]!!.str}: ${it["value"]!!.str} ${it["symbol"]!!.str}") }
            }.trimEnd()
            m.check(report.plainText == expectedText) { "$where: plainText\n${report.plainText}\n---\n$expectedText" }
        }
        m.assertNone()
    }

    @Test fun designExample() {
        val report = run(engine, Preset.Empty, mapOf("category" to "length", "from_length" to "km", "to_length" to "mi", "value" to "5"))
        assertIs<ToolResult.Report>(report)
        assertEquals("3.106855961", report.summary?.headline)
        assertEquals("Mile", report.summary?.detail)
        assertEquals("5 km in every length unit", report.sections.single().title)
        assertEquals(ReportItem("Meter", "5,000 m"), report.sections.single().items[4])
        assertEquals(ReportItem("Foot", "16,404.19948 ft"), report.sections.single().items[7])
    }

    @Test fun invalidNumbersAreInvalidInput() {
        for (value in listOf("", "   ", "abc", "1 000", "Infinity", "1e999", "0x", "--5")) {
            val error = assertFailsWith<ToolException>(value) { run(engine, Preset.Empty, mapOf("value" to value)) }.error
            assertEquals(ToolError.InvalidInput("Enter a number"), error, value)
        }
    }

    @Test fun fullSpecHasEveryCategoryAndPerCategoryUnitLists() {
        val spec = engine.spec()
        assertEquals("unit-converter", spec.implId)
        assertEquals(ToolLayout.Calculator, spec.layout)
        assertEquals(RunMode.Live, spec.runMode)
        assertEquals(InputSpec.None, spec.input)

        val category = assertIs<OptionSpec.Choice>(spec.options.first())
        assertEquals("category", category.key)
        assertEquals(ChoiceStyle.Chips, category.style)
        assertEquals("length", category.default)
        assertEquals(UnitCatalog.categories.map { it.id to it.name }, category.choices.map { it.value to it.label })
        assertEquals(
            listOf("Length", "Area", "Volume", "Mass", "Temperature", "Speed", "Time", "Data", "Pressure", "Energy", "Angle"),
            category.choices.map { it.label },
        )

        val value = assertIs<OptionSpec.TextField>(spec.options.last())
        assertEquals("value", value.key)
        assertEquals("1", value.default)
        assertEquals(Keyboard.Decimal, value.keyboard)

        // One From and one To dropdown per category, each visible only for its category,
        // defaulting to what the site selects when it opens on that category.
        val defaults = tools["presets"]!!.arr.associate {
            it.obj["preset"]!!.obj["category"]?.strOrNull to it.obj["initial"]!!.obj
        }
        for (c in UnitCatalog.categories) {
            val initial = defaults[c.id]!!
            for ((key, label, default) in listOf(
                Triple("from_${c.id}", "From", initial["from"]!!.str),
                Triple("to_${c.id}", "To", initial["to"]!!.str),
            )) {
                val option = assertIs<OptionSpec.Choice>(spec.options.single { it.key == key }, key)
                assertEquals(label, option.label)
                assertEquals(ChoiceStyle.Dropdown, option.style)
                assertEquals(default, option.default, key)
                assertEquals(Condition("category", setOf(c.id)), option.visibleWhen)
                assertEquals(c.units.map { it.id to "${it.name} (${it.symbol})" }, option.choices.map { it.value to it.label })
            }
        }
        assertEquals(1 + 2 * 11 + 1, spec.options.size)

        // With the defaults, exactly Category, From, To and Value are visible.
        val options = Options.merge(spec, Preset.Empty, emptyMap())
        assertEquals(listOf("category", "from_length", "to_length", "value"), spec.options.filter { options.isVisible(it) }.map { it.key })
        val switched = options.with("category", "temperature")
        assertEquals(listOf("category", "from_temperature", "to_temperature", "value"), spec.options.filter { switched.isVisible(it) }.map { it.key })
    }

    @Test fun openingStateMatchesTheSiteForEveryPreset() {
        for (p in tools["presets"]!!.arr) {
            val preset = Preset(p.obj["preset"]!!.obj.toPresetValues())
            val initial = p.obj["initial"]!!.obj
            val spec = engine.spec(preset)
            val options = Options.merge(spec, preset, emptyMap())
            val result = assertIs<ToolResult.Report>(runBlocking { engine.run(ToolInput.None, options) }, "$preset")
            val view = UnitFixtures.load("views.json")["cases"]!!.arr.first { it.obj["state"]!!.obj == initial }.obj["expected"]!!.obj
            assertEquals(view["result"]!!.str, result.summary?.headline, "$preset")
            assertEquals(view["heading"]!!.str, result.sections.single().title, "$preset")

            val category = UnitCatalog.categories.first { it.id == initial["category"]!!.str }
            val valid = (preset["category"] as? String)?.let { UnitCatalog.category(it) } != null
            if (valid) {
                // A preset fixes the category: no chips, and only that category's dropdowns.
                assertEquals(listOf("from_${category.id}", "to_${category.id}", "value"), spec.options.map { it.key }, "$preset")
                spec.options.forEach { assertNull(it.visibleWhen, "$preset ${it.key}") }
            } else {
                assertEquals("category", spec.options.first().key, "$preset")
            }
            assertEquals(initial["from"]!!.str, options.string("from_${category.id}"), "$preset")
            assertEquals(initial["to"]!!.str, options.string("to_${category.id}"), "$preset")
            assertEquals(initial["value"]!!.str, options.string("value"), "$preset")
        }
    }

    @Test fun everyPresetToolHasItsOwnEngineWithAFixedCategory() {
        val catalog = EngineCatalog(unitEngines)
        assertTrue(catalog.has("unit-converter"))
        val presetTools = tools["tools"]!!.arr.map { it.obj }.filter { it["preset"]!!.obj.isNotEmpty() }
        assertEquals(
            setOf("length-converter", "weight-converter", "temperature-converter", "speed-converter", "area-converter", "volume-converter", "bytes-converter"),
            presetTools.map { it["id"]!!.str }.toSet(),
        )
        assertEquals(presetTools.size + 1, unitEngines.size)
        for (tool in presetTools) {
            val id = tool["id"]!!.str
            val preset = Preset(tool["preset"]!!.obj.toPresetValues())
            val own = assertNotNull(catalog[id], id)
            // The tool's own engine shows the same screen as unit-converter opened with the tool's preset...
            assertEquals(engine.spec(preset).copy(implId = id), own.spec(), id)
            assertEquals(engine.spec(preset).copy(implId = id), own.spec(preset), id)
            // ...and gives the same result, whether or not the shell passes the preset along.
            val expected = run(engine, preset, emptyMap())
            assertEquals(expected, run(own, Preset.Empty, emptyMap()), id)
            assertEquals(expected, run(own, preset, emptyMap()), id)
            // Its category can't be changed from outside.
            assertEquals(expected, run(own, Preset.Empty, mapOf("category" to "angle")), id)
        }
    }

    @Test fun unknownUnitIdsFallBackLikeTheSite() {
        val report = run(engine, Preset.Empty, mapOf("category" to "speed", "from_speed" to "warp", "to_speed" to "warp", "value" to "36"))
        assertIs<ToolResult.Report>(report)
        assertEquals("36 m/s in every speed unit", report.sections.single().title)
        assertEquals("Kilometers per hour", report.summary?.detail)
        assertEquals("129.6", report.summary?.headline)
        // An unknown category falls back to the first one, as the site does for an unknown preset.
        val fallback = run(engine, Preset.Empty, mapOf("category" to "nope", "value" to "2"))
        assertIs<ToolResult.Report>(fallback)
        assertEquals("2 m in every length unit", fallback.sections.single().title)
    }
}
