package app.pocketkit.engines.text

import app.pocketkit.engine.ChoiceItem
import app.pocketkit.engine.ChoiceStyle
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.ReportItem
import app.pocketkit.engine.ReportSection
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.SectionStyle
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolSpec
import app.pocketkit.engines.text.unicode.Unicode
import app.pocketkit.engines.text.unicode.appendCodePoint
import app.pocketkit.engines.text.unicode.codePointStrings
import app.pocketkit.engines.text.unicode.toCodePointArray

/** The site's case conversions, line by line. Case ids are the site's `case` preset values. */
object CaseConversion {
    /** Every case, in the order the chips show them, with plain labels. */
    val cases: List<Pair<String, String>> = listOf(
        "upper" to "UPPERCASE",
        "lower" to "lowercase",
        "title" to "Title Case",
        "sentence" to "Sentence case",
        "camel" to "camelCase",
        "snake" to "snake_case",
        "pascal" to "PascalCase",
        "kebab" to "kebab-case",
        "screamingSnake" to "CONSTANT_CASE",
        "train" to "Train-Case",
        "dot" to "dot.case",
        "path" to "path/case",
        "alternating" to "aLtErNaTiNg",
        "inverse" to "iNVERSE",
    )

    private val smallWords = "a an and as at but by for if in nor of on or per the to vs via with".split(" ").toSet()

    fun convert(text: String, case: String): String = text.split("\n").joinToString("\n") { convertLine(it, case) }

    /** `e[0].toLocaleUpperCase() + e.slice(1).toLocaleLowerCase()` (the first UTF-16 unit, as the site does). */
    private fun capitalize(e: String): String = if (e.isEmpty()) e else e[0].toString().uppercase() + e.substring(1).lowercase()

    fun convertLine(line: String, case: String): String = when (case) {
        "lower" -> line.lowercase()
        "upper" -> line.uppercase()
        "title" -> title(line)
        "sentence" -> sentence(line)
        "alternating" -> {
            var n = 0
            line.codePointStrings().joinToString("") { c ->
                if (Unicode.isLetter(c.toCodePointArray()[0])) (if (n++ % 2 != 0) c.uppercase() else c.lowercase()) else c
            }
        }
        "inverse" -> line.codePointStrings().joinToString("") { c -> if (c == c.uppercase()) c.lowercase() else c.uppercase() }
        else -> codeCase(line, case)
    }

    /** `/[\p{L}\p{N}][\p{L}\p{N}'’]*` words: small words stay lower case except the first; acronyms stay. */
    private fun title(line: String): String {
        val cps = line.toCodePointArray()
        val out = StringBuilder(line.length)
        var i = 0
        var count = 0
        while (i < cps.size) {
            if (!Unicode.isLetterOrNumber(cps[i])) {
                out.appendCodePoint(cps[i++])
                continue
            }
            var j = i + 1
            while (j < cps.size && (Unicode.isLetterOrNumber(cps[j]) || cps[j] == '\''.code || cps[j] == '’'.code)) j++
            val word = buildString { for (k in i until j) appendCodePoint(cps[k]) }
            val first = count++ == 0
            val lower = word.lowercase()
            out.append(
                when {
                    !first && lower in smallWords -> lower
                    word.length > 1 && word == word.uppercase() && (i until j).any { Unicode.isLetter(cps[it]) } -> word
                    else -> capitalize(word)
                },
            )
            i = j
        }
        return out.toString()
    }

    /** Lower case, then a capital after the line start or `. ! ?` plus spaces, and a capital "I". */
    private fun sentence(line: String): String {
        val s = line.lowercase()
        val out = StringBuilder(s.length)
        var p = 0
        while (p < s.length) {
            val match = sentenceStart(s, p)
            if (match != null) {
                out.append(s, p, match.first).append(s.substring(match.first, match.second).uppercase())
                p = match.second
            } else {
                out.append(s[p])
                p++
            }
        }
        // /\bi\b/g → "I"
        val chars = out
        for (k in chars.indices) {
            if (chars[k] != 'i') continue
            val before = k == 0 || !isAsciiWordChar(chars[k - 1])
            val after = k + 1 == chars.length || !isAsciiWordChar(chars[k + 1])
            if (before && after) chars[k] = 'I'
        }
        return chars.toString()
    }

    /** For `(^\s*|[.!?]\s+)(\p{L})` at [p]: the letter's start and end offsets, or null. */
    private fun sentenceStart(s: String, p: Int): Pair<Int, Int>? {
        if (p == 0) {
            var q = 0
            while (q < s.length && JsText.isWhitespace(s[q])) q++
            letterAt(s, q)?.let { return q to it }
        }
        if (p < s.length && (s[p] == '.' || s[p] == '!' || s[p] == '?')) {
            var q = p + 1
            while (q < s.length && JsText.isWhitespace(s[q])) q++
            if (q > p + 1) letterAt(s, q)?.let { return q to it }
        }
        return null
    }

    private fun letterAt(s: String, q: Int): Int? {
        if (q >= s.length) return null
        val cps = s.substring(q, minOf(s.length, q + 2)).toCodePointArray()
        val cp = cps[0]
        return if (Unicode.isLetter(cp)) q + (if (cp >= 0x10000) 2 else 1) else null
    }

    private fun isAsciiWordChar(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_'

    /** camel, pascal, snake, kebab, … : split into words at case changes and non-alphanumerics. */
    private fun codeCase(line: String, case: String): String {
        val words = splitWords(line)
        if (words.isEmpty()) return line
        return when (case) {
            "camel" -> words.mapIndexed { i, w -> if (i > 0) capitalize(w) else w.lowercase() }.joinToString("")
            "pascal" -> words.joinToString("") { capitalize(it) }
            "snake" -> words.joinToString("_") { it.lowercase() }
            "screamingSnake" -> words.joinToString("_") { it.uppercase() }
            "kebab" -> words.joinToString("-") { it.lowercase() }
            "train" -> words.joinToString("-") { capitalize(it) }
            "dot" -> words.joinToString(".") { it.lowercase() }
            "path" -> words.joinToString("/") { it.lowercase() }
            else -> line
        }
    }

    internal fun splitWords(line: String): List<String> {
        // .replace(/([\p{Ll}\p{N}])(\p{Lu})/gu, "$1 $2")
        val a = line.toCodePointArray()
        val step1 = ArrayList<Int>(a.size + 8)
        var i = 0
        while (i < a.size) {
            if (i + 1 < a.size && (Unicode.isLowercaseLetter(a[i]) || Unicode.isNumber(a[i])) && Unicode.isUppercaseLetter(a[i + 1])) {
                step1.add(a[i]); step1.add(' '.code); step1.add(a[i + 1])
                i += 2
            } else {
                step1.add(a[i++])
            }
        }
        // .replace(/(\p{Lu}+)(\p{Lu}\p{Ll})/gu, "$1 $2")
        val step2 = ArrayList<Int>(step1.size + 8)
        i = 0
        while (i < step1.size) {
            if (!Unicode.isUppercaseLetter(step1[i])) {
                step2.add(step1[i++])
                continue
            }
            var q = i
            while (q < step1.size && Unicode.isUppercaseLetter(step1[q])) q++
            if (q - i >= 2 && q < step1.size && Unicode.isLowercaseLetter(step1[q])) {
                for (k in i until q - 1) step2.add(step1[k])
                step2.add(' '.code); step2.add(step1[q - 1]); step2.add(step1[q])
                i = q + 1
            } else {
                for (k in i until q) step2.add(step1[k])
                i = q
            }
        }
        // .split(/[^\p{L}\p{N}]+/u).filter(Boolean)
        val words = ArrayList<String>()
        val current = StringBuilder()
        for (cp in step2) {
            if (Unicode.isLetterOrNumber(cp)) {
                current.appendCodePoint(cp)
            } else if (current.isNotEmpty()) {
                words.add(current.toString())
                current.clear()
            }
        }
        if (current.isNotEmpty()) words.add(current.toString())
        return words
    }
}

/**
 * Case Converter and the single-case tools (camel-case, snake-case, uppercase, …), which are this
 * engine with the preset `{ case: … }`. A preset fixes the case, so its chips are hidden.
 */
class CaseConverterEngine : ToolEngine {
    override val implId: String = "case-converter"

    override fun spec(preset: Preset): ToolSpec {
        val fixed = preset.string("case")?.takeIf { id -> CaseConversion.cases.any { it.first == id } }
        return ToolSpec(
            implId = implId,
            input = InputSpec.Text(placeholder = "Type or paste text"),
            options = if (fixed != null) emptyList() else listOf(
                OptionSpec.Choice(
                    key = "case",
                    label = "Case",
                    choices = CaseConversion.cases.map { (id, label) -> ChoiceItem(id, label) },
                    default = "upper",
                    style = ChoiceStyle.Chips,
                ),
            ),
            layout = ToolLayout.Text,
            runMode = RunMode.Live,
            note = "Converts as you type",
        )
    }

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val text = (input as? ToolInput.Text)?.value ?: ""
        val case = options.string("case", "upper").takeIf { id -> CaseConversion.cases.any { it.first == id } } ?: "upper"
        val result = CaseConversion.convert(text, case)
        // The site shows every case at once; the others follow the chosen one (skipped for very long text).
        val others = if (text.isEmpty() || text.length > OTHER_CASES_LIMIT) emptyList() else listOf(
            ReportSection(
                title = "Other cases",
                style = SectionStyle.Copyable,
                items = CaseConversion.cases.filter { it.first != case }.map { (id, label) -> ReportItem(label, CaseConversion.convert(text, id)) },
            ),
        )
        return ToolResult.Text(value = result, sections = others, fileName = "converted.txt")
    }

    private companion object {
        const val OTHER_CASES_LIMIT = 20_000
    }
}
