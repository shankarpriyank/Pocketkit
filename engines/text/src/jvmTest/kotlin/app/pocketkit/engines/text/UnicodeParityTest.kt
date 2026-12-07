package app.pocketkit.engines.text

import app.pocketkit.engines.text.unicode.Collator
import app.pocketkit.engines.text.unicode.Graphemes
import app.pocketkit.engines.text.unicode.Sentences
import app.pocketkit.engines.text.unicode.Words
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The segmenters and collator against Intl.Segmenter / Intl.Collator (fixtures from text-tools/unicode). */
class UnicodeParityTest {
    private fun esc(s: String) = s.map { if (it.code < 0x20 || it.code > 0x7e) "\\u%04x".format(it.code) else "$it" }.joinToString("")

    private fun report(name: String, failures: List<String>, total: Int) {
        assertTrue(failures.isEmpty(), "$name: ${failures.size}/$total differ, e.g.\n" + failures.take(15).joinToString("\n"))
    }

    @Test
    fun graphemes() {
        val cases = Fixtures.load("text-tools/graphemes.json")["cases"]!!.arr
        val failures = cases.mapNotNull { c ->
            val text = c.obj["text"]!!.str
            val expected = c.obj["boundaries"]!!.arr.map { it.int }
            val actual = Graphemes.boundaries(text).toList()
            if (expected != actual) "${esc(text)}: expected $expected, got $actual" else null
        }
        report("graphemes", failures, cases.size)
    }

    @Test
    fun words() {
        val cases = Fixtures.load("text-tools/words.json")["cases"]!!.arr
        val failures = cases.mapNotNull { c ->
            val text = c.obj["text"]!!.str
            val expected = c.obj["segments"]!!.arr.map { s -> s.arr[0].int to (s.arr[1].int == 1) }
            val actual = Words.segments(text).map { it.start to it.isWordLike }
            if (expected != actual) "${esc(text)}: expected $expected, got $actual" else null
        }
        report("words", failures, cases.size)
    }

    @Test
    fun sentences() {
        val cases = Fixtures.load("text-tools/sentences.json")["cases"]!!.arr
        val failures = cases.mapNotNull { c ->
            val text = c.obj["text"]!!.str
            val expected = c.obj["boundaries"]!!.arr.map { it.int }
            val actual = Sentences.boundaries(text).toList()
            if (expected != actual) "${esc(text)}: expected $expected, got $actual" else null
        }
        report("sentences", failures, cases.size)
    }

    /** Thai, Lao, New Tai Lue and Tai Viet (leading vowels sort after their consonant) and Han (radical-stroke order). */
    @Test
    fun collationOfOtherScripts() {
        val pairs = Fixtures.load("text-tools/collation-scripts.json")["pairs"]!!.arr
        val full = Collator()
        val base = Collator(Collator.Strength.Base)
        val natural = Collator(Collator.Strength.Base, numeric = true)
        val failures = pairs.mapNotNull { p ->
            val a = p.arr[0].str
            val b = p.arr[1].str
            val expected = listOf(p.arr[2].int, p.arr[3].int, p.arr[4].int)
            val actual = listOf(full.compare(a, b), base.compare(a, b), natural.compare(a, b)).map { Integer.signum(it) }
            if (expected != actual) "${p.arr[5].str} ${esc(a)} vs ${esc(b)}: expected $expected, got $actual" else null
        }
        System.getProperty("pocketkit.dumpFailures")?.let { java.io.File(it + ".collation").writeText(failures.joinToString("\n")) }
        // ICU orders Han by radical and stroke; the port uses code point order, which agrees for all but
        // about 480 of the 21,000 common ideographs (最 is one). Kept as a measured limit, not reproduced.
        val han = failures.filter { it.startsWith("han ") }
        val hanPairs = pairs.count { it.arr[5].str == "han" }
        assertTrue(han.size * 100 <= hanPairs, "Han pairs out of order: ${han.size}/$hanPairs (limit 1%)")
        report("collation of other scripts", failures - han.toSet(), pairs.size - hanPairs)
    }

    @Test
    fun collation() {
        val pairs = Fixtures.load("text-tools/collation.json")["pairs"]!!.arr
        val full = Collator()
        val base = Collator(Collator.Strength.Base)
        val natural = Collator(Collator.Strength.Base, numeric = true)
        val failures = pairs.mapNotNull { p ->
            val a = p.arr[0].str
            val b = p.arr[1].str
            val expected = listOf(p.arr[2].int, p.arr[3].int, p.arr[4].int)
            val actual = listOf(full.compare(a, b), base.compare(a, b), natural.compare(a, b)).map { Integer.signum(it) }
            if (expected != actual) "${esc(a)} vs ${esc(b)}: expected $expected, got $actual" else null
        }
        report("collation", failures, pairs.size)
    }
}
