package app.pocketkit.engines.text

import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.JsNumbers
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.ReportItem
import app.pocketkit.engine.ReportSection
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.SectionStyle
import app.pocketkit.engine.Summary
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolSpec
import app.pocketkit.engines.text.unicode.Collator
import app.pocketkit.engines.text.unicode.Graphemes
import app.pocketkit.engines.text.unicode.Sentences
import app.pocketkit.engines.text.unicode.Unicode
import app.pocketkit.engines.text.unicode.charCount
import app.pocketkit.engines.text.unicode.cpAt
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.roundToLong

/** Everything the site's `analyzeText` returns. */
data class TextStats(
    val characters: Int,
    val charactersNoSpaces: Int,
    val words: Int,
    val uniqueWords: Int,
    val sentences: Int,
    val paragraphs: Int,
    val lines: Int,
    val bytes: Int,
    val readingTimeMin: Double,
    val speakingTimeMin: Double,
    val avgSentenceWords: Double,
    val avgWordLength: Double,
    val longestWord: String,
    /** Up to 12 most used words (lower case), with counts, most used first. */
    val topWords: List<Pair<String, Int>>,
)

/** Port of the site's text statistics (`analyzeText`, `formatMinutes`). */
object TextAnalysis {
    const val DEFAULT_WPM = 238
    const val SPEAKING_WPM = 150

    private val stopWords: Set<String> = (
        "a an and are as at be but by for from has have he her his i in is it its of on or our she that the their them they this to was we were " +
            "will with you your not no so if do does did can could would should what which who whom how when where why all any been being into " +
            "than then there these those up out over just about also only more most other some such very"
        ).split(" ").toSet()

    private val paragraphBreak = Regex("\n[${JsText.WHITESPACE_CLASS}]*\n")
    private val collator = Collator()

    /** [segmenter] finds the words (see [WordSegmenter]: exact for Chinese, Japanese and Thai only with a platform dictionary). */
    fun analyze(text: String, wpm: Int = DEFAULT_WPM, speakWpm: Int = SPEAKING_WPM, segmenter: WordSegmenter = RuleWordSegmenter): TextStats {
        val words = segmenter.words(text)
        val counts = LinkedHashMap<String, Int>()
        var longest = ""
        var letters = 0
        for (w in words) {
            val key = w.lowercase()
            counts[key] = (counts[key] ?: 0) + 1
            if (w.length > longest.length) longest = w
            letters += w.length
        }
        val sentences = countSentences(text)
        val topWords = counts.entries
            .filter { (w, _) -> w !in stopWords && w.length > 1 && !JsText.isAsciiDigits(w) }
            .sortedWith { a, b -> if (a.value != b.value) b.value.compareTo(a.value) else collator.compare(a.key, b.key) }
            .take(12)
            .map { it.key to it.value }
        val trimmed = JsText.trim(text)
        return TextStats(
            characters = Graphemes.count(text),
            charactersNoSpaces = Graphemes.count(JsText.removeWhitespace(text)),
            words = words.size,
            uniqueWords = counts.size,
            sentences = sentences,
            paragraphs = if (trimmed.isEmpty()) 0 else trimmed.split(paragraphBreak).count { JsText.trim(it).isNotEmpty() },
            lines = if (text.isEmpty()) 0 else JsText.splitLines(text).size,
            bytes = JsText.utf8Length(text),
            readingTimeMin = words.size.toDouble() / wpm,
            speakingTimeMin = words.size.toDouble() / speakWpm,
            avgSentenceWords = if (sentences != 0) words.size.toDouble() / sentences else 0.0,
            avgWordLength = if (words.isNotEmpty()) letters.toDouble() / words.size else 0.0,
            longestWord = longest,
            topWords = topWords,
        )
    }

    private fun countSentences(text: String): Int {
        val t = JsText.trim(text)
        if (t.isEmpty()) return 0
        return Sentences.split(t).count { s -> hasLetterOrNumber(s) }
    }

    private fun hasLetterOrNumber(s: String): Boolean {
        var i = 0
        while (i < s.length) {
            val cp = s.cpAt(i)
            if (Unicode.isLetterOrNumber(cp)) return true
            i += charCount(cp)
        }
        return false
    }

    /** "0 sec", "45 sec", "2 min", "3 min 12 sec". */
    fun formatMinutes(min: Double): String {
        if (min == 0.0) return "0 sec"
        if (min < 1) return "${max(1L, jsRound(60 * min))} sec"
        val whole = floor(min)
        val sec = jsRound((min - whole) * 60)
        val wholeText = JsNumbers.jsToString(whole)
        return if (sec != 0L) "$wholeText min $sec sec" else "$wholeText min"
    }

    /** JS `Math.round`: halves round up (towards +∞). */
    private fun jsRound(x: Double): Long = floor(x + 0.5).roundToLong()

    /** The site's `formatNumber`: en-US grouping, at most 2 fraction digits. */
    fun formatNumber(x: Double): String = if (x.isFinite()) JsNumbers.jsToLocaleString(x, 0, 2) else "-"
}

/**
 * Word Counter, Character Counter, Reading Time and the other counters (`text-analyzer`).
 * Presets `{ focus: words | characters | time }` only change which figure leads the summary,
 * as the site shows the same statistics for all of them.
 */
class TextAnalyzerEngine(private val segmenter: WordSegmenter = RuleWordSegmenter) : ToolEngine {
    override val implId: String = "text-analyzer"

    override fun spec(preset: Preset): ToolSpec = ToolSpec(
        implId = implId,
        input = InputSpec.Text(
            placeholder = "Paste or type your text",
            acceptsFiles = listOf("text/plain", "text/markdown", ".txt", ".md"),
        ),
        options = listOf(
            OptionSpec.Slider(
                key = "wpm",
                label = "Reading speed",
                min = 50.0,
                max = 1000.0,
                step = 1.0,
                default = TextAnalysis.DEFAULT_WPM.toDouble(),
                unit = " words a minute",
            ),
        ),
        layout = ToolLayout.Text,
        runMode = RunMode.Live,
        note = "Counts as you type",
    )

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val text = (input as? ToolInput.Text)?.value ?: ""
        val wpm = max(50, options.int("wpm", TextAnalysis.DEFAULT_WPM))
        val stats = TextAnalysis.analyze(text, wpm, segmenter = segmenter)
        return report(stats, options.string("focus"))
    }

    internal fun report(s: TextStats, focus: String): ToolResult.Report {
        val n = { x: Int -> TextAnalysis.formatNumber(x.toDouble()) }
        val reading = TextAnalysis.formatMinutes(s.readingTimeMin)
        val speaking = TextAnalysis.formatMinutes(s.speakingTimeMin)
        val metrics = ReportSection(
            title = null,
            style = SectionStyle.Metrics,
            items = listOf(
                ReportItem(plural(s.words, "Word", "Words"), n(s.words)),
                ReportItem(plural(s.characters, "Character", "Characters"), n(s.characters)),
                ReportItem(plural(s.sentences, "Sentence", "Sentences"), n(s.sentences)),
                ReportItem(plural(s.paragraphs, "Paragraph", "Paragraphs"), n(s.paragraphs)),
                ReportItem("Reading", reading),
                ReportItem("Speaking", speaking),
            ),
        )
        val details = ReportSection(
            title = "More details",
            style = SectionStyle.Rows,
            items = listOf(
                ReportItem("Characters without spaces", n(s.charactersNoSpaces)),
                ReportItem("Lines", n(s.lines)),
                ReportItem("Different words", n(s.uniqueWords)),
                ReportItem("Size", "${n(s.bytes)} bytes (UTF-8)"),
                ReportItem("Average sentence", "${JsNumbers.jsToFixed(s.avgSentenceWords, 1)} words"),
                ReportItem("Average word", "${JsNumbers.jsToFixed(s.avgWordLength, 1)} characters"),
                ReportItem("Longest word", s.longestWord.ifEmpty { "-" }),
            ),
        )
        val top = s.topWords.firstOrNull()?.second ?: 1
        val sections = buildList {
            add(metrics)
            if (s.topWords.isNotEmpty()) {
                add(
                    ReportSection(
                        title = "Most used words",
                        style = SectionStyle.Bars,
                        items = s.topWords.map { (w, c) -> ReportItem(w, c.toString(), fraction = c.toFloat() / top) },
                    ),
                )
            }
            add(details)
        }
        val headline = when (focus) {
            "characters" -> "${n(s.characters)} ${plural(s.characters, "character", "characters")}"
            "time" -> "$reading to read"
            else -> "${n(s.words)} ${plural(s.words, "word", "words")}"
        }
        val detail = "${n(s.words)} words · ${n(s.characters)} characters"
        val plain = buildString {
            for (section in sections) {
                section.title?.let { appendLine(it) }
                for (item in section.items) appendLine("${item.label}: ${item.value}")
                appendLine()
            }
        }.trimEnd()
        return ToolResult.Report(sections = sections, summary = Summary(headline = headline, detail = detail), plainText = plain)
    }

    private fun plural(count: Int, one: String, many: String) = if (count == 1) one else many
}
