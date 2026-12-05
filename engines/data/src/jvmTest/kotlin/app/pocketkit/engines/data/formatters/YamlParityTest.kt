package app.pocketkit.engines.data.formatters

import kotlin.test.Test
import kotlin.test.assertTrue

class YamlParityTest {

    @Test
    fun toolMatchesTheSite() {
        val m = Mismatches("yaml tool")
        for (case in Fixtures.load("yaml-formatter", "tool.json").arr) {
            val c = case.obj
            val text = c["text"]!!.str
            val mode = c["mode"]!!.str
            val indent = c["indent"]!!.str.toInt()
            val sortKeys = c["sortKeys"]!!.bool
            val r = c["result"]!!.obj
            val tag = "${text.take(70).replace("\n", "\\n")} [$mode indent=$indent sort=$sortKeys]"
            val actual: Any = try {
                YamlFormatterEngine.convert(text, mode, indent, sortKeys)
            } catch (e: YamlException) {
                e
            } catch (e: Exception) {
                e
            }
            val error = r.opt("error")?.str
            if (error == null) {
                if (actual !is YamlToolOutput) {
                    m.fail(tag, "unexpected failure $actual ${(actual as? YamlException)?.let { "at ${it.line + 1}:${it.column + 1}" }}")
                } else {
                    m.check("$tag out", r["out"]!!.str, actual.text)
                    m.check("$tag docs", r["docs"]!!.int, actual.documents)
                }
            } else if (r.opt("native") != null) {
                // JSON.parse and JSON.stringify messages are the browser's own; only check that we fail too.
                if (actual is YamlToolOutput) m.fail(tag, "expected a failure like: $error")
            } else {
                if (actual !is YamlException) {
                    m.fail(tag, "expected $error, got $actual")
                } else {
                    m.check("$tag error", error, "Line ${actual.line + 1}, column ${actual.column + 1}: ${actual.reason}")
                }
            }
        }
        m.assertNone()
        assertTrue(m.checked > 600)
    }

    private fun shape(s: String, name: String): JsValue = when (name) {
        "top" -> JsString(s)
        "value" -> JsObject().also { it["key"] = JsString(s) }
        "item" -> JsArray(mutableListOf(JsString(s)))
        "key" -> JsObject().also { it[s] = JsNumber(1.0) }
        else -> JsObject().also { a ->
            a["a"] = JsObject().also { b ->
                b["b"] = JsArray(mutableListOf(JsString(s), JsObject().also { it["c"] = JsString(s) }))
            }
        }
    }

    @Test
    fun dumpMatchesTheLibrary() {
        val m = Mismatches("yaml dump")
        for (case in Fixtures.load("yaml-formatter", "dump.json").arr) {
            val c = case.obj
            val s = c["s"]!!.str
            val name = c["shape"]!!.str
            val lineWidth = c["lineWidth"]!!.int
            val indent = c["indent"]!!.int
            val out = c["out"]!!.obj
            val tag = "${s.take(50).replace("\n", "\\n")} [$name width=$lineWidth indent=$indent]"
            m.check(tag, out["text"]!!.str, YamlDumper.dump(shape(s, name), indent, lineWidth))
        }
        m.assertNone()
        assertTrue(m.checked > 1900)
    }
}
