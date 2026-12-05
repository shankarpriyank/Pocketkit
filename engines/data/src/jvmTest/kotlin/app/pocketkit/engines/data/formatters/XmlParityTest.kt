package app.pocketkit.engines.data.formatters

import kotlin.test.Test
import kotlin.test.assertTrue

class XmlParityTest {
    @Test
    fun toolMatchesTheSite() {
        val m = Mismatches("xml tool")
        for (case in Fixtures.load("xml-formatter", "tool.json").arr) {
            val c = case.obj
            val text = c["text"]!!.str
            val mode = c["mode"]!!.str
            val indent = c["indent"]!!.str
            val r = c["result"]!!.obj
            val tag = "${text.take(60).replace("\n", "\\n")} [$mode $indent]"
            if (text.jsTrim().isEmpty()) {
                m.check("$tag empty", "", r["out"]!!.str)
                continue
            }
            val problem = XmlFormatter.check(text)
            val error = r.opt("error")?.str
            if (error != null) {
                m.check("$tag error", error, problem?.let { "Line ${it.line}, column ${it.column}: ${it.message}" })
                continue
            }
            if (problem != null) {
                m.fail(tag, "unexpected problem $problem")
                continue
            }
            val out = when (mode) {
                "minify" -> XmlFormatter.minify(text)
                "format" -> XmlFormatter.format(text, if (indent == "tab") "\t" else " ".repeat(indent.toInt()))
                else -> "✓ Well-formed XML"
            }
            m.check("$tag out", r["out"]!!.str, out)
            val s = r["stats"]!!.obj
            val actual = XmlFormatter.stats(text)
            m.check("$tag stats", listOf(s["elements"]!!.int, s["attributes"]!!.int, s["depth"]!!.int), listOf(actual.elements, actual.attributes, actual.depth))
        }
        m.assertNone()
        assertTrue(m.checked > 300)
    }
}
