package app.pocketkit.engines.data.formatters

import app.pocketkit.engine.EngineCatalog
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolException
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

class FormatterEnginesTest {
    private val catalog = EngineCatalog(formatterEngines)

    /** Every registry tool these engines back, with its preset from tools/registry/registry.json. */
    private val tools = mapOf(
        "json-studio" to ("json-studio" to emptyMap<String, Any?>()),
        "json-formatter" to ("json-studio" to mapOf("view" to "raw")),
        "json-validator" to ("json-studio" to mapOf("view" to "raw")),
        "json-viewer" to ("json-studio" to mapOf("view" to "tree")),
        "json-schema" to ("json-studio" to mapOf("view" to "schema")),
        "yaml-formatter" to ("yaml-formatter" to emptyMap()),
        "yaml-json" to ("yaml-formatter" to mapOf("mode" to "to-json")),
        "xml-formatter" to ("xml-formatter" to emptyMap()),
        "xml-validator" to ("xml-formatter" to mapOf("mode" to "validate")),
        "sql-formatter" to ("sql-formatter" to emptyMap()),
        "sql-minifier" to ("sql-formatter" to mapOf("mode" to "minify")),
    )

    private val samples = mapOf(
        "json-studio" to """{"b": [1, 2.0, {"a": null}], "a": "x"}""",
        "yaml-formatter" to "a: 1\nlist: [x, y]\n",
        "xml-formatter" to "<a><b x='1'>t</b></a>",
        "sql-formatter" to "select a, b from t where c = 1",
    )

    private fun run(tool: String, text: String, user: Map<String, Any?> = emptyMap()): ToolResult = runBlocking {
        val (impl, presetValues) = tools.getValue(tool)
        val engine = catalog[impl]!!
        val preset = Preset(presetValues)
        engine.run(ToolInput.Text(text), Options.merge(engine.spec(preset), preset, user))
    }

    private fun invalid(tool: String, text: String, user: Map<String, Any?> = emptyMap()): ToolError.InvalidInput {
        val e = assertFailsWith<ToolException> { run(tool, text, user) }
        return e.error as ToolError.InvalidInput
    }

    @Test
    fun everyToolHasACodeLayoutLiveSpecAndRuns() {
        assertEquals(setOf("json-studio", "yaml-formatter", "xml-formatter", "sql-formatter"), catalog.implIds)
        for ((tool, pair) in tools) {
            val (impl, presetValues) = pair
            val spec = catalog[impl]!!.spec(Preset(presetValues))
            assertEquals(impl, spec.implId)
            assertEquals(ToolLayout.Code, spec.layout, tool)
            assertEquals(RunMode.Live, spec.runMode, tool)
            val input = spec.input as InputSpec.Text
            assertTrue(input.mono, tool)
            assertTrue(input.acceptsFiles.isNotEmpty(), tool)
            val result = run(tool, samples.getValue(impl)) as ToolResult.Text
            assertTrue(result.value.isNotEmpty(), tool)
            assertTrue(result.summary != null, tool)
        }
    }

    @Test
    fun jsonFormatterShowsTheDesignChipAndStats() {
        val r = run("json-formatter", """{"b": [1, 2.0], "a": "x"}""") as ToolResult.Text
        assertEquals("{\n  \"b\": [\n    1,\n    2\n  ],\n  \"a\": \"x\"\n}", r.value)
        assertEquals(TextFormat.Json, r.format)
        assertEquals("Valid JSON · 7 lines · 41 bytes", r.summary!!.chips.single().label)
        assertEquals("Document", r.sections.single().title)
        val sorted = run("json-formatter", """{"b": 1, "a": 2}""", mapOf("indent" to "minify", "sortKeys" to true)) as ToolResult.Text
        assertEquals("""{"a":2,"b":1}""", sorted.value)
        assertEquals("Valid JSON · 1 line · 13 bytes", sorted.summary!!.chips.single().label)
        val tab = run("json-formatter", "[1]", mapOf("indent" to "tab")) as ToolResult.Text
        assertEquals("[\n\t1\n]", tab.value)
        assertEquals("", (run("json-formatter", "  \n") as ToolResult.Text).value)
    }

    @Test
    fun jsonErrorsCarryLineColumnAndTheSiteWording() {
        val e = invalid("json-validator", "{\n  \"a\": 1,\n}")
        assertEquals("Trailing comma before “}” is not allowed in JSON.", e.message)
        assertEquals(3, e.line)
        assertEquals(1, e.column)
        val single = invalid("json-validator", "{'a': 1}")
        assertEquals("Expected a property name in double quotes, found a single quote (JSON strings require double quotes).", single.message)
        assertEquals(1 to 2, single.line to single.column)
    }

    @Test
    fun jsonViewsAndPresets() {
        val schema = run("json-schema", """{"id": 1, "tags": ["a"]}""") as ToolResult.Text
        assertTrue(schema.value.startsWith("{\n  \"\$schema\": \"https://json-schema.org/draft/2020-12/schema\""))
        val tree = run("json-viewer", "[1]") as ToolResult.Text
        assertEquals("[\n  1\n]", tree.value)
        val yaml = run("json-studio", """{"a": [1, "yes"]}""", mapOf("view" to "yaml")) as ToolResult.Text
        assertEquals("a:\n  - 1\n  - 'yes'\n", yaml.value)
        val csv = run("json-studio", """[{"a": 1, "b": {"c": "x,y"}}]""", mapOf("view" to "csv")) as ToolResult.Text
        assertEquals("a,b.c\n1,\"x,y\"", csv.value)
        val table = run("json-studio", """{"rows": [{"a": 1}, {"a": 2}]}""", mapOf("view" to "table")) as ToolResult.Text
        assertEquals("2 rows from $.rows · 1 columns · nested keys flattened with dot notation", table.summary!!.detail)
        assertEquals("This JSON value is not an object or array, so it can't be turned into rows.", invalid("json-studio", "42", mapOf("view" to "csv")).message)
        val lines = run("json-studio", "{\"a\":1}\n{\"b\":2}", mapOf("lines" to true, "indent" to "minify")) as ToolResult.Text
        assertEquals("{\"a\":1}\n{\"b\":2}\n", lines.value)
        assertTrue(catalog["json-studio"]!!.spec(Preset(mapOf("view" to "raw"))).options.none { it.key == "view" })
        assertTrue(catalog["json-studio"]!!.spec().options.any { it.key == "view" })
    }

    @Test
    fun yamlModesAndErrors() {
        val json = run("yaml-json", "a: 1\nb: [x, 2]\n") as ToolResult.Text
        assertEquals("{\n  \"a\": 1,\n  \"b\": [\n    \"x\",\n    2\n  ]\n}", json.value)
        assertEquals(TextFormat.Json, json.format)
        assertEquals("Valid · 1 document", json.summary!!.chips.single().label)
        val back = run("yaml-json", """{"a": [1, {"b": null}]}""", mapOf("mode" to "from-json")) as ToolResult.Text
        assertEquals("a:\n  - 1\n  - b: null\n", back.value)
        val e = invalid("yaml-formatter", "a: 1\na: 2\n")
        assertEquals("duplicated mapping key", e.message)
        assertEquals(2 to 1, e.line to e.column)
        assertTrue(invalid("yaml-formatter", "a: &x [*x]\n").message.contains("alias"))
        val two = run("yaml-formatter", "---\na: 1\n---\nb: 2\n", mapOf("indent" to "4", "sortKeys" to true)) as ToolResult.Text
        assertEquals("a: 1\n---\nb: 2\n", two.value)
        assertEquals("Valid · 2 documents", two.summary!!.chips.single().label)
    }

    @Test
    fun xmlModesAndErrors() {
        val v = run("xml-validator", "<a><b/></a>") as ToolResult.Text
        assertEquals("✓ Well-formed XML", v.value)
        assertEquals("Well-formed · 2 elements · depth 1", v.summary!!.chips.single().label)
        val f = run("xml-formatter", "<a><b>t</b></a>", mapOf("indent" to "4")) as ToolResult.Text
        assertEquals("<a>\n    <b>t</b>\n</a>", f.value)
        val e = invalid("xml-formatter", "<a>\n<b></c>\n</a>")
        assertEquals("Expected </b> but found </c>", e.message)
        assertEquals(2 to 4, e.line to e.column)
    }

    @Test
    fun sqlModesAndErrors() {
        val m = run("sql-minifier", "select a,\n  b -- note\nfrom t") as ToolResult.Text
        assertEquals("select a,b from t", m.value)
        assertEquals("Minified · 17 chars", m.summary!!.chips.single().label)
        val f = run("sql-formatter", "select a from t where b = 1", mapOf("keywordCase" to "lower", "tabWidth" to 4)) as ToolResult.Text
        assertEquals("select\n    a\nfrom\n    t\nwhere\n    b = 1", f.value)
        val e = invalid("sql-formatter", "select a from t ) x")
        assertEquals("Parse error at token: ) at line 1 column 17", e.message)
        assertEquals(1 to 17, e.line to e.column)
    }

    @Test
    fun largeInputsStayQuick() {
        val json = "[" + (1..20000).joinToString(",") { """{"id":$it,"name":"item $it","tags":["a","b"],"score":${it / 7.0}}""" } + "]"
        val sql = (1..150).joinToString("\n") { "select u.id, u.name, count(o.id) as c from users u left join orders o on o.user_id = u.id where u.x in (1, 2, 3) group by u.id;" }
        val yaml = (1..3000).joinToString("") { "item$it:\n  name: thing $it\n  list: [a, b, c]\n" }
        val times = listOf(
            "json" to { run("json-formatter", json) },
            "json-yaml" to { run("json-studio", json, mapOf("view" to "yaml")) },
            "yaml" to { run("yaml-formatter", yaml) },
            "sql" to { run("sql-formatter", sql) },
        ).map { (name, block) ->
            val start = System.nanoTime()
            block()
            name to (System.nanoTime() - start) / 1_000_000
        }
        println("Large input timings (ms): $times")
        for ((name, ms) in times) assertTrue(ms < 15_000, "$name took $ms ms")
    }
}
