package app.pocketkit.engines.text

import app.pocketkit.engine.FixedRandomSource
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolResult
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextCleanerParityTest {
    private fun esc(s: String) = s.take(160).map { if (it.code < 0x20 || it.code > 0x7e) "\\u%04x".format(it.code) else "$it" }.joinToString("")

    private fun options(o: JsonObject): Options = Options(o.mapValues { it.value.toValue() })

    private fun runCase(engine: TextCleanerEngine, text: String, o: JsonObject): String = runBlocking {
        val result = engine.run(ToolInput.Text(text), options(o)) as ToolResult.Text
        result.value
    }

    @Test
    fun cleanAndExtractMatchSite() {
        val cases = Fixtures.load("text-cleaner/clean-extract.json")["cases"]!!.arr
        val engine = TextCleanerEngine(FixedRandomSource(byteArrayOf(1)))
        val failures = cases.mapNotNull { c ->
            val o = c.obj
            val actual = runCase(engine, o["text"]!!.str, o["options"]!!.obj)
            val expected = o["expected"]!!.str
            if (actual != expected) "${o["name"]!!.str} on ${o["input"]!!.str}:\n  expected ${esc(expected)}\n  got      ${esc(actual)}" else null
        }
        assertTrue(failures.isEmpty(), "${failures.size}/${cases.size} differ:\n" + failures.take(12).joinToString("\n"))
    }

    @Test
    fun shuffleMatchesSiteWithTheSameRandomBytes() {
        val root = Fixtures.load("text-cleaner/shuffle.json")
        val stream = root["streamHex"]!!.str.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        for (c in root["cases"]!!.arr) {
            val o = c.obj
            val engine = TextCleanerEngine(FixedRandomSource(stream))
            assertEquals(o["expected"]!!.str, runCase(engine, o["text"]!!.str, o["options"]!!.obj), "shuffle ${o["input"]!!.str} ${o["options"]}")
        }
    }

    @Test
    fun presetsHideWhatTheyFix() = runBlocking {
        val engine = TextCleanerEngine(FixedRandomSource(byteArrayOf(3, 1, 4, 1, 5)))
        assertTrue(engine.spec(Preset(mapOf("ops" to "trimLines"))).options.isEmpty())
        assertEquals(listOf("ops"), engine.spec(Preset(mapOf("ops" to "sortNatural"))).options.map { it.key })
        assertEquals(listOf("unique"), engine.spec(Preset(mapOf("mode" to "extract", "kind" to "emails"))).options.map { it.key })
        assertTrue(engine.spec(Preset(mapOf("ops" to "shuffleLines"))).runMode is RunMode.OnAction)

        val sortPreset = Preset(mapOf("ops" to "sortNatural"))
        val sorted = engine.run(ToolInput.Text("file10\nfile2\nfile1"), Options.merge(engine.spec(sortPreset), sortPreset, emptyMap())) as ToolResult.Text
        assertEquals("file1\nfile2\nfile10", sorted.value)
        val az = engine.run(ToolInput.Text("file10\nfile2\nfile1"), Options.merge(engine.spec(sortPreset), sortPreset, mapOf("ops" to "sortAsc"))) as ToolResult.Text
        assertEquals("file1\nfile10\nfile2", az.value)

        val extractPreset = Preset(mapOf("mode" to "extract", "kind" to "emails"))
        val emails = engine.run(ToolInput.Text("a@b.co, a@b.co and c@d.io"), Options.merge(engine.spec(extractPreset), extractPreset, emptyMap())) as ToolResult.Text
        assertEquals("a@b.co\nc@d.io", emails.value)
        assertEquals("2 found", emails.summary?.detail)

        // The plain Text Cleaner: the site's default operations, then switches.
        val spec = engine.spec()
        val defaults = engine.run(ToolInput.Text("  b \n\na\n  b"), Options.merge(spec, Preset.Empty, emptyMap())) as ToolResult.Text
        assertEquals("b\na", defaults.value)
        val sortedToo = engine.run(ToolInput.Text("  b \n\na\n  b"), Options.merge(spec, Preset.Empty, mapOf("order" to "sortAsc"))) as ToolResult.Text
        assertEquals("a\nb", sortedToo.value)
    }
}
