package app.pocketkit.engines.text

import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolResult
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CaseConverterParityTest {
    private fun esc(s: String) = s.take(60).map { if (it.code < 0x20 || it.code > 0x7e) "\\u%04x".format(it.code) else "$it" }.joinToString("")

    @Test
    fun everyCaseMatchesSite() {
        val root = Fixtures.load("case-converter/convert.json")
        val ids = root["cases"]!!.arr.map { it.str }
        assertEquals(ids.toSet(), CaseConversion.cases.map { it.first }.toSet(), "the site's full set of cases")
        val fixtures = root["fixtures"]!!.arr
        val failures = fixtures.mapNotNull { f ->
            val text = f.obj["text"]!!.str
            val case = f.obj["case"]!!.str
            val expected = f.obj["expected"]!!.str
            val actual = CaseConversion.convert(text, case)
            if (actual != expected) "$case(${esc(text)}): expected ${esc(expected)}, got ${esc(actual)}" else null
        }
        assertTrue(failures.isEmpty(), "${failures.size}/${fixtures.size} differ:\n" + failures.take(20).joinToString("\n"))
    }

    @Test
    fun presetsFixTheCaseAndHideTheChips() = runBlocking {
        val engine = CaseConverterEngine()
        assertTrue(engine.spec().options.single() is OptionSpec.Choice)
        val preset = Preset(mapOf("case" to "camel"))
        val spec = engine.spec(preset)
        assertTrue(spec.options.isEmpty())
        val result = engine.run(ToolInput.Text("Hello big world"), Options.merge(spec, preset, emptyMap())) as ToolResult.Text
        assertEquals("helloBigWorld", result.value)
        assertEquals(13, result.sections.single().items.size)
        val plain = engine.run(ToolInput.Text("Hello big world"), Options.merge(engine.spec(), Preset.Empty, mapOf("case" to "screamingSnake"))) as ToolResult.Text
        assertEquals("HELLO_BIG_WORLD", plain.value)
    }
}
