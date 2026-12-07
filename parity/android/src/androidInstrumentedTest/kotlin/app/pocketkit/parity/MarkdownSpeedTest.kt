package app.pocketkit.parity

import android.os.SystemClock
import android.util.Log
import app.pocketkit.engines.text.MarkdownRendering
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Markdown speed on Android, where every regex call copies its input: the lexer must read by position
 * (see Marked.kt), or the time grows with the square of the document (490 KB used to take ~50 s here).
 * Times go to logcat under "MarkdownSpeed".
 */
class MarkdownSpeedTest {
    private val sample = "# Trip plan\n\nLand in **Sapporo**, then *Niseko*.\n\n- Mountain\n- Onsen\n\n> Book early.\n\n| Day | Plan |\n|---|---|\n| 1 | Ski |\n"
    private val sentence = "Land in **Sapporo** on the 27th, then take the train to *Niseko* (see [the map](https://example.com/map) and `notes.md`). "

    private fun timed(label: String, markdown: String, budgetMs: Long): Long {
        val start = SystemClock.elapsedRealtime()
        val marked = MarkdownRendering.markedHtml(markdown)
        val parsed = SystemClock.elapsedRealtime()
        val html = MarkdownRendering.render(markdown)
        val ms = SystemClock.elapsedRealtime() - parsed
        Log.i("MarkdownSpeed", "$label: ${markdown.length / 1000} KB in $ms ms (${html.length / 1000} KB of HTML; marked alone ${parsed - start} ms, ${marked.length / 1000} KB)")
        assertTrue(ms <= budgetMs, "$label: ${markdown.length / 1000} KB took $ms ms (budget $budgetMs ms)")
        return ms
    }

    @Test
    fun growsLinearlyWithTheDocument() {
        MarkdownRendering.render(sample.repeat(50)) // warm up
        val small = timed("sample x1000", sample.repeat(1_000), 3_000)
        val big = timed("sample x4000", sample.repeat(4_000), 6_000)
        // Four times the text should take about four times as long, not sixteen.
        assertTrue(big <= small * 8 + 500, "490 KB took $big ms against $small ms for 122 KB: not linear")
    }

    @Test
    fun unusualShapesStayFast() {
        val words = (0 until 70_000).joinToString(" ") { "word$it" } // one 490 KB paragraph
        timed("one long paragraph", words, 8_000)
        timed("lines without blank lines", (0 until 4_000).joinToString("\n") { sentence }, 8_000)
        timed("fenced code", "```kotlin\n" + (0 until 20_000).joinToString("\n") { "val x$it = \"<tag>\" & 'q'" } + "\n```\n", 8_000)
        timed("table", "| a | b | c |\n|---|:-:|--:|\n" + (0 until 15_000).joinToString("\n") { "| $it | **b$it** | `c` |" }, 8_000)
        timed("list", (0 until 15_000).joinToString("\n") { "- item $it with *em* and `code`" }, 8_000)
        timed("block quote", (0 until 10_000).joinToString("\n") { "> quoted line $it with a [link](https://e.com/$it)" }, 8_000)
        timed("html blocks", (0 until 6_000).joinToString("\n\n") { "<div class=\"note\">\n*not markdown* $it\n</div>" }, 8_000)
        timed("windows line endings", sample.repeat(4_000).replace("\n", "\r\n"), 8_000)
        timed("text split by ! and _", (0 until 25_000).joinToString(" ") { "wow! snake_case_$it" }, 8_000)
        timed("one long list item", "- " + (0 until 10_000).joinToString("\n  ") { "line $it of the item" }, 8_000)
    }
}
