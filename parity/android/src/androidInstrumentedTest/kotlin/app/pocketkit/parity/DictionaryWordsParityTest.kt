package app.pocketkit.parity

import app.pocketkit.engines.text.Fixtures
import app.pocketkit.engines.text.TextAnalysis
import app.pocketkit.engines.text.WordSegmenter
import app.pocketkit.engines.text.arr
import app.pocketkit.engines.text.int
import app.pocketkit.engines.text.obj
import app.pocketkit.engines.text.str
import app.pocketkit.textplatform.dictionaryWordSegmenter
import kotlinx.serialization.json.double
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Chinese, Japanese, Thai, Lao, Khmer and Burmese word counts on Android: ICU's dictionaries (through
 * the text engine's WordSegmenter) against the site's Intl.Segmenter and analyzeText. Android only:
 * the desktop JVM has no ICU dictionaries, so the JVM tests skip these word figures.
 */
class DictionaryWordsParityTest {
    private val segmenter = WordSegmenter.withDictionaries(assertNotNull(dictionaryWordSegmenter(), "Android has an ICU segmenter"))

    private fun esc(s: String) = s.take(60).replace("\n", "⏎")

    @Test
    fun segmentsMatchIntlSegmenter() {
        val cases = Fixtures.load("text-analyzer/dictionary.json")["cases"]!!.arr
        val failures = cases.mapNotNull { c ->
            val text = c.obj["text"]!!.str
            val expected = c.obj["segments"]!!.arr.map { s -> s.arr[0].int to (s.arr[1].int == 1) }
            val actual = segmenter.segments(text).map { it.start to it.isWordLike }
            if (expected != actual) {
                val show = { segs: List<Pair<Int, Boolean>> ->
                    segs.mapIndexed { i, (start, word) -> text.substring(start, segs.getOrNull(i + 1)?.first ?: text.length) + if (word) "" else "·" }
                }
                "${esc(text)}:\n  expected ${show(expected)}\n  got      ${show(actual)}"
            } else {
                null
            }
        }
        assertTrue(failures.isEmpty(), "${failures.size}/${cases.size} differ:\n" + failures.take(10).joinToString("\n"))
    }

    @Test
    fun countsMatchTheSite() {
        val cases = Fixtures.load("text-analyzer/dictionary.json")["cases"]!!.arr +
            Fixtures.load("text-analyzer/analyze.json")["cases"]!!.arr.filter { it.obj["dictionary"]!!.jsonPrimitive.content == "true" }
        val failures = mutableListOf<String>()
        for (c in cases) {
            val o = c.obj
            val text = o["text"]!!.str
            val wpm = o["wpm"]?.int ?: 238
            val e = o["expected"]!!.obj
            val a = TextAnalysis.analyze(text, wpm, segmenter = segmenter)
            val checks = listOf(
                "words" to (e["words"]!!.int to a.words),
                "uniqueWords" to (e["uniqueWords"]!!.int to a.uniqueWords),
                "readingTimeMin" to (e["readingTimeMin"]!!.jsonPrimitive.double to a.readingTimeMin),
                "avgWordLength" to (e["avgWordLength"]!!.jsonPrimitive.double to a.avgWordLength),
                "longestWord" to (e["longestWord"]!!.str to a.longestWord),
                "topWords" to (e["topWords"]!!.arr.map { it.arr[0].str to it.arr[1].int } to a.topWords),
                "characters" to (e["characters"]!!.int to a.characters),
                "sentences" to (e["sentences"]!!.int to a.sentences),
            )
            for ((name, pair) in checks) if (pair.first != pair.second) failures += "${esc(text)} $name: expected ${pair.first}, got ${pair.second}"
        }
        assertTrue(failures.isEmpty(), "${failures.size} differ:\n" + failures.take(15).joinToString("\n"))
    }
}
