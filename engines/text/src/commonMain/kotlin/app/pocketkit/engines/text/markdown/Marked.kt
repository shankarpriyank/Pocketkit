package app.pocketkit.engines.text.markdown

import app.pocketkit.engines.text.JsText
import app.pocketkit.engines.text.markdown.MarkedRules as R
import app.pocketkit.engines.text.unicode.appendCodePoint
import app.pocketkit.engines.text.unicode.charCount
import app.pocketkit.engines.text.unicode.cpAt

/**
 * A port of the marked version the site bundles, with the options the site uses
 * (`{ gfm: true, breaks: false }`, no extensions): Markdown in, HTML out, byte for byte.
 * The structure follows marked: a Lexer with its Tokenizer rules, then a Parser with its Renderer.
 */
internal object Marked {
    fun parse(markdown: String): String = Parser().parse(Lexer().lex(markdown))
}

/** One marked token. Fields not used by a token type stay at their defaults. */
internal class Token(
    var type: String,
    var raw: String,
    var text: String = "",
    var tokens: MutableList<Token>? = null,
) {
    var depth = 0
    var lang: String? = null
    var escaped = false
    var ordered = false
    var start: Int? = null
    var loose = false
    var items: MutableList<Token> = mutableListOf()
    var task = false
    var checked = false
    var href: String = ""
    var title: String? = null
    var autolink = false
    var header: MutableList<Cell> = mutableListOf()
    var align: MutableList<String?> = mutableListOf()
    var rows: MutableList<List<Cell>> = mutableListOf()
}

internal class Cell(val text: String, val tokens: MutableList<Token>, val header: Boolean, val align: String?)

private class LinkDef(val href: String, val title: String?)
private class InlineJob(var src: String, val tokens: MutableList<Token>)

/**
 * A token whose raw and text are being extended (consecutive text lines or text runs). marked does
 * `last.raw += …` each time; JavaScript engines make that cheap, but a Kotlin string copies, which made
 * long runs quadratic. The parts collect here and are written back once, by [flush].
 */
private class Growing(val token: Token) {
    val raw = StringBuilder(token.raw)
    val text = StringBuilder(token.text)
    var job: InlineJob? = null

    /** marked's `appendRaw`: a newline between the parts unless the raw already ends with one. */
    fun appendRawLine(part: String) {
        if (raw.isEmpty() || raw[raw.length - 1] != '\n') raw.append('\n')
        raw.append(part)
    }

    fun flush() {
        token.raw = raw.toString()
        token.text = text.toString()
        job?.src = token.text
    }
}

// ---- JS helpers ----

private fun MatchResult.g(i: Int): String? = if (i < groups.size) groups[i]?.value else null
private fun String?.truthy(): Boolean = !this.isNullOrEmpty()
private fun Regex.test(s: String): Boolean = containsMatchIn(s)
private fun Regex.exec(s: String): MatchResult? = find(s)
private fun Regex.search(s: String): Int = find(s)?.range?.first ?: -1

/** `str.replace(nonGlobalRegex, fn)`: the first match only. */
private fun Regex.replaceFirstFn(s: String, fn: (MatchResult) -> String): String {
    val m = find(s) ?: return s
    return s.substring(0, m.range.first) + fn(m) + s.substring(m.range.last + 1)
}

private fun Regex.replaceFirstWithGroup1(s: String): String = replaceFirstFn(s) { it.g(1) ?: "" }

private fun firstLine(s: String): String = s.substringBefore('\n')

/** `[...s].length` */
private fun cpCount(s: String): Int {
    var n = 0
    var i = 0
    while (i < s.length) {
        i += charCount(s.cpAt(i))
        n++
    }
    return n
}

/** JS `s.substring(start, end)`: clamps to the string and swaps reversed bounds. */
private fun jsSubstring(s: String, start: Int, end: Int = s.length): String {
    val a = start.coerceIn(0, s.length)
    val b = end.coerceIn(0, s.length)
    return if (a <= b) s.substring(a, b) else s.substring(b, a)
}

/** JS `s.slice(start)` with negative starts counted from the end. */
private fun jsSlice(s: String, start: Int): String {
    val from = if (start < 0) maxOf(0, s.length + start) else minOf(start, s.length)
    return s.substring(from)
}

/** JS `s.slice(start, end)`. */
private fun jsSlice(s: String, start: Int, end: Int): String {
    val from = if (start < 0) maxOf(0, s.length + start) else minOf(start, s.length)
    val to = if (end < 0) maxOf(0, s.length + end) else minOf(end, s.length)
    return if (to <= from) "" else s.substring(from, to)
}

/**
 * marked's `escape(html, encode)`, scanned by hand (a regex replacement with a lambda copies the whole
 * string once per match on Android, and code blocks can be large).
 */
internal fun escapeHtml(e: String, encode: Boolean = false): String {
    var sb: StringBuilder? = null
    var copied = 0
    for (i in e.indices) {
        val rep = when (e[i]) {
            '<' -> "&lt;"
            '>' -> "&gt;"
            '"' -> "&quot;"
            '\'' -> "&#39;"
            '&' -> if (encode || !isEntityAt(e, i)) "&amp;" else null
            else -> null
        } ?: continue
        if (sb == null) sb = StringBuilder(e.length + 16)
        sb.append(e, copied, i).append(rep)
        copied = i + 1
    }
    if (sb == null) return e
    sb.append(e, copied, e.length)
    return sb.toString()
}

/** `&(#[0-9]{1,7}|#[Xx][a-fA-F0-9]{1,6}|[A-Za-z0-9_]+);` at [i]: a reference `escape` leaves alone when not encoding. */
private fun isEntityAt(e: String, i: Int): Boolean {
    val p = i + 1
    if (p >= e.length) return false
    if (e[p] == '#') {
        var q = p + 1
        while (q < e.length && e[q] in '0'..'9') q++
        if (q - (p + 1) in 1..7 && q < e.length && e[q] == ';') return true
        if (p + 1 < e.length && (e[p + 1] == 'x' || e[p + 1] == 'X')) {
            var r = p + 2
            while (r < e.length && (e[r] in '0'..'9' || e[r] in 'a'..'f' || e[r] in 'A'..'F')) r++
            if (r - (p + 2) in 1..6 && r < e.length && e[r] == ';') return true
        }
        return false
    }
    var q = p
    while (q < e.length && (e[q] in 'A'..'Z' || e[q] in 'a'..'z' || e[q] in '0'..'9' || e[q] == '_')) q++
    return q > p && q < e.length && e[q] == ';'
}

/** marked's `cleanUrl`: `encodeURI(href).replace(/%25/g, "%")`, or null when encodeURI throws. */
internal fun cleanUrl(href: String): String? {
    val sb = StringBuilder(href.length)
    var i = 0
    while (i < href.length) {
        val c = href[i]
        if (c.isSurrogate()) {
            if (c.isHighSurrogate() && i + 1 < href.length && href[i + 1].isLowSurrogate()) {
                val cp = href.cpAt(i)
                percentEncode(sb, cp)
                i += 2
                continue
            }
            return null // lone surrogate: URIError
        }
        if (c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in ";,/?:@&=+$-_.!~*'()#") sb.append(c) else percentEncode(sb, c.code)
        i++
    }
    return sb.toString().replace("%25", "%")
}

private fun percentEncode(sb: StringBuilder, cp: Int) {
    val bytes = StringBuilder().appendCodePoint(cp).toString().encodeToByteArray()
    for (b in bytes) {
        val v = b.toInt() and 0xff
        sb.append('%').append("0123456789ABCDEF"[v shr 4]).append("0123456789ABCDEF"[v and 15])
    }
}

/** marked's `splitCells`. */
private fun splitCells(tableRow: String, count: Int? = null): MutableList<String> {
    val row = R.otherFindPipe.replace(tableRow) { m ->
        var escaped = false
        var curr = m.range.first
        while (--curr >= 0 && tableRow[curr] == '\\') escaped = !escaped
        if (escaped) "|" else " |"
    }
    val cells = row.split(R.otherSplitPipe).toMutableList()
    if (JsText.trim(cells[0]).isEmpty()) cells.removeAt(0)
    if (cells.isNotEmpty() && JsText.trim(cells.last()).isEmpty()) cells.removeAt(cells.size - 1)
    if (count != null) {
        if (cells.size > count) {
            while (cells.size > count) cells.removeAt(cells.size - 1)
        } else {
            while (cells.size < count) cells.add("")
        }
    }
    for (i in cells.indices) cells[i] = JsText.trim(cells[i]).replace("\\|", "|")
    return cells
}

/** marked's `rtrim(str, c, invert)`. */
private fun rtrim(str: String, c: Char, invert: Boolean = false): String {
    val l = str.length
    if (l == 0) return ""
    var suffLen = 0
    while (suffLen < l) {
        val currChar = str[l - suffLen - 1]
        if (currChar == c && !invert) {
            suffLen++
        } else if (currChar != c && invert) {
            suffLen++
        } else {
            break
        }
    }
    return str.substring(0, l - suffLen)
}

/** Drops trailing blank lines from indented code when there are two or more. */
private fun trimTrailingBlankLines(e: String): String {
    val lines = e.split("\n")
    var r = lines.size - 1
    while (r >= 0 && R.otherBlankLine.test(lines[r])) r--
    return if (lines.size - r <= 2) e else lines.subList(0, r + 1).joinToString("\n")
}

/** marked's link label normalisation. */
private fun normalizeLabel(e: String): String = JsText.trim(e).lowercase().uppercase().lowercase()

/** Expands tabs to the next multiple of 4 columns, counting code points from [start]. */
private fun expandTabs(e: String, start: Int = 0): String {
    var col = start
    val sb = StringBuilder()
    var i = 0
    while (i < e.length) {
        val cp = e.cpAt(i)
        if (cp == '\t'.code) {
            val n = 4 - (col % 4)
            repeat(n) { sb.append(' ') }
            col += n
        } else {
            sb.appendCodePoint(cp)
            col++
        }
        i += charCount(cp)
    }
    return sb.toString()
}

// ---- Lexer and tokenizer ----
//
// marked slices off the rest of the document after every token and runs its rules on that rest. On
// Android a regex call copies its whole input (and a `replace` with a lambda copies it once per match),
// so that grows with the square of the document: 490 KB took about 50 s on the emulator. This port
// reads by position instead. Each rule gets a window of the text that it provably cannot read past
// (its line and the newlines after it, two lines for rules that look for a table head, up to the next
// special character for inline text); fenced code and HTML blocks, which can run to the end of the
// document, have their first line matched by the site's own rule and their end found by scanning.
// The seeded corpus in parity/harness/markdown-editor/fuzz.mjs checks the result against marked.

/** Windows of text that hold everything a rule can read from a position. */
private object Win {
    /** End of the line at [i]: the index of its '\n', or the length. */
    fun lineEnd(s: String, i: Int): Int = s.indexOf('\n', i).let { if (it < 0) s.length else it }

    /** End of: the line at [i], the newlines after it, and one more character. */
    fun blockEnd(s: String, i: Int): Int {
        var e = lineEnd(s, i)
        while (e < s.length && s[e] == '\n') e++
        return minOf(s.length, e + 1)
    }

    /** The line at [i], the newlines after it, and one more character. */
    fun block(s: String, i: Int): String = s.substring(i, blockEnd(s, i))

    /** Two lines from [i] and what follows them as in [block] (the stop rules include a table head). */
    fun twoLines(s: String, i: Int): String {
        val first = lineEnd(s, i)
        return if (first >= s.length) s.substring(i) else s.substring(i, blockEnd(s, first + 1))
    }

    /** `[^\n]*\n*` from [i]: the rest of the line and the newlines after it. */
    fun restOfLine(s: String, i: Int): Int {
        var e = lineEnd(s, i)
        while (e < s.length && s[e] == '\n') e++
        return e
    }

    /**
     * `[\s\S]*?(?:(?:\n[ \t]*)+\n|$)` from [from]: the end of the first blank line (after the last
     * newline of the run of blank lines, as the greedy group backs off), or the end of the text.
     */
    fun untilBlankLine(s: String, from: Int): Int {
        var k = s.indexOf('\n', from)
        while (k >= 0) {
            var j = k
            var count = 0
            var lastNewline = k
            while (j < s.length && s[j] == '\n') {
                count++
                lastNewline = j
                j++
                while (j < s.length && (s[j] == ' ' || s[j] == '\t')) j++
            }
            if (count >= 2) return lastNewline + 1
            k = s.indexOf('\n', k + 1)
        }
        return s.length
    }

    /** [needle] in [s] from [from], ignoring ASCII case only (as JavaScript's and Java's `i` flag do here). */
    fun indexOfAsciiIgnoreCase(s: String, needle: String, from: Int): Int {
        var i = from
        val last = s.length - needle.length
        while (i <= last) {
            var k = 0
            while (k < needle.length && asciiLower(s[i + k]) == asciiLower(needle[k])) k++
            if (k == needle.length) return i
            i++
        }
        return -1
    }

    private fun asciiLower(c: Char): Char = if (c in 'A'..'Z') c + 32 else c

    /**
     * The character after up to three spaces at [i], or '\u0000' at the end of the text. Block rules
     * all start with ` {0,3}` and a few possible characters, so this rules most of them out without a
     * regex call (each costs a native call and a copy on Android).
     */
    fun lead(s: String, i: Int): Char {
        var p = i
        while (p < i + 3 && p < s.length && s[p] == ' ') p++
        return if (p < s.length) s[p] else '\u0000'
    }

    /** [lead] of the line after the one at [i], or '\u0000' when there is none. */
    fun nextLead(s: String, i: Int): Char {
        val e = lineEnd(s, i)
        return if (e < s.length) lead(s, e + 1) else '\u0000'
    }

    /** True when the line at [i] holds only JavaScript whitespace before its newline (or is empty). */
    fun blankLine(s: String, i: Int): Boolean {
        var p = i
        while (p < s.length && s[p] != '\n') {
            if (!JsText.isWhitespace(s[p])) return false
            p++
        }
        return true
    }

    // Lead characters each stop rule can start with (after up to three spaces); a space or tab covers
    // the rules for indented code, blank lines and more spaces.
    const val PARAGRAPH_STOP = "-_*#>`~+1< \t\n"
    const val BLOCKQUOTE_STOP = "-_*#>`~+0123456789< \t\n"
    const val TABLE_ROW_STOP = "-_*#>`~+1< \t\n"
    const val LHEADING_START = "*+-0123456789 \t`~>#<|:"
    const val LHEADING_STOP = "*+-0123456789`~>#_<|: \t\n"
    const val TABLE_DELIMITER = "|:-"
}

// Markers for [replaceEach]: noncharacters, which text practically never contains.
private const val MATCH_OPEN = '\uFDD0'
private const val MATCH_CLOSE = '\uFDD1'

/**
 * `regex.replace(input) { transform(it.value) }` in one pass. Kotlin's lambda replacement starts a new
 * matcher for each match, and on Android each matcher copies the whole input, so a long paragraph
 * with many matches took quadratic time. A plain replacement runs one matcher over the input; here it
 * brackets every match with markers, and the matches are then transformed by hand.
 */
internal fun Regex.replaceEach(input: String, transform: (String) -> String): String {
    if (input.indexOf(MATCH_OPEN) >= 0 || input.indexOf(MATCH_CLOSE) >= 0) return replace(input) { transform(it.value) }
    val marked = replace(input, "$MATCH_OPEN\$0$MATCH_CLOSE")
    if (marked.length == input.length) return input
    val sb = StringBuilder(input.length)
    var i = 0
    while (true) {
        val open = marked.indexOf(MATCH_OPEN, i)
        if (open < 0) {
            sb.append(marked, i, marked.length)
            return sb.toString()
        }
        sb.append(marked, i, open)
        val close = marked.indexOf(MATCH_CLOSE, open + 1)
        sb.append(transform(marked.substring(open + 1, close)))
        i = close + 1
    }
}

/** The regexes a list item's continuation lines are checked with, for each indent (0-3 spaces). */
private class ListItemStops(n: Int) {
    val nextBullet = Regex("^ {0,$n}(?:[*+-]|[0-9]{1,9}[.)])((?:[ \t][^\\n]*)?(?:\\n|(?![\\s\\S])))")
    val hr = Regex("^ {0,$n}((?:-[ \t]*){3,}|(?:_[ \t]*){3,}|(?:\\*[ \t]*){3,})(?:\\n+|(?![\\s\\S]))")
    val fencesBegin = Regex("^ {0,$n}(?:```|~~~)")
    val headingBegin = Regex("^ {0,$n}#")
    val htmlBegin = Regex("^ {0,$n}(?:</?(?:${Lexer.BLOCK_TAGS})(?: +|(?![\\s\\S])|/?>)|<(?:script|pre|style|textarea|!--))", RegexOption.IGNORE_CASE)
    val blockquoteBegin = Regex("^ {0,$n}>")

    companion object {
        private val byIndent = Array(4) { n -> lazy { ListItemStops(n) } }
        fun forIndent(n: Int): ListItemStops = byIndent[n].value

        private val items = HashMap<String, Lazy<Regex>>().apply {
            for (bull in listOf("\\-", "\\*", "\\+", "[0-9]{1,9}\\.", "[0-9]{1,9}\\)")) {
                put(bull, lazy { Regex("^( {0,3}$bull)((?:[\t ][^\\n]*)?(?:\\n|(?![\\s\\S])))") })
            }
        }

        /** The item rule for a bullet (`\\-`, `[0-9]{1,9}\\.` …); built once. */
        fun item(bull: String): Regex = items.getValue(bull).value
    }
}

internal class Lexer {
    val tokens: MutableList<Token> = mutableListOf()
    private val links = LinkedHashMap<String, LinkDef>()
    private var inlineQueue = mutableListOf<InlineJob>()
    private var inLink = false
    private var inRawBlock = false
    private var linkEmitted = false
    private var top = true
    private val fenceCloses = HashMap<String, Regex>()
    private var noHeadingIn: String? = null
    private var noHeadingUntil = -1

    fun lex(src: String): MutableList<Token> {
        // `src.replace(/\r\n|\r/g, "\n")`
        blockTokens(src.replace("\r\n", "\n").replace('\r', '\n'), tokens)
        var i = 0
        while (i < inlineQueue.size) {
            val job = inlineQueue[i]
            inlineTokens(job.src, job.tokens)
            i++
        }
        inlineQueue = mutableListOf()
        return tokens
    }

    private fun inline(src: String, tokens: MutableList<Token> = mutableListOf()): MutableList<Token> {
        inlineQueue.add(InlineJob(src, tokens))
        return tokens
    }

    /** JS `src.substring(token.raw.length)`: clamped, since a blockquote's raw can be longer than what's left. */
    private fun advance(src: String, pos: Int, t: Token): Int = minOf(src.length, pos + t.raw.length)

    fun blockTokens(src: String, tokens: MutableList<Token> = mutableListOf(), clipped: Boolean = false): MutableList<Token> {
        var pos = 0
        var lastParagraphClipped = clipped
        var guard = Int.MAX_VALUE
        var growing: Growing? = null
        fun grow(last: Token): Growing {
            growing?.let { if (it.token === last) return it else it.flush() }
            return Growing(last).also { growing = it }
        }
        fun add(t: Token) {
            growing?.flush()
            growing = null
            tokens.add(t)
        }
        while (pos < src.length) {
            val remaining = src.length - pos
            if (remaining < guard) guard = remaining else error("Infinite loop on byte: ${src[pos].code}")
            var t: Token?
            t = space(src, pos)
            if (t != null) {
                pos = advance(src, pos, t)
                val last = tokens.lastOrNull()
                if (t.raw.length == 1 && last != null) grow(last).raw.append('\n') else add(t)
                continue
            }
            t = code(src, pos)
            if (t != null) {
                pos = advance(src, pos, t)
                val last = tokens.lastOrNull()
                if (last?.type == "paragraph" || last?.type == "text") {
                    val g = grow(last)
                    g.appendRawLine(t.raw)
                    g.text.append('\n').append(t.text)
                    g.job = inlineQueue.last()
                } else {
                    add(t)
                }
                continue
            }
            t = fences(src, pos) ?: heading(src, pos) ?: hr(src, pos) ?: blockquote(src, pos) ?: list(src, pos) ?: html(src, pos)
            if (t != null) {
                pos = advance(src, pos, t)
                add(t)
                continue
            }
            t = def(src, pos)
            if (t != null) {
                pos = advance(src, pos, t)
                val last = tokens.lastOrNull()
                if (last?.type == "paragraph" || last?.type == "text") {
                    val g = grow(last)
                    g.appendRawLine(t.raw)
                    g.text.append('\n').append(t.raw)
                    g.job = inlineQueue.last()
                } else if (!links.containsKey(t.text)) {
                    links[t.text] = LinkDef(t.href, t.title)
                    add(t)
                }
                continue
            }
            t = table(src, pos) ?: lheading(src, pos)
            if (t != null) {
                pos = advance(src, pos, t)
                add(t)
                continue
            }
            if (top) {
                t = paragraph(src, pos)
                if (t != null) {
                    val last = tokens.lastOrNull()
                    if (lastParagraphClipped && last?.type == "paragraph") {
                        val g = grow(last)
                        g.appendRawLine(t.raw)
                        g.text.append('\n').append(t.text)
                        inlineQueue.removeAt(inlineQueue.size - 1)
                        g.job = inlineQueue.last()
                    } else {
                        add(t)
                    }
                    // marked: `cutSrc.length !== src.length`; only extensions cut the source, so never.
                    lastParagraphClipped = false
                    pos = advance(src, pos, t)
                    continue
                }
            }
            t = text(src, pos)
            if (t != null) {
                pos = advance(src, pos, t)
                val last = tokens.lastOrNull()
                if (last?.type == "text") {
                    val g = grow(last)
                    g.appendRawLine(t.raw)
                    g.text.append('\n').append(t.text)
                    inlineQueue.removeAt(inlineQueue.size - 1)
                    g.job = inlineQueue.last()
                } else {
                    add(t)
                }
                continue
            }
            if (pos < src.length) error("Infinite loop on byte: ${src[pos].code}")
        }
        growing?.flush()
        top = true
        return tokens
    }

    // -- block tokenizers (each reads [src] from [at]) --

    /** `block.newline` (`^(?:[ \t]*(?:\n|$))+`), scanned by hand. */
    private fun space(src: String, at: Int): Token? {
        var p = at
        while (true) {
            var q = p
            while (q < src.length && (src[q] == ' ' || src[q] == '\t')) q++
            if (q < src.length && src[q] == '\n') {
                p = q + 1
                continue
            }
            if (q == src.length) p = q
            break
        }
        return if (p > at) Token("space", src.substring(at, p)) else null
    }

    /** `block.code` (indented code), scanned by hand: indented lines, each with the blank lines after it. */
    private fun code(src: String, at: Int): Token? {
        var p = at
        var matched = false
        while (p < src.length) {
            val contentStart = when {
                src.startsWith("    ", p) && p + 4 < src.length && src[p + 4] != '\n' -> p + 4
                else -> {
                    var q = p
                    while (q < p + 3 && q < src.length && src[q] == ' ') q++
                    if (q < src.length && src[q] == '\t' && q + 1 < src.length && src[q + 1] != '\n') q + 1 else -1
                }
            }
            if (contentStart < 0) break
            matched = true
            p = Win.lineEnd(src, contentStart)
            if (p < src.length) {
                p++ // the newline, then any blank lines
                while (true) {
                    var q = p
                    while (q < src.length && (src[q] == ' ' || src[q] == '\t')) q++
                    if (q < src.length && src[q] == '\n') {
                        p = q + 1
                    } else {
                        if (q == src.length) p = q
                        break
                    }
                }
            }
        }
        if (!matched) return null
        val raw = trimTrailingBlankLines(src.substring(at, p))
        val text = R.otherCodeRemoveIndent.replace(raw, "")
        return Token("code", raw, text)
    }

    /**
     * `block.fences`: the opening line by the site's rule, then (like its lazy `[\s\S]*?`) the first
     * line that closes the fence, or the end of the text.
     */
    private fun fences(src: String, at: Int): Token? {
        val lead = Win.lead(src, at)
        if (lead != '`' && lead != '~') return null
        val open = R.partFenceOpen.matchAt(Win.block(src, at), 0) ?: return null
        val fence = open.g(1)!!
        val bodyStart = at + open.value.length
        var bodyEnd = -1 // the code group didn't take part
        var end: Int
        if (bodyStart >= src.length) {
            end = src.length
        } else {
            end = fenceClose(src, bodyStart, fence)
            if (end < 0) {
                var k = bodyStart
                while (true) {
                    val nl = src.indexOf('\n', k)
                    if (nl < 0 || nl + 1 == src.length) {
                        bodyEnd = if (nl < 0) src.length else nl
                        end = src.length
                        break
                    }
                    val close = fenceClose(src, nl + 1, fence)
                    if (close >= 0) {
                        bodyEnd = nl
                        end = close
                        break
                    }
                    k = nl + 1
                }
            }
        }
        val raw = src.substring(at, end)
        val text = indentCodeCompensation(raw, if (bodyEnd >= 0) src.substring(bodyStart, bodyEnd) else "")
        val lang2 = open.g(2)
        return Token("code", raw, text).also {
            it.lang = if (lang2.truthy()) R.inlineAnyPunctuation.replace(JsText.trim(lang2!!), "\$1") else lang2
        }
    }

    /** ` {0,3}FENCE[~`]* *(?=\n|$)` on the line at [lineStart]: where it ends, or -1. */
    private fun fenceClose(src: String, lineStart: Int, fence: String): Int {
        // The fence is only backticks or tildes, which need no escaping.
        val re = fenceCloses.getOrPut(fence) { Regex(" {0,3}$fence[~`]* *(?=\\n|(?![\\s\\S]))") }
        val m = re.matchAt(src.substring(lineStart, minOf(src.length, Win.lineEnd(src, lineStart) + 1)), 0) ?: return -1
        return lineStart + m.value.length
    }

    private fun indentCodeCompensation(raw: String, text: String): String {
        val match = R.otherIndentCodeCompensation.find(raw) ?: return text
        val indentToCode = match.g(1)!!
        return text.split("\n").joinToString("\n") { node ->
            val m = R.otherBeginningSpace.find(node) ?: return@joinToString node
            val indentInNode = m.value
            node.substring(minOf(indentInNode.length, indentToCode.length))
        }
    }

    private fun heading(src: String, at: Int): Token? {
        if (Win.lead(src, at) != '#') return null
        val m = R.blockHeading.matchAt(Win.block(src, at), 0) ?: return null
        var text = JsText.trim(m.g(2) ?: "")
        if (R.otherEndingHash.test(text)) {
            val trimmed = rtrim(text, '#')
            if (trimmed.isEmpty() || R.otherEndingSpaceTabChar.test(trimmed)) text = JsText.trim(trimmed)
        }
        return Token("heading", rtrim(m.value, '\n'), text, inline(text)).also { it.depth = m.g(1)!!.length }
    }

    private fun hr(src: String, at: Int): Token? {
        if (Win.lead(src, at) !in "-_*") return null
        val m = R.blockHr.matchAt(Win.block(src, at), 0) ?: return null
        return Token("hr", rtrim(m.value, '\n'))
    }

    /**
     * `block.blockquote`, scanned by hand: lines starting with `>`, each with the lazy paragraph
     * continuation lines that follow it. Returns the length of the match, or -1.
     */
    private fun blockquoteLength(src: String, at: Int): Int {
        var p = at
        var matched = false
        while (p < src.length) {
            var q = p
            while (q < p + 3 && q < src.length && src[q] == ' ') q++
            if (q >= src.length || src[q] != '>') break
            q++
            if (q < src.length && src[q] == ' ') q++
            val lineEnd = Win.lineEnd(src, q)
            var end = lineEnd
            if (lineEnd > q) {
                while (end < src.length) {
                    val next = end + 1
                    if (Win.lead(src, next) in Win.BLOCKQUOTE_STOP && R.partBlockquoteStop.matchAt(Win.twoLines(src, next), 0) != null) break
                    val nl = Win.lineEnd(src, next)
                    if (nl == next) break
                    end = nl
                }
            }
            matched = true
            p = if (end < src.length) end + 1 else end
        }
        return if (matched) p - at else -1
    }

    private fun blockquote(src: String, at: Int): Token? {
        val length = blockquoteLength(src, at)
        if (length < 0) return null
        var lines = rtrim(src.substring(at, at + length), '\n').split("\n")
        var raw = ""
        var text = ""
        val tokens = mutableListOf<Token>()
        while (lines.isNotEmpty()) {
            var inBlockquote = false
            val currentLines = mutableListOf<String>()
            var i = 0
            while (i < lines.size) {
                if (R.otherBlockquoteStart.test(lines[i])) {
                    currentLines.add(lines[i])
                    inBlockquote = true
                } else if (inBlockquote) {
                    break
                } else {
                    currentLines.add(lines[i])
                }
                i++
            }
            lines = lines.subList(i, lines.size)
            val currentRaw = currentLines.joinToString("\n")
            val currentText = R.otherBlockquoteSetextReplace2.replace(R.otherBlockquoteSetextReplace.replace(currentRaw, "\n    \$1"), "")
            raw = if (raw.isNotEmpty()) "$raw\n$currentRaw" else currentRaw
            text = if (text.isNotEmpty()) "$text\n$currentText" else currentText
            val wasTop = top
            top = true
            blockTokens(currentText, tokens, true)
            top = wasTop
            if (lines.isEmpty()) break
            val lastToken = tokens.lastOrNull()
            if (lastToken?.type == "code") break
            if (lastToken?.type == "blockquote") {
                val oldToken = lastToken
                val newText = oldToken.raw + "\n" + R.otherBlockquoteSetextReplace2.replace(lines.joinToString("\n"), "")
                val newToken = blockquote(newText, 0)!!
                tokens[tokens.size - 1] = newToken
                val rest = jsSubstring(newText, newToken.raw.length).removePrefix("\n")
                val restLines = if (rest.isNotEmpty()) rest.split("\n").size else 0
                val consumed = if (restLines != 0) lines.subList(0, maxOf(0, lines.size - restLines)) else lines
                if (consumed.isNotEmpty()) raw = "$raw\n${consumed.joinToString("\n")}"
                text = jsSubstring(text, 0, text.length - oldToken.text.length) + newToken.text
                break
            }
            if (lastToken?.type == "list") {
                val oldToken = lastToken
                val newText = oldToken.raw + "\n" + lines.joinToString("\n")
                val newToken = list(newText, 0)!!
                tokens[tokens.size - 1] = newToken
                raw = jsSubstring(raw, 0, raw.length - oldToken.raw.length) + newToken.raw
                text = jsSubstring(text, 0, text.length - oldToken.raw.length) + newToken.raw
                lines = jsSubstring(newText, tokens.last().raw.length).split("\n")
                continue
            }
        }
        return Token("blockquote", raw, text, tokens)
    }

    private fun list(src: String, at: Int): Token? {
        val lead = Win.lead(src, at)
        if (lead !in "*+-" && lead !in '0'..'9') return null
        var cap = R.blockList.matchAt(Win.block(src, at), 0) ?: return null
        var bull = JsText.trim(cap.g(1)!!)
        val isOrdered = bull.length > 1
        val list = Token("list", "").also {
            it.ordered = isOrdered
            it.start = if (isOrdered) jsNumber(bull.substring(0, bull.length - 1)) else null
            it.loose = false
        }
        bull = if (isOrdered) "[0-9]{1,9}\\" + bull.last() else "\\" + bull
        val itemRegex = ListItemStops.item(bull)
        var endsWithBlankLine = false
        val listRaw = StringBuilder()
        var q = at
        while (q < src.length) {
            var endEarly = false
            // Built up line by line, so StringBuilders (a long item would make `+=` quadratic).
            val raw = StringBuilder()
            val itemContents = StringBuilder()
            val window = Win.block(src, q)
            cap = itemRegex.matchAt(window, 0) ?: break
            if (R.blockHr.matchAt(window, 0) != null) break
            raw.append(cap.value)
            q += cap.value.length
            val line0 = firstLine(cap.g(2)!!)
            val indentCol = cap.g(1)!!.length
            var line = R.otherLeadingSpaceTab.replaceFirstFn(line0) { expandTabs(it.value, indentCol) }
            var nextLine = src.substring(q, Win.lineEnd(src, q))
            var blankLine = JsText.trim(line).isEmpty()
            var indent: Int
            if (blankLine) {
                indent = indentCol + 1
            } else {
                indent = R.otherNonSpaceChar.search(line)
                indent = if (indent > 4) 1 else indent
                itemContents.append(line.substring(indent))
                indent += indentCol
            }
            if (blankLine && R.otherBlankLine.test(nextLine)) {
                raw.append(nextLine).append('\n')
                q = minOf(src.length, q + nextLine.length + 1)
                endEarly = true
            }
            if (!endEarly) {
                val stops = ListItemStops.forIndent(minOf(3, indent - 1).coerceAtLeast(0))
                val nextBullet = stops.nextBullet
                val hrRegex = stops.hr
                val fencesBegin = stops.fencesBegin
                val headingBegin = stops.headingBegin
                val htmlBegin = stops.htmlBegin
                val blockquoteBegin = stops.blockquoteBegin
                while (q < src.length) {
                    val rawLine = src.substring(q, Win.lineEnd(src, q))
                    nextLine = rawLine
                    val nextLineWithoutTabs = R.otherLeadingSpaceTab.replaceFirstFn(nextLine) { m -> m.value.replace("\t", "    ") }
                    if (fencesBegin.test(nextLine) || headingBegin.test(nextLine) || htmlBegin.test(nextLine) ||
                        blockquoteBegin.test(nextLine) || nextBullet.test(nextLine) || hrRegex.test(nextLine)
                    ) break
                    if (R.otherNonSpaceChar.search(nextLineWithoutTabs) >= indent || JsText.trim(nextLine).isEmpty()) {
                        itemContents.append('\n').append(nextLineWithoutTabs.substring(minOf(indent, nextLineWithoutTabs.length)))
                    } else {
                        if (blankLine) break
                        if (R.otherNonSpaceChar.search(line.replace("\t", "    ")) >= 4) break
                        if (fencesBegin.test(line)) break
                        if (headingBegin.test(line)) break
                        if (hrRegex.test(line)) break
                        itemContents.append('\n').append(nextLine)
                    }
                    blankLine = JsText.trim(nextLine).isEmpty()
                    raw.append(rawLine).append('\n')
                    q = minOf(src.length, q + rawLine.length + 1)
                    line = nextLineWithoutTabs.substring(minOf(indent, nextLineWithoutTabs.length))
                }
            }
            val itemRaw = raw.toString()
            val itemText = itemContents.toString()
            if (!list.loose) {
                if (endsWithBlankLine) list.loose = true else if (R.otherDoubleBlankLine.test(itemRaw)) endsWithBlankLine = true
            }
            list.items.add(Token("list_item", itemRaw, itemText, mutableListOf()).also { it.task = R.otherListIsTask.test(itemText) })
            listRaw.append(itemRaw)
        }
        list.raw = listRaw.toString()
        val lastItem = list.items.lastOrNull() ?: return null
        lastItem.raw = JsText.trimEnd(lastItem.raw)
        lastItem.text = JsText.trimEnd(lastItem.text)
        list.raw = JsText.trimEnd(list.raw)
        for (item in list.items) {
            top = false
            item.tokens = blockTokens(item.text, mutableListOf())
            if (!list.loose) {
                val spacers = item.tokens!!.filter { it.type == "space" }
                list.loose = spacers.isNotEmpty() && spacers.any { R.otherAnyLine.test(it.raw) }
            }
        }
        for (item in list.items) {
            val first = item.tokens!!.firstOrNull()
            if (item.task && (first?.type == "text" || first?.type == "paragraph")) {
                item.text = R.otherListReplaceTask.replaceFirst(item.text, "")
                first.raw = R.otherListReplaceTask.replaceFirst(first.raw, "")
                first.text = R.otherListReplaceTask.replaceFirst(first.text, "")
                for (k in inlineQueue.size - 1 downTo 0) {
                    if (R.otherListIsTask.test(inlineQueue[k].src)) {
                        inlineQueue[k].src = R.otherListReplaceTask.replaceFirst(inlineQueue[k].src, "")
                        break
                    }
                }
                val box = R.otherListTaskCheckbox.find(item.raw)
                if (box != null) {
                    val checkbox = Token("checkbox", box.value + " ").also { it.checked = box.value != "[ ]" }
                    item.checked = checkbox.checked
                    if (list.loose) {
                        val t0 = item.tokens!!.firstOrNull()
                        if (t0 != null && (t0.type == "paragraph" || t0.type == "text") && t0.tokens != null) {
                            t0.raw = checkbox.raw + t0.raw
                            t0.text = checkbox.raw + t0.text
                            t0.tokens!!.add(0, checkbox)
                        } else {
                            item.tokens!!.add(0, Token("paragraph", checkbox.raw, checkbox.raw, mutableListOf(checkbox)))
                        }
                    } else {
                        item.tokens!!.add(0, checkbox)
                    }
                }
            } else if (item.task) {
                item.task = false
            }
        }
        if (list.loose) {
            for (item in list.items) {
                item.loose = true
                for (t in item.tokens!!) if (t.type == "text") t.type = "paragraph"
            }
        }
        return list
    }

    /**
     * `block.html`: the site's rule is `^ {0,3}(?:` eight alternatives `)`, each a start and then a lazy
     * `[\s\S]*?` up to its terminator (or the end, so once a start matches the rule matches). The
     * starts are matched on the first line (`part.htmlStart1..8`); the terminators are found by scanning.
     */
    private fun html(src: String, at: Int): Token? {
        var q = at
        while (q < at + 3 && q < src.length && src[q] == ' ') q++
        if (q >= src.length || src[q] != '<') return null
        val line = Win.block(src, q)
        val end = htmlBlockEnd(src, q, line) ?: return null
        val raw = trimTrailingBlankLines(src.substring(at, end))
        return Token("html", raw, raw)
    }

    private fun htmlBlockEnd(src: String, q: Int, line: String): Int? {
        // 1. <script>, <pre>, <style>, <textarea>: up to the matching end tag, then the rest of its line.
        R.partHtmlStart1.matchAt(line, 0)?.let { m ->
            val close = "</" + m.g(1)!! + ">"
            val k = Win.indexOfAsciiIgnoreCase(src, close, q + m.value.length)
            return if (k < 0) src.length else Win.restOfLine(src, k + close.length)
        }
        // 2. A comment: `<!-->`, `<!--->`, or up to `-->`; then the rest of the line.
        if (R.partHtmlStart2.matchAt(line, 0) != null) {
            val p = q + 4
            val after = when {
                src.startsWith("->", p) -> p + 2
                src.startsWith(">", p) -> p + 1
                else -> src.indexOf("-->", p).let { if (it < 0) src.length else it + 3 }
            }
            return Win.restOfLine(src, after)
        }
        // 3-5. Processing instructions, declarations, CDATA.
        for ((start, close) in listOf(R.partHtmlStart3 to "?>", R.partHtmlStart4 to ">", R.partHtmlStart5 to "]]>")) {
            val m = start.matchAt(line, 0) ?: continue
            val k = src.indexOf(close, q + m.value.length)
            return if (k < 0) src.length else Win.restOfLine(src, k + close.length)
        }
        // 6, 7. Block tags, and any other complete open tag alone on its line: up to a blank line.
        for (start in listOf(R.partHtmlStart6, R.partHtmlStart7)) {
            val m = start.matchAt(line, 0) ?: continue
            return Win.untilBlankLine(src, q + m.value.length)
        }
        // 8. A closing tag alone on its line (its `\s*` before `>` may span lines): up to a blank line.
        var w = q + 2
        while (w < src.length && (src[w] in 'a'..'z' || src[w] in 'A'..'Z' || src[w] in '0'..'9' || src[w] == '-')) w++
        while (w < src.length && JsText.isWhitespace(src[w])) w++
        val m = R.partHtmlStart8.matchAt(src.substring(q, Win.blockEnd(src, minOf(w, src.length))), 0) ?: return null
        return Win.untilBlankLine(src, q + m.value.length)
    }

    /**
     * `block.def`. Its title may span lines, so the rule runs on the rest of the text, but only after a
     * cheap check of what it needs first: ` {0,3}[label]:`.
     */
    private fun def(src: String, at: Int): Token? {
        if (!startsLikeDef(src, at)) return null
        val m = R.blockDef.matchAt(src.substring(at), 0) ?: return null
        val tag = R.otherMultipleSpaceGlobal.replace(normalizeLabel(m.g(1)!!), " ")
        val href = if (m.g(2).truthy()) R.inlineAnyPunctuation.replace(R.otherHrefBrackets.replaceFirstWithGroup1(m.g(2)!!), "\$1") else ""
        val t3 = m.g(3)
        val title = if (t3.truthy()) R.inlineAnyPunctuation.replace(t3!!.substring(1, t3.length - 1), "\$1") else t3
        return Token("def", rtrim(m.value, '\n'), tag).also {
            it.href = href
            it.title = title
        }
    }

    /** ` {0,3}\[` then a label (backslash pairs, no unescaped `[`) closed by `]:`. Necessary for `block.def`. */
    private fun startsLikeDef(src: String, at: Int): Boolean {
        var p = at
        while (p < at + 3 && p < src.length && src[p] == ' ') p++
        if (p >= src.length || src[p] != '[') return false
        p++
        val labelStart = p
        while (p < src.length) {
            when (src[p]) {
                '\\' -> if (p + 1 < src.length) p += 2 else return false
                '[' -> return false
                ']' -> return p > labelStart && p + 1 < src.length && src[p + 1] == ':'
                else -> p++
            }
        }
        return false
    }

    /** `block.table`: the header and delimiter rows by regex, the body rows scanned by hand. */
    private fun table(src: String, at: Int): Token? {
        if (Win.nextLead(src, at) !in Win.TABLE_DELIMITER) return null
        val head = R.partTableHead.matchAt(Win.twoLines(src, at), 0) ?: return null
        var end = at + head.value.length
        var rowsText: String? = null
        if (end < src.length && src[end] == '\n') {
            val rowsStart = end + 1
            var p = rowsStart
            while (p < src.length) {
                if (Win.lead(src, p) in Win.TABLE_ROW_STOP && R.partTableRowStop.matchAt(Win.twoLines(src, p), 0) != null) break
                var q = p
                while (q < src.length && src[q] != '\n' && src[q] != '\r' && src[q] != '\u2028' && src[q] != '\u2029') q++
                if (q < src.length) {
                    if (src[q] != '\n') break
                    q++
                }
                p = q
            }
            rowsText = src.substring(rowsStart, p)
            end = p
            while (end < src.length && src[end] == '\n') end++
        } else if (end != src.length) {
            return null
        }
        val g1 = head.g(1)!!
        val g2 = head.g(2)!!
        if (!R.otherTableDelimiter.test(g2)) return null
        val headers = splitCells(g1)
        val aligns = R.otherTableAlignChars.replace(g2, "").split("|")
        val rows = if (rowsText != null && JsText.trim(rowsText).isNotEmpty()) R.otherTableRowBlankLine.replaceFirst(rowsText, "").split("\n") else emptyList()
        val item = Token("table", rtrim(src.substring(at, end), '\n'))
        if (headers.size != aligns.size) return null
        for (a in aligns) {
            item.align.add(
                when {
                    R.otherTableAlignRight.test(a) -> "right"
                    R.otherTableAlignCenter.test(a) -> "center"
                    R.otherTableAlignLeft.test(a) -> "left"
                    else -> null
                },
            )
        }
        for (i in headers.indices) item.header.add(Cell(headers[i], inline(headers[i]), true, item.align[i]))
        for (row in rows) {
            item.rows.add(splitCells(row, item.header.size).mapIndexed { i, cell -> Cell(cell, inline(cell), false, item.align.getOrNull(i)) })
        }
        return item
    }

    /**
     * `block.lheading`, scanned by hand (the regex repeats a group once per character): the text up to
     * the first line followed by a `===` or `---` underline, as long as no block starts on the way.
     */
    private fun lheading(src: String, at: Int): Token? {
        if (Win.lead(src, at) in Win.LHEADING_START && R.partLheadingStart.matchAt(Win.twoLines(src, at), 0) != null) return null
        // A scan that found no underline before stopping at index S also answers for every later start
        // up to S. Without this, a tight list item (one text token per line, each trying this rule
        // first) is rescanned to its end for every line. marked's regex rescans too, natively.
        if (src === noHeadingIn && at <= noHeadingUntil) return null
        val none = { stop: Int ->
            noHeadingIn = src
            noHeadingUntil = stop
            null
        }
        var i = at
        while (i < src.length) {
            val c = src[i]
            if (c == '\n') {
                if (i > at && Win.lead(src, i + 1).let { it == '=' || it == '-' }) {
                    val u = R.partLheadingUnderline.matchAt(src.substring(i, Win.blockEnd(src, minOf(i + 1, src.length))), 0)
                    if (u != null) {
                        val text = JsText.trim(src.substring(at, i))
                        val raw = rtrim(src.substring(at, i + u.value.length), '\n')
                        return Token("heading", raw, text, inline(text)).also { it.depth = if (u.g(1)!![0] == '=') 1 else 2 }
                    }
                }
                val stopLead = Win.lead(src, i + 1)
                if ((stopLead in Win.LHEADING_STOP || Win.blankLine(src, i + 1)) && R.partLheadingStop.matchAt(Win.twoLines(src, i + 1), 0) != null) return none(i)
            } else if (c == '\r' || c == '\u2028' || c == '\u2029') {
                return none(i)
            }
            i++
        }
        return none(src.length)
    }

    /** `block.paragraph`, scanned by hand: the first line, then each next line unless a block starts there. */
    private fun paragraph(src: String, at: Int): Token? {
        var end = Win.lineEnd(src, at)
        if (end == at) return null
        while (end < src.length) {
            val next = end + 1
            val stops = Win.lead(src, next) in Win.PARAGRAPH_STOP || Win.nextLead(src, next) in Win.TABLE_DELIMITER
            if (stops && R.partParagraphStop.matchAt(Win.twoLines(src, next), 0) != null) break
            val lineEnd = Win.lineEnd(src, next)
            if (lineEnd == next) break
            end = lineEnd
        }
        val text = src.substring(at, end)
        return Token("paragraph", text, text, inline(text))
    }

    /** `block.text` (`^[^\n]+`). */
    private fun text(src: String, at: Int): Token? {
        val end = Win.lineEnd(src, at)
        if (end == at) return null
        val t = src.substring(at, end)
        return Token("text", t, t, inline(t))
    }

    // -- inline (each tokenizer reads [src] from [at]) --

    private fun linkInText(e: String): Boolean {
        if (!e.contains('[')) return false
        for (r in R.inlineBlockSkip.findAll(e)) {
            if (R.inlineLink.test(r.value) && (r.range.first == 0 || e[r.range.first - 1] != '!')) return true
        }
        for (t in R.inlineReflinkSearch.findAll(e)) {
            val s = t.value
            val r = s.lastIndexOf('[')
            if (!(s[0] == '!' || !links.containsKey(normalizeLabel(s.substring(r + 1, s.length - 1)))) &&
                !(r > 1 && linkInText(s.substring(1, r - 1)))
            ) return true
        }
        return false
    }

    private fun maskReflinks(r: String): String {
        val n = r.lastIndexOf('[')
        if (!links.containsKey(normalizeLabel(r.substring(n + 1, r.length - 1)))) return r
        if (n > 1 && r[0] != '!') {
            val s = r.substring(1, n - 1)
            if (linkInText(s)) {
                return "[" + R.inlineReflinkSearch.replace(s) { maskReflinks(it.value) } + "][" + "a".repeat(r.length - n - 2) + "]"
            }
        }
        return "[" + "a".repeat(r.length - 2) + "]"
    }

    /** `src.replace(inline.anyPunctuation, m => "+".repeat(m.length))`, scanned by hand. */
    private fun maskEscapes(s: String): String {
        var i = s.indexOf('\\')
        if (i < 0) return s
        val sb = StringBuilder(s)
        while (i >= 0 && i + 1 < s.length) {
            val n = 1 + charCount(s.cpAt(i + 1))
            if (R.inlineAnyPunctuation.matchAt(s.substring(i, i + n), 0) != null) {
                for (k in i until i + n) sb[k] = '+'
                i = s.indexOf('\\', i + n)
            } else {
                i = s.indexOf('\\', i + 1)
            }
        }
        return sb.toString()
    }

    fun inlineTokens(src: String, tokens: MutableList<Token> = mutableListOf()): MutableList<Token> {
        // The masked copy has the same length as src: link texts, escapes, code spans and tags blanked out.
        var masked = src
        // Masking reference links changes nothing unless the document defines some.
        if (links.isNotEmpty() && src.contains('[')) masked = R.inlineReflinkSearch.replaceEach(masked) { maskReflinks(it) }
        masked = maskEscapes(masked)
        // marked keeps `match[2].length` characters, but that group is empty or absent, so always none.
        masked = R.inlineBlockSkip.replaceEach(masked) { m -> "[" + "a".repeat(m.length - 2) + "]" }
        var pos = 0
        var keepPrevChar = false
        var prevChar = ""
        var guard = Int.MAX_VALUE
        var growing: Growing? = null
        fun add(t: Token) {
            growing?.flush()
            growing = null
            tokens.add(t)
        }
        fun merge(last: Token, t: Token) {
            val g = growing?.takeIf { it.token === last } ?: run {
                growing?.flush()
                Growing(last).also { growing = it }
            }
            g.raw.append(t.raw)
            g.text.append(t.text)
        }
        while (pos < src.length) {
            val remaining = src.length - pos
            if (remaining < guard) guard = remaining else error("Infinite loop on byte: ${src[pos].code}")
            if (!keepPrevChar) prevChar = ""
            keepPrevChar = false
            var t: Token? = escape(src, pos) ?: tag(src, pos) ?: link(src, pos)
            if (t != null) {
                pos = advance(src, pos, t)
                add(t)
                continue
            }
            t = reflink(src, pos)
            if (t != null) {
                pos = advance(src, pos, t)
                val last = tokens.lastOrNull()
                if (t.type == "text" && last?.type == "text") merge(last, t) else add(t)
                continue
            }
            t = emStrong(src, pos, masked, prevChar) ?: codespan(src, pos) ?: br(src, pos) ?: del(src, pos, masked, prevChar) ?:
                autolink(src, pos) ?: (if (!inLink) url(src, pos) else null)
            if (t != null) {
                pos = advance(src, pos, t)
                add(t)
                continue
            }
            t = inlineText(src, pos)
            if (t != null) {
                pos = advance(src, pos, t)
                if (!t.raw.endsWith("_")) prevChar = t.raw.substring(t.raw.length - 1)
                keepPrevChar = true
                val last = tokens.lastOrNull()
                if (last?.type == "text") merge(last, t) else add(t)
                continue
            }
            if (pos < src.length) error("Infinite loop on byte: ${src[pos].code}")
        }
        growing?.flush()
        return tokens
    }

    private fun escape(src: String, at: Int): Token? {
        if (src[at] != '\\') return null
        val m = R.inlineEscape.matchAt(src.substring(at, minOf(src.length, at + 2)), 0) ?: return null
        return Token("escape", m.value, m.g(1)!!)
    }

    /** `inline.tag` at [at]: every alternative starts with `<`. */
    private fun tagMatch(src: String, at: Int): MatchResult? =
        if (at < src.length && src[at] == '<') R.inlineTag.matchAt(src.substring(at, tagReach(src, at)), 0) else null

    /**
     * How far `inline.tag` can read from the `<` at [at]: a comment to `-->`, a declaration or CDATA
     * section to its `>`, an end tag to its `>`, a processing instruction to `?>`, and an open tag
     * through its attributes (quoted values may hold `>` and newlines) to its `>`. Two characters of
     * slack; the end of the text when a construct doesn't close.
     */
    private fun tagReach(s: String, at: Int): Int {
        val n = s.length
        fun after(needle: String, from: Int): Int = s.indexOf(needle, from).let { if (it < 0) n else it + needle.length }
        val reach = when (s.getOrNull(at + 1)) {
            '!' -> maxOf(after("-->", at + 4), after(">", at + 2), after("]]>", at + 2))
            '?' -> after("?>", at + 2)
            '/' -> {
                var q = at + 2
                while (q < n && (s[q].isLetterOrDigit() || s[q] == '-')) q++
                while (q < n && JsText.isWhitespace(s[q])) q++
                q + 1
            }
            else -> openTagReach(s, at)
        }
        return minOf(n, reach + 2)
    }

    /** `<name (attr(=value)?)* /?>`, scanned as the rule reads it (each step has one way to go). */
    private fun openTagReach(s: String, at: Int): Int {
        val n = s.length
        var q = at + 1
        while (q < n && (s[q].isLetterOrDigit() || s[q] == '-')) q++
        while (true) {
            var w = q
            while (w < n && JsText.isWhitespace(s[w])) w++
            if (w >= n) return n
            if (s[w] == '/' || s[w] == '>') return w + 2
            if (w == q) return w + 1 // an attribute needs whitespace before it
            val c = s[w]
            if (!(c in 'a'..'z' || c in 'A'..'Z' || c == ':' || c == '_')) return w + 1
            var e = w + 1
            while (e < n && (s[e] in 'a'..'z' || s[e] in 'A'..'Z' || s[e] in '0'..'9' || s[e] in "_.:-")) e++
            var v = e
            while (v < n && JsText.isWhitespace(s[v])) v++
            if (v < n && s[v] == '=') {
                v++
                while (v < n && JsText.isWhitespace(s[v])) v++
                if (v >= n) return n
                q = when (s[v]) {
                    '"', '\'' -> s.indexOf(s[v], v + 1).let { if (it < 0) return n else it + 1 }
                    else -> {
                        var u = v
                        while (u < n && !JsText.isWhitespace(s[u]) && s[u] !in "\"'=<>`") u++
                        if (u == v) return v + 1
                        u
                    }
                }
            } else {
                q = e
            }
        }
    }

    /**
     * Where a link label (`!?\[` at [open]) closes: the index of its `]`, or -1 if it can't close, or
     * [UNKNOWN] when the rule could read it more than one way. Its items: brackets nested two deep,
     * backslash pairs, a backtick run closed by the next run, and anything else.
     */
    private fun labelEnd(s: String, open: Int): Int {
        val n = s.length
        var p = open + 1
        while (p < n) {
            when (s[p]) {
                ']' -> return p
                '\\' -> if (p + 1 < n) p += 2 else return -1
                '[' -> {
                    var q = p + 1
                    var depth = 1
                    while (q < n && depth > 0) {
                        when (s[q]) {
                            '\\' -> q++
                            '[' -> if (depth == 2) return -1 else depth++
                            ']' -> depth--
                        }
                        q++
                    }
                    if (depth > 0) return -1
                    p = q
                }
                '`' -> {
                    val runEnd = runEnd(s, p, '`')
                    // `` ``+(?=\]) `` is a second reading when the run is followed by `]`.
                    if (runEnd - p >= 2 && runEnd < n && s[runEnd] == ']') return UNKNOWN
                    val next = s.indexOf('`', runEnd)
                    if (next < 0) return -1
                    p = runEnd(s, next, '`')
                }
                else -> p++
            }
        }
        return -1
    }

    /** How far `inline.link` can read from [at] (see [labelEnd]); the end of the text when unsure. */
    private fun linkReach(s: String, at: Int): Int {
        val n = s.length
        val open = if (s[at] == '!') at + 1 else at
        val label = labelEnd(s, open)
        if (label < 0) return n // can't close, or more than one reading: let the rule read the rest
        if (label + 1 >= n || s[label + 1] != '(') return minOf(n, label + 3)
        var h = label + 2
        while (h < n && JsText.isWhitespace(s[h])) h++
        // The destination: `<…>` (within the line), or a run up to a space or control character.
        var reach = h + 1
        val ends = mutableListOf<Int>()
        if (h < n && s[h] == '<') {
            var q = h + 1
            while (q < n && s[q] != '>' && s[q] != '\n' && s[q] != '<') q += if (s[q] == '\\' && q + 1 < n && s[q + 1] != '\n') 2 else 1
            reach = maxOf(reach, q + 1)
            if (q < n && s[q] == '>') ends += q + 1
        }
        var r = h
        while (r < n && s[r] != ' ' && s[r] >= ' ') r++
        reach = maxOf(reach, r + 1)
        ends += r
        // An optional title after spaces (and at most one newline), then whitespace and `)`.
        for (from in ends) {
            var t = from
            while (t < n && (s[t] == ' ' || s[t] == '\t')) t++
            if (t < n && s[t] == '\n') t++
            while (t < n && (s[t] == ' ' || s[t] == '\t')) t++
            var end = t
            if (t < n && s[t] in "\"'(") {
                val close = if (s[t] == '(') ')' else s[t]
                var q = t + 1
                while (q < n && !(s[q] == close && s[q - 1] != '\\')) q++
                if (q >= n) return n
                end = q + 1
            }
            while (end < n && JsText.isWhitespace(s[end])) end++
            reach = maxOf(reach, end + 1)
        }
        return minOf(n, reach + 2)
    }

    /** How far `inline.reflink` and then `inline.nolink` can read from [at]. */
    private fun reflinkReach(s: String, at: Int): Int {
        val n = s.length
        val open = if (s[at] == '!') at + 1 else at
        val label = labelEnd(s, open)
        if (label == UNKNOWN) return n
        var reach = open + 2
        if (label >= 0) {
            reach = label + 2
            if (label + 1 < n && s[label + 1] == '[') reach = maxOf(reach, simpleLabelEnd(s, label + 1) + 2)
        } else {
            return n
        }
        // nolink: a plain label (no brackets inside), then an optional `[]`.
        reach = maxOf(reach, simpleLabelEnd(s, open) + 4)
        return minOf(n, reach + 2)
    }

    /** `\[(?:\\[\s\S]|[^\[\]\\]++)+\]` from [open]: the index of the `]`, or where it fails. */
    private fun simpleLabelEnd(s: String, open: Int): Int {
        var p = open + 1
        while (p < s.length) {
            when (s[p]) {
                ']', '[' -> return p
                '\\' -> p += 2
                else -> p++
            }
        }
        return s.length
    }

    private fun tag(src: String, at: Int): Token? {
        val m = tagMatch(src, at) ?: return null
        val raw = m.value
        if (!inLink && R.otherStartATag.test(raw)) inLink = true else if (inLink && R.otherEndATag.test(raw)) inLink = false
        if (!inRawBlock && R.otherStartPreScriptTag.test(raw)) inRawBlock = true else if (inRawBlock && R.otherEndPreScriptTag.test(raw)) inRawBlock = false
        return Token("html", raw, raw)
    }

    /** Is there raw HTML or an autolink inside the link text that runs past it? */
    private fun htmlInLinkText(src: String, at: Int, text: String, offset: Int): Boolean {
        if (!text.contains('<')) return false
        var s = 0
        while (s < text.length) {
            if (text[s] == '\\') {
                s += 2
                continue
            }
            if (text[s] == '`') {
                val code = R.inlineCode.exec(text.substring(s))
                if (code != null) {
                    s += code.value.length
                    continue
                }
            }
            if (text[s] != '<') {
                s++
                continue
            }
            val p = minOf(src.length, at + offset + s)
            val l = tagMatch(src, p) ?: autolinkMatch(src, p)
            if (l != null) {
                if (l.value.length > text.length - s) return true
                s += l.value.length
                continue
            }
            s++
        }
        return false
    }

    private fun findClosingBracket(str: String): Int {
        if (str.indexOf(')') == -1) return -1
        var level = 0
        var i = 0
        while (i < str.length) {
            when (str[i]) {
                '\\' -> i++
                '(' -> level++
                ')' -> if (--level < 0) return i
            }
            i++
        }
        return if (level > 0) -2 else -1
    }

    /** `!?\[` at [at]: links, images and reference links start this way. */
    private fun startsLink(src: String, at: Int): Boolean =
        src[at] == '[' || (src[at] == '!' && at + 1 < src.length && src[at + 1] == '[')

    private fun link(src: String, at: Int): Token? {
        if (!startsLink(src, at)) return null
        val m = R.inlineLink.matchAt(src.substring(at, linkReach(src, at)), 0) ?: return null
        val cap = arrayOf(m.value, m.g(1) ?: "", m.g(2) ?: "", m.g(3))
        val offset = if (cap[0]!![0] == '!') 2 else 1
        if (htmlInLinkText(src, at, cap[1]!!, offset)) return null
        val trimmedUrl = JsText.trim(cap[2]!!)
        if (R.otherStartAngleBracket.test(trimmedUrl)) {
            if (!R.otherEndAngleBracket.test(trimmedUrl)) return null
            val rtrimSlash = rtrim(trimmedUrl.substring(0, trimmedUrl.length - 1), '\\')
            if ((trimmedUrl.length - rtrimSlash.length) % 2 == 0) return null
        } else {
            val lastParen = findClosingBracket(cap[2]!!)
            if (lastParen == -2) return null
            if (lastParen > -1) {
                val start = if (cap[0]!!.indexOf('!') == 0) 5 else 4
                val linkLen = start + cap[1]!!.length + lastParen
                cap[2] = cap[2]!!.substring(0, lastParen)
                cap[0] = JsText.trim(cap[0]!!.substring(0, minOf(linkLen, cap[0]!!.length)))
                cap[3] = ""
            }
        }
        var href = cap[2]!!
        val title = if (cap[3].truthy()) cap[3]!!.substring(1, cap[3]!!.length - 1) else ""
        href = JsText.trim(href)
        if (R.otherStartAngleBracket.test(href)) href = href.substring(1, maxOf(1, href.length - 1))
        return outputLink(
            cap,
            if (href.isNotEmpty()) R.inlineAnyPunctuation.replace(href, "\$1") else href,
            if (title.isNotEmpty()) R.inlineAnyPunctuation.replace(title, "\$1") else title,
            cap[0]!!,
        )
    }

    private fun outputLink(cap: Array<String?>, href: String, title: String?, raw: String): Token? {
        val text = R.otherOutputLinkReplace.replace(cap[1]!!, "\$1")
        val isImage = cap[0]!![0] == '!'
        inLink = true
        val prevEmitted = linkEmitted
        val prevRaw = inRawBlock
        linkEmitted = false
        val tokens = inlineTokens(text)
        val emitted = linkEmitted
        linkEmitted = prevEmitted
        inLink = false
        if (!isImage) {
            if (emitted) {
                inRawBlock = prevRaw
                return null
            }
            linkEmitted = true
        }
        return Token(if (isImage) "image" else "link", raw, text, tokens).also {
            it.href = href
            it.title = title.takeIf { t -> !t.isNullOrEmpty() }
        }
    }

    private fun reflink(src: String, at: Int): Token? {
        if (!startsLink(src, at)) return null
        val rest = src.substring(at, reflinkReach(src, at))
        val m = R.inlineReflink.exec(rest) ?: R.inlineNolink.exec(rest) ?: return null
        val offset = if (m.value[0] == '!') 2 else 1
        if (htmlInLinkText(src, at, m.g(1) ?: "", offset)) return null
        val key = normalizeLabel(R.otherMultipleSpaceGlobal.replace(if (m.g(2).truthy()) m.g(2)!! else m.g(1) ?: "", " "))
        val def = links[key]
        if (def == null) {
            val c = m.value.substring(0, 1)
            return Token("text", c, c)
        }
        return outputLink(arrayOf(m.value, m.g(1) ?: "", m.g(2), null), def.href, def.title, m.value)
    }

    /** The end of the run of [c] starting at [at]. */
    private fun runEnd(s: String, at: Int, c: Char): Int {
        var q = at
        while (q < s.length && s[q] == c) q++
        return q
    }

    /**
     * `re.exec(masked.slice(base))` from [from] for the closing-delimiter rules, without copying the
     * rest of the text: the window ends two characters after the next run of [delim] (as far as those
     * rules read from any position before that run ends); a match that starts before the run ends is
     * exact, otherwise the window grows. The rules' `^` alternative (tried at [base] only) reads up to
     * [firstReach]. Returns the match with its offsets relative to [base].
     */
    private fun findDelimiter(re: Regex, masked: String, base: Int, from: Int, delim: Char, firstReach: Int): Delimiter? {
        val start = base + from
        if (start > masked.length) return null
        // From the second search on, start the window one character early so `^` can't match at its start.
        val windowStart = if (from == 0) base else start - 1
        var runs = 1
        while (true) {
            var q = start
            var lastRunEnd = -1
            for (k in 0 until runs) {
                val r = masked.indexOf(delim, q)
                if (r < 0) {
                    lastRunEnd = -1
                    break
                }
                q = runEnd(masked, r, delim)
                lastRunEnd = q
            }
            var end = if (lastRunEnd < 0) masked.length else minOf(masked.length, lastRunEnd + 3)
            if (from == 0) end = maxOf(end, firstReach)
            val m = re.find(masked.substring(windowStart, end), start - windowStart)
            if (end == masked.length) return m?.let { Delimiter(it, windowStart - base) }
            if (m != null && windowStart + m.range.first < lastRunEnd) return Delimiter(m, windowStart - base)
            runs *= 2
        }
    }

    /** How far the `^` alternative of the em/strong closing rules can read: past five `*` or `_` characters. */
    private fun emStrongFirstReach(masked: String, base: Int): Int {
        var seen = 0
        var i = base
        while (i < masked.length) {
            val c = masked[i]
            if (c == '*' || c == '_') {
                seen++
                if (seen == 6) return minOf(masked.length, i + 2)
            }
            i++
        }
        return masked.length
    }

    private fun emStrong(src: String, at: Int, maskedSrc: String, prevChar: String): Token? {
        val c0 = src[at]
        if (c0 != '*' && c0 != '_') return null
        val match = R.inlineEmStrongLDelim.matchAt(src.substring(at, minOf(src.length, runEnd(src, at, c0) + 2)), 0) ?: return null
        val g = { i: Int -> match.g(i).truthy() }
        if (!g(1) && !g(2) && !g(3) && !g(4)) return null
        if (g(4) && R.otherUnicodeAlphaNumeric.test(prevChar)) return null
        if ((g(1) || g(3)) && prevChar.isNotEmpty() && R.inlinePunctuation.exec(prevChar) == null) return null
        val lLength = cpCount(match.value) - 1
        var delimTotal = lLength
        var midDelimTotal = 0
        val lastCharLength0 = match.value[0]
        val prevIsSame = prevChar == lastCharLength0.toString()
        val endReg = if (lastCharLength0 == '*') R.inlineEmStrongRDelimAst else R.inlineEmStrongRDelimUnd
        // marked: `maskedSrc.slice(-1 * src.length + lLength)`, i.e. the masked text from at + lLength.
        val base = at + lLength
        val firstReach = emStrongFirstReach(maskedSrc, base)
        var pos = 0
        while (true) {
            val m = findDelimiter(endReg, maskedSrc, base, pos, lastCharLength0, firstReach) ?: break
            pos = m.end
            val rDelim = (1..6).firstNotNullOfOrNull { i -> m.g(i).takeIf { it.truthy() } } ?: continue
            var rLength = cpCount(rDelim)
            if (m.g(3).truthy() || m.g(4).truthy()) {
                delimTotal += rLength
                continue
            }
            if (m.g(5).truthy() || m.g(6).truthy()) {
                if (lLength % 3 != 0 && (lLength + rLength) % 3 == 0) {
                    midDelimTotal += rLength
                    continue
                }
                if (prevIsSame) break
            }
            delimTotal -= rLength
            if (delimTotal > 0) continue
            rLength = minOf(rLength, rLength + delimTotal + midDelimTotal)
            val firstLen = charCount(m.value.cpAt(0))
            val raw = src.substring(at, minOf(src.length, at + lLength + m.start + firstLen + rLength))
            if (minOf(lLength, rLength) % 2 != 0) {
                val text = jsSlice(raw, 1, -1)
                return Token("em", raw, text, inlineTokens(text))
            }
            val text = jsSlice(raw, 2, -2)
            return Token("strong", raw, text, inlineTokens(text))
        }
        return null
    }

    /**
     * `inline.code`: an opening backtick run, then up to the first later run of exactly as many backticks
     * (the content has no such run), so the window ends one character after that run.
     */
    private fun codespan(src: String, at: Int): Token? {
        if (src[at] != '`') return null
        val openEnd = runEnd(src, at, '`')
        val open = openEnd - at
        var end = src.length
        var p = openEnd + 1
        while (p < src.length) {
            val r = src.indexOf('`', p)
            if (r < 0) break
            val q = runEnd(src, r, '`')
            if (q - r == open) {
                end = minOf(src.length, q + 1)
                break
            }
            p = q
        }
        val m = R.inlineCode.matchAt(src.substring(at, end), 0) ?: return null
        var text = m.g(2)!!.replace("\n", " ")
        val hasNonSpace = R.otherNonSpaceChar.test(text)
        val hasSpaceAtEnds = R.otherStartingSpaceChar.test(text) && R.otherEndingSpaceChar.test(text)
        if (hasNonSpace && hasSpaceAtEnds) text = text.substring(1, text.length - 1)
        return Token("codespan", m.value, text)
    }

    /** `inline.br` (`^( {2,}|\\)\n(?!\s*$)[ \t]*`): reads to the first non-space character after the newline. */
    private fun br(src: String, at: Int): Token? {
        val c = src[at]
        if (c != ' ' && c != '\\') return null
        var q = if (c == '\\') at + 1 else runEnd(src, at, ' ')
        if (q >= src.length || src[q] != '\n') return null
        q++
        while (q < src.length && JsText.isWhitespace(src[q])) q++
        val m = R.inlineBr.matchAt(src.substring(at, minOf(src.length, q + 1)), 0) ?: return null
        return Token("br", m.value)
    }

    private fun del(src: String, at: Int, maskedSrc: String, prevChar: String): Token? {
        if (src[at] != '~') return null
        val match = R.inlineDelLDelim.matchAt(src.substring(at, minOf(src.length, at + 4)), 0) ?: return null
        if (match.g(1).truthy() && prevChar.isNotEmpty() && R.inlinePunctuation.exec(prevChar) == null) return null
        val lLength = cpCount(match.value) - 1
        var delimTotal = lLength
        val base = at + lLength
        var pos = 0
        while (true) {
            val m = findDelimiter(R.inlineDelRDelim, maskedSrc, base, pos, '~', base) ?: break
            pos = m.end
            val rDelim = (1..6).firstNotNullOfOrNull { i -> m.g(i).takeIf { it.truthy() } } ?: continue
            var rLength = cpCount(rDelim)
            if (rLength != lLength) continue
            if (m.g(3).truthy() || m.g(4).truthy()) {
                delimTotal += rLength
                continue
            }
            delimTotal -= rLength
            if (delimTotal > 0) continue
            rLength = minOf(rLength, rLength + delimTotal)
            val firstLen = charCount(m.value.cpAt(0))
            val raw = src.substring(at, minOf(src.length, at + lLength + m.start + firstLen + rLength))
            val text = jsSlice(raw, lLength, -lLength)
            return Token("del", raw, text, inlineTokens(text))
        }
        return null
    }

    /** `inline.autolink`: `<`, then characters up to the first space, `<` or `>` and one more. */
    private fun autolinkMatch(src: String, at: Int): MatchResult? {
        if (at >= src.length || src[at] != '<') return null
        var q = at + 1
        while (q < src.length && !JsText.isWhitespace(src[q]) && src[q] != '<' && src[q] != '>' && src[q] >= ' ') q++
        return R.inlineAutolink.matchAt(src.substring(at, minOf(src.length, q + 2)), 0)
    }

    private fun autolink(src: String, at: Int): Token? {
        val m = autolinkMatch(src, at) ?: return null
        val text = m.g(1)!!
        val href = if (m.g(2) == "@") "mailto:$text" else text
        return Token("link", m.value, text, mutableListOf(Token("text", text, text))).also {
            it.href = href
            it.autolink = true
        }
    }

    /** `inline.url`: every alternative stays within a run of characters other than spaces and `<`. */
    private fun url(src: String, at: Int): Token? {
        if (!mayStartUrl(src, at)) return null
        var q = at
        while (q < src.length && !JsText.isWhitespace(src[q]) && src[q] != '<') q++
        val m = R.inlineUrl.matchAt(src.substring(at, minOf(src.length, q + 2)), 0) ?: return null
        var raw = m.value
        val text: String
        val href: String
        if (m.g(2) == "@") {
            text = raw
            href = "mailto:$text"
        } else {
            var prev: String
            do {
                prev = raw
                raw = R.inlineBackpedal.exec(raw)?.value ?: ""
            } while (prev != raw)
            text = raw
            href = if (m.g(1) == "www.") "http://$raw" else raw
        }
        return Token("link", raw, text, mutableListOf(Token("text", text, text))).also {
            it.href = href
            it.autolink = true
        }
    }

    /**
     * Every `inline.url` alternative starts with `mailto:`, `xmpp:`, `http://`, `https://`, `ftp://`,
     * `www.` or a run of address characters followed by `@`.
     */
    private fun mayStartUrl(s: String, at: Int): Boolean {
        if (s.startsWith("mailto:", at) || s.startsWith("xmpp:", at) || s.startsWith("www.", at)) return true
        val c = s[at]
        if (c == 'h' || c == 'H' || c == 'f' || c == 'F') {
            var i = at + 1
            while (i < s.length && i < at + 6 && s[i].isLetter()) i++
            if (s.startsWith("://", i)) return true
        }
        var i = at
        while (i < s.length && (s[i] in 'a'..'z' || s[i] in 'A'..'Z' || s[i] in '0'..'9' || s[i] in "._+-")) i++
        return i > at && i < s.length && s[i] == '@'
    }

    /**
     * How far `inline.text` can read from [at]. Its lazy body stops for certain at a special character
     * (`\ < ! [ ` * ~ _`), "http", "ftp://" or "www."; lookaheads before that point read at most six
     * characters on, or along a run of e-mail address characters.
     */
    private fun inlineTextReach(src: String, at: Int): Int {
        val c = src[at]
        var stop = at + 1
        if (c == '`' || c == '~') stop = runEnd(src, at, c)
        while (stop < src.length && !certainTextStop(src, stop)) stop++
        if (stop >= src.length) return src.length
        var q = stop
        while (q < src.length && isEmailChar(src[q])) q++
        return minOf(src.length, maxOf(q + 1, stop + 7))
    }

    private fun certainTextStop(s: String, i: Int): Boolean = when (s[i]) {
        '\\', '<', '!', '[', '`', '*', '~', '_' -> true
        'h', 'H' -> i + 3 < s.length && s[i + 1] in "tT" && s[i + 2] in "tT" && s[i + 3] in "pP"
        'f', 'F' -> i + 5 < s.length && s[i + 1] in "tT" && s[i + 2] in "pP" && s[i + 3] == ':' && s[i + 4] == '/' && s[i + 5] == '/'
        'w' -> s.startsWith("ww.", i + 1)
        else -> false
    }

    private fun isEmailChar(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in ".!#$%&'*+/=?_`{|}~-"

    private fun inlineText(src: String, at: Int): Token? {
        val m = R.inlineText.matchAt(src.substring(at, inlineTextReach(src, at)), 0) ?: return null
        val raw = m.value
        val text = if (inRawBlock) raw else decodeNumericReferences(raw)
        return Token("text", raw, text).also { it.escaped = inRawBlock }
    }

    /** `raw.replace(other.numericCharacterReference, …)`, scanned by hand (a match is at most ten characters). */
    private fun decodeNumericReferences(raw: String): String {
        var i = raw.indexOf("&#")
        if (i < 0) return raw
        val sb = StringBuilder()
        var copied = 0
        while (i >= 0) {
            val r = R.otherNumericCharacterReference.matchAt(raw.substring(i, minOf(raw.length, i + 10)), 0)
            if (r == null) {
                i = raw.indexOf("&#", i + 1)
                continue
            }
            val dec = r.g(1)
            val n = if (dec == null) r.g(2)!!.toLong(16) else dec.toLong()
            sb.append(raw, copied, i)
            sb.append(if (n == 0L || n > 1114111L || n in 55296L..57343L) "�" else StringBuilder().appendCodePoint(n.toInt()).toString())
            copied = i + r.value.length
            i = raw.indexOf("&#", copied)
        }
        sb.append(raw, copied, raw.length)
        return sb.toString()
    }

    companion object {
        private const val UNKNOWN = -2

        const val BLOCK_TAGS =
            "address|article|aside|base|basefont|blockquote|body|caption|center|col|colgroup|dd|details|dialog|dir|div|dl|dt|fieldset|" +
                "figcaption|figure|footer|form|frame|frameset|h[1-6]|head|header|hr|html|iframe|legend|li|link|main|menu|menuitem|meta|nav|" +
                "noframes|ol|optgroup|option|p|param|search|section|summary|table|tbody|td|tfoot|th|thead|title|tr|track|ul"

        /** JS `+str` for the ordered-list start (digits only here). */
        private fun jsNumber(s: String): Int = s.toLongOrNull()?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt() ?: 0
    }
}

/** A closing-delimiter match, with offsets relative to the search base. */
private class Delimiter(private val m: MatchResult, private val shift: Int) {
    val value: String get() = m.value
    val start: Int get() = m.range.first + shift
    val end: Int get() = m.range.last + 1 + shift
    fun g(i: Int): String? = m.g(i)
}

// ---- Parser and renderer ----

internal class Parser {
    fun parse(tokens: List<Token>): String {
        val out = StringBuilder()
        for (t in tokens) {
            out.append(
                when (t.type) {
                    "space", "def" -> ""
                    "hr" -> "<hr>\n"
                    "heading" -> "<h${t.depth}>${parseInline(t.tokens!!)}</h${t.depth}>\n"
                    "code" -> code(t)
                    "table" -> table(t)
                    "blockquote" -> "<blockquote>\n${parse(t.tokens!!)}</blockquote>\n"
                    "list" -> list(t)
                    "checkbox" -> checkbox(t)
                    "html" -> t.text
                    "paragraph" -> "<p>${parseInline(t.tokens!!)}</p>\n"
                    "text" -> text(t)
                    else -> error("Token with \"${t.type}\" type was not found.")
                },
            )
        }
        return out.toString()
    }

    fun parseInline(tokens: List<Token>, plain: Boolean = false): String {
        val out = StringBuilder()
        for (t in tokens) {
            out.append(if (plain) plainText(t) else inline(t))
        }
        return out.toString()
    }

    private fun inline(t: Token): String = when (t.type) {
        "escape", "text" -> text(t)
        "html" -> t.text
        "link" -> link(t)
        "image" -> image(t)
        "checkbox" -> checkbox(t)
        "strong" -> "<strong>${parseInline(t.tokens!!)}</strong>"
        "em" -> "<em>${parseInline(t.tokens!!)}</em>"
        "codespan" -> "<code>${escapeHtml(t.text, true)}</code>"
        "br" -> "<br>"
        "del" -> "<del>${parseInline(t.tokens!!)}</del>"
        else -> error("Token with \"${t.type}\" type was not found.")
    }

    /** marked's TextRenderer (used for image alt text). */
    private fun plainText(t: Token): String = when (t.type) {
        "escape", "text", "strong", "em", "codespan", "del", "html", "link", "image" -> t.text
        "br" -> ""
        "checkbox" -> t.raw
        else -> error("Token with \"${t.type}\" type was not found.")
    }

    private fun text(t: Token): String = when {
        t.tokens != null -> parseInline(t.tokens!!)
        t.escaped -> t.text
        else -> escapeHtml(t.text)
    }

    private fun code(t: Token): String {
        val langString = t.lang?.let { R.otherNotSpaceStart.find(it)?.value }
        val code = if (t.text.isNotEmpty()) R.otherEndingNewline.replaceFirst(t.text, "") + "\n" else ""
        val body = if (t.escaped) code else escapeHtml(code, true)
        return if (!langString.isNullOrEmpty()) {
            "<pre><code class=\"language-${escapeHtml(langString)}\">$body</code></pre>\n"
        } else {
            "<pre><code>$body</code></pre>\n"
        }
    }

    private fun list(t: Token): String {
        val body = StringBuilder()
        for (item in t.items) body.append("<li>").append(parse(item.tokens!!)).append("</li>\n")
        val tag = if (t.ordered) "ol" else "ul"
        val startAttr = if (t.ordered && t.start != 1) " start=\"${t.start}\"" else ""
        return "<$tag$startAttr>\n$body</$tag>\n"
    }

    private fun checkbox(t: Token): String = "<input " + (if (t.checked) "checked=\"\" " else "") + "disabled=\"\" type=\"checkbox\"> "

    private fun table(t: Token): String {
        var cells = StringBuilder()
        for (c in t.header) cells.append(cell(c))
        val header = "<tr>\n$cells</tr>\n"
        var body = StringBuilder()
        for (row in t.rows) {
            cells = StringBuilder()
            for (c in row) cells.append(cell(c))
            body.append("<tr>\n$cells</tr>\n")
        }
        val bodyText = if (body.isNotEmpty()) "<tbody>$body</tbody>" else ""
        return "<table>\n<thead>\n$header</thead>\n$bodyText</table>\n"
    }

    private fun cell(c: Cell): String {
        val content = parseInline(c.tokens)
        val tag = if (c.header) "th" else "td"
        return (if (c.align != null) "<$tag align=\"${c.align}\">" else "<$tag>") + content + "</$tag>\n"
    }

    private fun link(t: Token): String {
        val text = if (t.autolink) escapeHtml(t.text, true) else parseInline(t.tokens!!)
        val cleaned = cleanUrl(t.href) ?: return text
        var out = "<a href=\"" + escapeHtml(cleaned, t.autolink) + "\""
        if (!t.title.isNullOrEmpty()) out += " title=\"" + escapeHtml(t.title!!) + "\""
        return "$out>$text</a>"
    }

    private fun image(t: Token): String {
        val alt = if (t.tokens != null) parseInline(t.tokens!!, plain = true) else t.text
        val cleaned = cleanUrl(t.href) ?: return escapeHtml(alt)
        var out = "<img src=\"${escapeHtml(cleaned)}\" alt=\"${escapeHtml(alt)}\""
        if (!t.title.isNullOrEmpty()) out += " title=\"${escapeHtml(t.title!!)}\""
        return "$out>"
    }
}
