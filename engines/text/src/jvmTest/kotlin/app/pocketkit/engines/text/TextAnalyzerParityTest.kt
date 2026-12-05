package app.pocketkit.engines.text

import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.SectionStyle
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolResult
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TextAnalyzerParityTest {
    private fun esc(s: String) = s.take(80).map { if (it.code < 0x20 || it.code > 0x7e) "\\u%04x".format(it.code) else "$it" }.joinToString("")

    @Test
    fun analyzeTextMatchesSite() {
        val cases = Fixtures.load("text-analyzer/analyze.json")["cases"]!!.arr
        val failures = mutableListOf<String>()
        var compared = 0
        for (c in cases) {
            val o = c.obj
            val text = o["text"]!!.str
            val wpm = o["wpm"]!!.int
            val dictionary = o["dictionary"]!!.jsonPrimitive.content == "true"
            val e = o["expected"]!!.obj
            val a = TextAnalysis.analyze(text, wpm)
            val checks = mutableListOf<Pair<String, Pair<Any?, Any?>>>(
                "characters" to (e["characters"]!!.int to a.characters),
                "charactersNoSpaces" to (e["charactersNoSpaces"]!!.int to a.charactersNoSpaces),
                "sentences" to (e["sentences"]!!.int to a.sentences),
                "paragraphs" to (e["paragraphs"]!!.int to a.paragraphs),
                "lines" to (e["lines"]!!.int to a.lines),
                "bytes" to (e["bytes"]!!.int to a.bytes),
            )
            // Chinese, Japanese and Thai words come from ICU dictionaries (not ported): skip word figures.
            if (!dictionary) {
                checks += listOf(
                    "words" to (e["words"]!!.int to a.words),
                    "uniqueWords" to (e["uniqueWords"]!!.int to a.uniqueWords),
                    "readingTimeMin" to (e["readingTimeMin"]!!.jsonPrimitive.double to a.readingTimeMin),
                    "speakingTimeMin" to (e["speakingTimeMin"]!!.jsonPrimitive.double to a.speakingTimeMin),
                    "avgSentenceWords" to (e["avgSentenceWords"]!!.jsonPrimitive.double to a.avgSentenceWords),
                    "avgWordLength" to (e["avgWordLength"]!!.jsonPrimitive.double to a.avgWordLength),
                    "longestWord" to (e["longestWord"]!!.str to a.longestWord),
                    "topWords" to (e["topWords"]!!.arr.map { it.arr[0].str to it.arr[1].int } to a.topWords),
                )
            }
            for ((name, pair) in checks) {
                compared++
                if (pair.first != pair.second) failures += "${esc(text)} (wpm $wpm) $name: expected ${pair.first}, got ${pair.second}"
            }
        }
        assertTrue(failures.isEmpty(), "${failures.size}/$compared differ:\n" + failures.take(20).joinToString("\n"))
    }

    @Test
    fun formatMinutesMatchesSite() {
        for (c in Fixtures.load("text-analyzer/format-minutes.json")["cases"]!!.arr) {
            val m = c.obj["minutes"]!!.jsonPrimitive.double
            assertEquals(c.obj["expected"]!!.str, TextAnalysis.formatMinutes(m), "formatMinutes($m)")
        }
    }

    @Test
    fun formatNumberMatchesSite() {
        for (c in Fixtures.load("text-analyzer/format-number.json")["cases"]!!.arr) {
            val v = c.obj["value"]!!.jsonPrimitive.double
            assertEquals(c.obj["expected"]!!.str, TextAnalysis.formatNumber(v), "formatNumber($v)")
        }
    }

    @Test
    fun engineReportFollowsTheDesign() = runBlocking {
        val engine = TextAnalyzerEngine()
        val spec = engine.spec(Preset(mapOf("focus" to "words")))
        val options = Options.merge(spec, Preset(mapOf("focus" to "words")), emptyMap())
        val result = engine.run(ToolInput.Text("Hello world. Hello again!\n\nSecond paragraph here."), options) as ToolResult.Report
        val metrics = result.sections.first { it.style == SectionStyle.Metrics }
        assertEquals(listOf("Words", "Characters", "Sentences", "Paragraphs", "Reading", "Speaking"), metrics.items.map { it.label })
        assertEquals(listOf("7", "49", "3", "2", "2 sec", "3 sec"), metrics.items.map { it.value })
        val bars = result.sections.first { it.style == SectionStyle.Bars }
        assertEquals("hello", bars.items.first().label)
        assertEquals(1f, bars.items.first().fraction)
        assertEquals("7 words", result.summary?.headline)
        val empty = engine.run(ToolInput.Text(""), options) as ToolResult.Report
        assertEquals("0 words", empty.summary?.headline)
    }
}
