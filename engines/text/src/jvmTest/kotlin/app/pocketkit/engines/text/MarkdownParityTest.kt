package app.pocketkit.engines.text

import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolResult
import app.pocketkit.engines.text.markdown.Marked
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class MarkdownParityTest {
    private fun esc(s: String) = s.map { if (it == '\n') "⏎\n" else "$it" }.joinToString("")

    private fun diff(expected: String, actual: String): String {
        val i = expected.indices.firstOrNull { it >= actual.length || expected[it] != actual[it] } ?: expected.length
        val from = maxOf(0, i - 80)
        return "  at $i\n  expected …${esc(expected.substring(from, minOf(expected.length, i + 120)))}\n  got      …${esc(actual.substring(minOf(from, actual.length), minOf(actual.length, i + 120)))}"
    }

    @Test
    fun markedHtmlMatchesSite() {
        val cases = Fixtures.load("markdown-editor/render.json")["cases"]!!.arr
        val failures = cases.mapNotNull { c ->
            val o = c.obj
            val expected = o["marked"]!!.str
            val actual = runCatching { Marked.parse(o["markdown"]!!.str) }.getOrElse { "EXCEPTION $it" }
            if (actual != expected) "${o["name"]!!.str}:\n${diff(expected, actual)}" else null
        }
        assertTrue(failures.isEmpty(), "${failures.size}/${cases.size} differ:\n" + failures.joinToString("\n"))
    }

    @Test
    fun sanitizedHtmlMatchesSite() {
        val cases = Fixtures.load("markdown-editor/render.json")["cases"]!!.arr
        val failures = mutableListOf<String>()
        for (c in cases) {
            val o = c.obj
            for ((key, remote) in listOf("html" to false, "htmlRemote" to true)) {
                val expected = o[key]!!.str
                val actual = runCatching { MarkdownRendering.render(o["markdown"]!!.str, remote) }.getOrElse { "EXCEPTION $it" }
                if (actual != expected) failures += "${o["name"]!!.str} ($key):\n${diff(expected, actual)}"
            }
        }
        assertTrue(failures.isEmpty(), "${failures.size}/${cases.size * 2} differ:\n" + failures.joinToString("\n"))
    }

    /**
     * The harness serialises with jsdom, which leaves `<` and `>` raw inside attribute values; current
     * browsers (Chrome 138+, Firefox 140+), where the site runs, escape them, and so does the port.
     */
    private fun browserAttributes(html: String): String =
        Regex("=\"([^\"]*)\"").replace(html) { "=\"" + it.groupValues[1].replace("<", "&lt;").replace(">", "&gt;") + "\"" }

    /** Seeded random documents (parity/harness/markdown-editor/fuzz.mjs): every rule, edge cases, far-reaching blocks. */
    @Test
    fun fuzzDocumentsMatchSite() {
        val cases = Fixtures.load("markdown-editor/fuzz.json")["cases"]!!.arr
        val failures = mutableListOf<String>()
        var compared = 0
        for (c in cases) {
            val o = c.obj
            val markdown = o["markdown"]!!.str
            compared++
            val actual = runCatching { Marked.parse(markdown) }.getOrElse { "EXCEPTION $it " + it.stackTraceToString().lines().take(8).joinToString(" / ") }
            if (actual != o["marked"]!!.str) failures += "${o["name"]!!.str} (marked) ${esc(markdown.take(200))}:\n${diff(o["marked"]!!.str, actual)}"
            val html = o["html"] ?: continue
            compared++
            val rendered = runCatching { MarkdownRendering.render(markdown, false) }.getOrElse { "EXCEPTION $it" }
            val expected = browserAttributes(html.str)
            if (rendered != expected) failures += "${o["name"]!!.str} (html) ${esc(markdown.take(300))}:\n${diff(expected, rendered)}"
        }
        System.getProperty("pocketkit.dumpFailures")?.let { java.io.File(it).writeText(failures.joinToString("\n\n")) }
        assertTrue(failures.isEmpty(), "${failures.size}/$compared differ:\n" + failures.take(12).joinToString("\n"))
    }

    @Test
    fun engineReturnsHtmlForTheNativePreview() = runBlocking {
        val engine = MarkdownEditorEngine()
        val preset = Preset(mapOf("layout" to "preview"))
        val result = engine.run(ToolInput.Text("# Hi\n\n![x](https://e.com/x.png)"), Options.merge(engine.spec(preset), preset, emptyMap())) as ToolResult.Text
        assertEquals(TextFormat.Html, result.format)
        assertEquals("<h1>Hi</h1>\n<p><img alt=\"[remote image blocked: x]\" data-blocked-src=\"https://e.com/x.png\"></p>\n", result.value)
        val allowed = engine.run(ToolInput.Text("![x](https://e.com/x.png)"), Options.merge(engine.spec(), Preset.Empty, mapOf("allowRemoteImages" to true))) as ToolResult.Text
        assertEquals("<p><img src=\"https://e.com/x.png\" alt=\"x\"></p>\n", allowed.value)
    }

    @Test
    fun longDocumentsDoNotOverflowASmallStack() {
        val paragraph = (0 until 20_000).joinToString(" ") { "word$it" }
        val doc = paragraph + "\n\n" + (0 until 2_000).joinToString("\n") { "- item $it with *em* and `code`" } + "\n\n" +
            (0 until 2_000).joinToString("\n") { "> quoted line $it" }
        var error: Throwable? = null
        var length = 0
        val t = Thread(null, {
            try {
                length = MarkdownRendering.render(doc).length
            } catch (e: Throwable) {
                error = e
            }
        }, "small-stack", 512L * 1024)
        t.start()
        t.join()
        assertEquals(null, error, "rendering threw $error")
        assertTrue(length > doc.length)
    }
}
