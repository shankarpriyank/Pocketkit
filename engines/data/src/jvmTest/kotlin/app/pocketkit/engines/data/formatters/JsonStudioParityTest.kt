package app.pocketkit.engines.data.formatters

import kotlin.test.Test
import kotlin.test.assertTrue

class JsonStudioParityTest {

    private fun indentOption(el: kotlinx.serialization.json.JsonElement): String {
        val p = el as kotlinx.serialization.json.JsonPrimitive
        return if (p.isString) (if (p.content == "\t") "tab" else p.content) else when (p.content) {
            "0" -> "minify"
            else -> p.content
        }
    }

    private fun parse(text: String, lines: Boolean) = if (lines) SiteJson.parseLines(text) else SiteJson.parse(text)

    private fun label(text: String, extra: String) = "${text.take(60).replace("\n", "\\n")} [$extra]"

    @Test
    fun formatMatchesTheSite() {
        val m = Mismatches("format")
        for (case in Fixtures.load("json-studio", "format.json").arr) {
            val c = case.obj
            val text = c["text"]!!.str
            val indent = indentOption(c["indent"]!!)
            val sortKeys = c["sortKeys"]!!.bool
            val lines = c["lines"]!!.bool
            val result = c["result"]!!.obj
            val tag = label(text, "indent=$indent sort=$sortKeys lines=$lines")
            when (val parsed = parse(text, lines)) {
                is JsonParseResult.Ok -> {
                    if (!result["ok"]!!.bool) {
                        m.fail(tag, "expected error ${result["error"]}")
                    } else {
                        m.check(tag, result["text"]!!.str, JsonStudioEngine.format(parsed.value, indent, sortKeys, lines))
                    }
                }
                is JsonParseResult.Failed -> {
                    if (result["ok"]!!.bool) {
                        m.fail(tag, "unexpected error ${parsed.error.message} at ${parsed.error.line}:${parsed.error.column}")
                    } else {
                        val e = result["error"]!!.obj
                        m.check("$tag message", e["message"]!!.str, parsed.error.message)
                        m.check("$tag line", e["line"]!!.int, parsed.error.line)
                        m.check("$tag column", e["column"]!!.int, parsed.error.column)
                        m.check("$tag offset", e["offset"]!!.int, parsed.error.offset)
                    }
                }
            }
        }
        m.assertNone()
        assertTrue(m.checked > 500)
    }

    @Test
    fun viewsMatchTheSite() {
        val m = Mismatches("views")
        for (case in Fixtures.load("json-studio", "views.json").arr) {
            val c = case.obj
            val text = c["text"]!!.str
            val lines = c["lines"]!!.bool
            val tag = label(text, "lines=$lines")
            val parsed = parse(text, lines)
            val analyze = c["analyze"]!!.obj
            if (parsed is JsonParseResult.Failed) {
                m.check("$tag analyze ok", analyze["ok"]!!.bool, false)
                continue
            }
            val value = (parsed as JsonParseResult.Ok).value
            m.check("$tag analyze ok", analyze["ok"]!!.bool, true)
            val stats = JsonStudio.stats(value)
            val es = analyze["stats"]!!.obj
            m.check(
                "$tag stats",
                listOf("depth", "objects", "arrays", "keys", "uniqueKeys", "strings", "numbers", "booleans", "nulls").map { es[it]!!.int },
                listOf(stats.depth, stats.objects, stats.arrays, stats.keys, stats.uniqueKeys, stats.strings, stats.numbers, stats.booleans, stats.nulls),
            )
            m.check("$tag bytes", analyze["bytes"]!!.int.toLong(), text.utf8Length())
            m.check("$tag schema", c["schema"]!!.obj["text"]!!.str, JsonStudio.schemaText(value))
            m.check("$tag yaml", c["yaml"]!!.obj["text"]!!.str, YamlDumper.dump(value, indent = 2, lineWidth = 120))
            val csv = c["csv"]!!.obj
            val actualCsv = try {
                JsonStudio.toCsv(value)
            } catch (e: JsonStudio.NotTabular) {
                "throws: ${e.message}"
            }
            val expectedCsv = csv.opt("throws")?.let { "throws: ${it.str}" } ?: csv["text"]!!.str
            m.check("$tag csv", expectedCsv, actualCsv)
        }
        m.assertNone()
    }

    @Test
    fun sizeHelpersMatchTheSite() {
        val m = Mismatches("helpers")
        val h = Fixtures.load("json-studio", "helpers.json").obj
        for (c in h["formatBytes"]!!.arr) m.check("bytes ${c.obj["n"]}", c.obj["out"]!!.str, JsonStudio.formatBytes(c.obj["n"]!!.str.toDouble()))
        for (c in h["formatNumber"]!!.arr) m.check("number ${c.obj["n"]}", c.obj["out"]!!.str, JsonStudio.formatNumber(c.obj["n"]!!.str.toDouble()))
        m.assertNone()
    }
}
