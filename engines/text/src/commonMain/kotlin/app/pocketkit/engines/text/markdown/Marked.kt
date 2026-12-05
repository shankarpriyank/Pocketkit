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

/** `str.replace(regex, "$1")` with the first group's text (empty when it didn't take part). */
private fun Regex.replaceAllWithGroup1(s: String): String = replace(s) { it.g(1) ?: "" }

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

/** marked's `escape(html, encode)`. */
internal fun escapeHtml(e: String, encode: Boolean = false): String {
    val test = if (encode) R.otherEscapeTest else R.otherEscapeTestNoEncode
    if (!test.test(e)) return e
    val re = if (encode) R.otherEscapeReplace else R.otherEscapeReplaceNoEncode
    return re.replace(e) {
        when (it.value) {
            "&" -> "&amp;"
            "<" -> "&lt;"
            ">" -> "&gt;"
            "\"" -> "&quot;"
            else -> "&#39;"
        }
    }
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

internal class Lexer {
    val tokens: MutableList<Token> = mutableListOf()
    private val links = LinkedHashMap<String, LinkDef>()
    private var inlineQueue = mutableListOf<InlineJob>()
    private var inLink = false
    private var inRawBlock = false
    private var linkEmitted = false
    private var top = true

    fun lex(src: String): MutableList<Token> {
        blockTokens(R.otherCarriageReturn.replace(src) { "\n" }, tokens)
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

    private fun appendRaw(last: Token, raw: String) {
        last.raw += (if (last.raw.endsWith("\n")) "" else "\n") + raw
    }

    fun blockTokens(source: String, tokens: MutableList<Token> = mutableListOf(), clipped: Boolean = false): MutableList<Token> {
        var src = source
        var lastParagraphClipped = clipped
        var guard = Int.MAX_VALUE
        while (src.isNotEmpty()) {
            if (src.length < guard) guard = src.length else error("Infinite loop on byte: ${src[0].code}")
            var t: Token?
            t = space(src)
            if (t != null) {
                src = src.substring(t.raw.length)
                val last = tokens.lastOrNull()
                if (t.raw.length == 1 && last != null) last.raw += "\n" else tokens.add(t)
                continue
            }
            t = code(src)
            if (t != null) {
                src = src.substring(t.raw.length)
                val last = tokens.lastOrNull()
                if (last?.type == "paragraph" || last?.type == "text") {
                    appendRaw(last, t.raw)
                    last.text += "\n" + t.text
                    inlineQueue.last().src = last.text
                } else {
                    tokens.add(t)
                }
                continue
            }
            t = fences(src) ?: heading(src) ?: hr(src) ?: blockquote(src) ?: list(src) ?: html(src)
            if (t != null) {
                src = src.substring(t.raw.length)
                tokens.add(t)
                continue
            }
            t = def(src)
            if (t != null) {
                src = src.substring(t.raw.length)
                val last = tokens.lastOrNull()
                if (last?.type == "paragraph" || last?.type == "text") {
                    appendRaw(last, t.raw)
                    last.text += "\n" + t.raw
                    inlineQueue.last().src = last.text
                } else if (!links.containsKey(t.text)) {
                    links[t.text] = LinkDef(t.href, t.title)
                    tokens.add(t)
                }
                continue
            }
            t = table(src) ?: lheading(src)
            if (t != null) {
                src = src.substring(t.raw.length)
                tokens.add(t)
                continue
            }
            val cutSrc = src
            if (top) {
                t = paragraph(cutSrc)
                if (t != null) {
                    val last = tokens.lastOrNull()
                    if (lastParagraphClipped && last?.type == "paragraph") {
                        appendRaw(last, t.raw)
                        last.text += "\n" + t.text
                        inlineQueue.removeAt(inlineQueue.size - 1)
                        inlineQueue.last().src = last.text
                    } else {
                        tokens.add(t)
                    }
                    lastParagraphClipped = cutSrc.length != src.length
                    src = src.substring(t.raw.length)
                    continue
                }
            }
            t = text(src)
            if (t != null) {
                src = src.substring(t.raw.length)
                val last = tokens.lastOrNull()
                if (last?.type == "text") {
                    appendRaw(last, t.raw)
                    last.text += "\n" + t.text
                    inlineQueue.removeAt(inlineQueue.size - 1)
                    inlineQueue.last().src = last.text
                } else {
                    tokens.add(t)
                }
                continue
            }
            if (src.isNotEmpty()) error("Infinite loop on byte: ${src[0].code}")
        }
        top = true
        return tokens
    }

    // -- block tokenizers --

    /** `block.newline` (`^(?:[ \t]*(?:\n|$))+`), scanned by hand. */
    private fun space(src: String): Token? {
        var p = 0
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
        return if (p > 0) Token("space", src.substring(0, p)) else null
    }

    /** `block.code` (indented code), scanned by hand: indented lines, each with the blank lines after it. */
    private fun code(src: String): Token? {
        var p = 0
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
            p = src.indexOf('\n', contentStart).let { if (it < 0) src.length else it }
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
        val raw = trimTrailingBlankLines(src.substring(0, p))
        val text = R.otherCodeRemoveIndent.replace(raw) { "" }
        return Token("code", raw, text)
    }

    private fun fences(src: String): Token? {
        val m = R.blockFences.exec(src) ?: return null
        val raw = m.value
        val text = indentCodeCompensation(raw, m.g(3) ?: "")
        val lang2 = m.g(2)
        return Token("code", raw, text).also {
            it.lang = if (lang2.truthy()) R.inlineAnyPunctuation.replaceAllWithGroup1(JsText.trim(lang2!!)) else lang2
        }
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

    private fun heading(src: String): Token? {
        val m = R.blockHeading.exec(src) ?: return null
        var text = JsText.trim(m.g(2) ?: "")
        if (R.otherEndingHash.test(text)) {
            val trimmed = rtrim(text, '#')
            if (trimmed.isEmpty() || R.otherEndingSpaceTabChar.test(trimmed)) text = JsText.trim(trimmed)
        }
        return Token("heading", rtrim(m.value, '\n'), text, inline(text)).also { it.depth = m.g(1)!!.length }
    }

    private fun hr(src: String): Token? {
        val m = R.blockHr.exec(src) ?: return null
        return Token("hr", rtrim(m.value, '\n'))
    }

    /**
     * `block.blockquote`, scanned by hand: lines starting with `>`, each with the lazy paragraph
     * continuation lines that follow it. Returns the length of the match, or -1.
     */
    private fun blockquoteLength(src: String): Int {
        var p = 0
        var matched = false
        while (p < src.length) {
            var q = p
            while (q < p + 3 && q < src.length && src[q] == ' ') q++
            if (q >= src.length || src[q] != '>') break
            q++
            if (q < src.length && src[q] == ' ') q++
            val lineEnd = src.indexOf('\n', q).let { if (it < 0) src.length else it }
            var end = lineEnd
            if (lineEnd > q) {
                while (end < src.length) {
                    val next = end + 1
                    if (R.partBlockquoteStop.matchAt(src, next) != null) break
                    val nl = src.indexOf('\n', next).let { if (it < 0) src.length else it }
                    if (nl == next) break
                    end = nl
                }
            }
            matched = true
            p = if (end < src.length) end + 1 else end
        }
        return if (matched) p else -1
    }

    private fun blockquote(src: String): Token? {
        val length = blockquoteLength(src)
        if (length < 0) return null
        var lines = rtrim(src.substring(0, length), '\n').split("\n")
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
            val currentText = R.otherBlockquoteSetextReplace2.replace(
                R.otherBlockquoteSetextReplace.replace(currentRaw) { "\n    " + (it.g(1) ?: "") },
            ) { "" }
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
                val newText = oldToken.raw + "\n" + R.otherBlockquoteSetextReplace2.replace(lines.joinToString("\n")) { "" }
                val newToken = blockquote(newText)!!
                tokens[tokens.size - 1] = newToken
                val rest = Regex("^\\n").replaceFirst(jsSubstring(newText, newToken.raw.length), "")
                val restLines = if (rest.isNotEmpty()) rest.split("\n").size else 0
                val consumed = if (restLines != 0) lines.subList(0, maxOf(0, lines.size - restLines)) else lines
                if (consumed.isNotEmpty()) raw = "$raw\n${consumed.joinToString("\n")}"
                text = jsSubstring(text, 0, text.length - oldToken.text.length) + newToken.text
                break
            }
            if (lastToken?.type == "list") {
                val oldToken = lastToken
                val newText = oldToken.raw + "\n" + lines.joinToString("\n")
                val newToken = list(newText)!!
                tokens[tokens.size - 1] = newToken
                raw = jsSubstring(raw, 0, raw.length - oldToken.raw.length) + newToken.raw
                text = jsSubstring(text, 0, text.length - oldToken.raw.length) + newToken.raw
                lines = jsSubstring(newText, tokens.last().raw.length).split("\n")
                continue
            }
        }
        return Token("blockquote", raw, text, tokens)
    }

    private fun list(source: String): Token? {
        var src = source
        var cap = R.blockList.exec(src) ?: return null
        var bull = JsText.trim(cap.g(1)!!)
        val isOrdered = bull.length > 1
        val list = Token("list", "").also {
            it.ordered = isOrdered
            it.start = if (isOrdered) jsNumber(bull.substring(0, bull.length - 1)) else null
            it.loose = false
        }
        bull = if (isOrdered) "[0-9]{1,9}\\" + bull.last() else "\\" + bull
        val itemRegex = Regex("^( {0,3}$bull)((?:[\t ][^\\n]*)?(?:\\n|(?![\\s\\S])))")
        var endsWithBlankLine = false
        while (src.isNotEmpty()) {
            var endEarly = false
            var raw: String
            var itemContents = ""
            cap = itemRegex.find(src) ?: break
            if (R.blockHr.test(src)) break
            raw = cap.value
            src = src.substring(raw.length)
            val line0 = firstLine(cap.g(2)!!)
            val indentCol = cap.g(1)!!.length
            var line = R.otherLeadingSpaceTab.replaceFirstFn(line0) { expandTabs(it.value, indentCol) }
            var nextLine = firstLine(src)
            var blankLine = JsText.trim(line).isEmpty()
            var indent: Int
            if (blankLine) {
                indent = indentCol + 1
            } else {
                indent = R.otherNonSpaceChar.search(line)
                indent = if (indent > 4) 1 else indent
                itemContents = line.substring(indent)
                indent += indentCol
            }
            if (blankLine && R.otherBlankLine.test(nextLine)) {
                raw += nextLine + "\n"
                src = jsSubstring(src, nextLine.length + 1)
                endEarly = true
            }
            if (!endEarly) {
                val nextBullet = Regex("^ {0,${minOf(3, indent - 1).coerceAtLeast(0)}}(?:[*+-]|[0-9]{1,9}[.)])((?:[ \t][^\\n]*)?(?:\\n|(?![\\s\\S])))")
                val hrRegex = Regex("^ {0,${minOf(3, indent - 1).coerceAtLeast(0)}}((?:-[ \t]*){3,}|(?:_[ \t]*){3,}|(?:\\*[ \t]*){3,})(?:\\n+|(?![\\s\\S]))")
                val fencesBegin = Regex("^ {0,${minOf(3, indent - 1).coerceAtLeast(0)}}(?:```|~~~)")
                val headingBegin = Regex("^ {0,${minOf(3, indent - 1).coerceAtLeast(0)}}#")
                val htmlBegin = Regex(
                    "^ {0,${minOf(3, indent - 1).coerceAtLeast(0)}}(?:</?(?:$BLOCK_TAGS)(?: +|(?![\\s\\S])|/?>)|<(?:script|pre|style|textarea|!--))",
                    RegexOption.IGNORE_CASE,
                )
                val blockquoteBegin = Regex("^ {0,${minOf(3, indent - 1).coerceAtLeast(0)}}>")
                while (src.isNotEmpty()) {
                    val rawLine = firstLine(src)
                    nextLine = rawLine
                    val nextLineWithoutTabs = R.otherLeadingSpaceTab.replaceFirstFn(nextLine) { m -> m.value.replace("\t", "    ") }
                    if (fencesBegin.test(nextLine) || headingBegin.test(nextLine) || htmlBegin.test(nextLine) ||
                        blockquoteBegin.test(nextLine) || nextBullet.test(nextLine) || hrRegex.test(nextLine)
                    ) break
                    if (R.otherNonSpaceChar.search(nextLineWithoutTabs) >= indent || JsText.trim(nextLine).isEmpty()) {
                        itemContents += "\n" + nextLineWithoutTabs.substring(minOf(indent, nextLineWithoutTabs.length))
                    } else {
                        if (blankLine) break
                        if (R.otherNonSpaceChar.search(line.replace("\t", "    ")) >= 4) break
                        if (fencesBegin.test(line)) break
                        if (headingBegin.test(line)) break
                        if (hrRegex.test(line)) break
                        itemContents += "\n" + nextLine
                    }
                    blankLine = JsText.trim(nextLine).isEmpty()
                    raw += rawLine + "\n"
                    src = jsSubstring(src, rawLine.length + 1)
                    line = nextLineWithoutTabs.substring(minOf(indent, nextLineWithoutTabs.length))
                }
            }
            if (!list.loose) {
                if (endsWithBlankLine) list.loose = true else if (R.otherDoubleBlankLine.test(raw)) endsWithBlankLine = true
            }
            list.items.add(Token("list_item", raw, itemContents, mutableListOf()).also { it.task = R.otherListIsTask.test(itemContents) })
            list.raw += raw
        }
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

    private fun html(src: String): Token? {
        val m = R.blockHtml.exec(src) ?: return null
        val raw = trimTrailingBlankLines(m.value)
        return Token("html", raw, raw)
    }

    private fun def(src: String): Token? {
        val m = R.blockDef.exec(src) ?: return null
        val tag = R.otherMultipleSpaceGlobal.replace(normalizeLabel(m.g(1)!!)) { " " }
        val href = if (m.g(2).truthy()) R.inlineAnyPunctuation.replaceAllWithGroup1(R.otherHrefBrackets.replaceFirstWithGroup1(m.g(2)!!)) else ""
        val t3 = m.g(3)
        val title = if (t3.truthy()) R.inlineAnyPunctuation.replaceAllWithGroup1(t3!!.substring(1, t3.length - 1)) else t3
        return Token("def", rtrim(m.value, '\n'), tag).also {
            it.href = href
            it.title = title
        }
    }

    /** `block.table`: the header and delimiter rows by regex, the body rows scanned by hand. */
    private fun table(src: String): Token? {
        val head = R.partTableHead.matchAt(src, 0) ?: return null
        var end = head.range.last + 1
        var rowsText: String? = null
        if (end < src.length && src[end] == '\n') {
            val rowsStart = end + 1
            var p = rowsStart
            while (p < src.length) {
                if (R.partTableRowStop.matchAt(src, p) != null) break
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
        val aligns = R.otherTableAlignChars.replace(g2) { "" }.split("|")
        val rows = if (rowsText != null && JsText.trim(rowsText).isNotEmpty()) R.otherTableRowBlankLine.replaceFirst(rowsText, "").split("\n") else emptyList()
        val item = Token("table", rtrim(src.substring(0, end), '\n'))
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
    private fun lheading(src: String): Token? {
        if (R.partLheadingStart.matchAt(src, 0) != null) return null
        var i = 0
        while (i < src.length) {
            val c = src[i]
            if (c == '\n') {
                if (i >= 1) {
                    val u = R.partLheadingUnderline.matchAt(src, i)
                    if (u != null) {
                        val text = JsText.trim(src.substring(0, i))
                        val raw = rtrim(src.substring(0, u.range.last + 1), '\n')
                        return Token("heading", raw, text, inline(text)).also { it.depth = if (u.g(1)!![0] == '=') 1 else 2 }
                    }
                }
                if (R.partLheadingStop.matchAt(src, i + 1) != null) return null
            } else if (c == '\r' || c == '\u2028' || c == '\u2029') {
                return null
            }
            i++
        }
        return null
    }

    /** `block.paragraph`, scanned by hand: the first line, then each next line unless a block starts there. */
    private fun paragraph(src: String): Token? {
        var end = src.indexOf('\n').let { if (it < 0) src.length else it }
        if (end == 0) return null
        while (end < src.length) {
            val next = end + 1
            if (R.partParagraphStop.matchAt(src, next) != null) break
            val lineEnd = src.indexOf('\n', next).let { if (it < 0) src.length else it }
            if (lineEnd == next) break
            end = lineEnd
        }
        val text = src.substring(0, end)
        return Token("paragraph", text, text, inline(text))
    }

    private fun text(src: String): Token? {
        val m = R.blockText.exec(src) ?: return null
        return Token("text", m.value, m.value, inline(m.value))
    }

    // -- inline --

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

    fun inlineTokens(source: String, tokens: MutableList<Token> = mutableListOf()): MutableList<Token> {
        var src = source
        var masked = src
        if (src.contains('[')) masked = R.inlineReflinkSearch.replace(masked) { maskReflinks(it.value) }
        masked = R.inlineAnyPunctuation.replace(masked) { "+".repeat(it.value.length) }
        masked = R.inlineBlockSkip.replace(masked) { m ->
            val r = m.g(2)
            val n = if (r.truthy()) r!!.length else 0
            m.value.substring(0, n) + "[" + "a".repeat(m.value.length - n - 2) + "]"
        }
        var keepPrevChar = false
        var prevChar = ""
        var guard = Int.MAX_VALUE
        while (src.isNotEmpty()) {
            if (src.length < guard) guard = src.length else error("Infinite loop on byte: ${src[0].code}")
            if (!keepPrevChar) prevChar = ""
            keepPrevChar = false
            var t: Token? = escape(src) ?: tag(src) ?: link(src)
            if (t != null) {
                src = src.substring(t.raw.length)
                tokens.add(t)
                continue
            }
            t = reflink(src)
            if (t != null) {
                src = src.substring(t.raw.length)
                val last = tokens.lastOrNull()
                if (t.type == "text" && last?.type == "text") {
                    last.raw += t.raw
                    last.text += t.text
                } else {
                    tokens.add(t)
                }
                continue
            }
            t = emStrong(src, masked, prevChar) ?: codespan(src) ?: br(src) ?: del(src, masked, prevChar) ?: autolink(src) ?: (if (!inLink) url(src) else null)
            if (t != null) {
                src = src.substring(t.raw.length)
                tokens.add(t)
                continue
            }
            t = inlineText(src)
            if (t != null) {
                src = src.substring(t.raw.length)
                if (!t.raw.endsWith("_")) prevChar = t.raw.substring(t.raw.length - 1)
                keepPrevChar = true
                val last = tokens.lastOrNull()
                if (last?.type == "text") {
                    last.raw += t.raw
                    last.text += t.text
                } else {
                    tokens.add(t)
                }
                continue
            }
            if (src.isNotEmpty()) error("Infinite loop on byte: ${src[0].code}")
        }
        return tokens
    }

    private fun escape(src: String): Token? {
        val m = R.inlineEscape.exec(src) ?: return null
        return Token("escape", m.value, m.g(1)!!)
    }

    private fun tag(src: String): Token? {
        val m = R.inlineTag.exec(src) ?: return null
        val raw = m.value
        if (!inLink && R.otherStartATag.test(raw)) inLink = true else if (inLink && R.otherEndATag.test(raw)) inLink = false
        if (!inRawBlock && R.otherStartPreScriptTag.test(raw)) inRawBlock = true else if (inRawBlock && R.otherEndPreScriptTag.test(raw)) inRawBlock = false
        return Token("html", raw, raw)
    }

    /** Is there raw HTML or an autolink inside the link text that runs past it? */
    private fun htmlInLinkText(src: String, text: String, offset: Int): Boolean {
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
            val rest = src.substring(minOf(src.length, offset + s))
            val l = R.inlineTag.exec(rest) ?: R.inlineAutolink.exec(rest)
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

    private fun link(src: String): Token? {
        val m = R.inlineLink.exec(src) ?: return null
        val cap = arrayOf(m.value, m.g(1) ?: "", m.g(2) ?: "", m.g(3))
        val offset = if (cap[0]!![0] == '!') 2 else 1
        if (htmlInLinkText(src, cap[1]!!, offset)) return null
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
            if (href.isNotEmpty()) R.inlineAnyPunctuation.replaceAllWithGroup1(href) else href,
            if (title.isNotEmpty()) R.inlineAnyPunctuation.replaceAllWithGroup1(title) else title,
            cap[0]!!,
        )
    }

    private fun outputLink(cap: Array<String?>, href: String, title: String?, raw: String): Token? {
        val text = R.otherOutputLinkReplace.replaceAllWithGroup1(cap[1]!!)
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

    private fun reflink(src: String): Token? {
        val m = R.inlineReflink.exec(src) ?: R.inlineNolink.exec(src) ?: return null
        val offset = if (m.value[0] == '!') 2 else 1
        if (htmlInLinkText(src, m.g(1) ?: "", offset)) return null
        val key = normalizeLabel(R.otherMultipleSpaceGlobal.replace(if (m.g(2).truthy()) m.g(2)!! else m.g(1) ?: "") { " " })
        val def = links[key]
        if (def == null) {
            val c = m.value.substring(0, 1)
            return Token("text", c, c)
        }
        return outputLink(arrayOf(m.value, m.g(1) ?: "", m.g(2), null), def.href, def.title, m.value)
    }

    private fun emStrong(src: String, maskedSrc: String, prevChar: String): Token? {
        val match = R.inlineEmStrongLDelim.exec(src) ?: return null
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
        val masked = jsSlice(maskedSrc, -1 * src.length + lLength)
        var pos = 0
        while (true) {
            val m = endReg.find(masked, pos) ?: break
            pos = m.range.last + 1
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
            val raw = jsSlice(src, 0, lLength + m.range.first + firstLen + rLength)
            if (minOf(lLength, rLength) % 2 != 0) {
                val text = jsSlice(raw, 1, -1)
                return Token("em", raw, text, inlineTokens(text))
            }
            val text = jsSlice(raw, 2, -2)
            return Token("strong", raw, text, inlineTokens(text))
        }
        return null
    }

    private fun codespan(src: String): Token? {
        val m = R.inlineCode.exec(src) ?: return null
        var text = m.g(2)!!.replace("\n", " ")
        val hasNonSpace = R.otherNonSpaceChar.test(text)
        val hasSpaceAtEnds = R.otherStartingSpaceChar.test(text) && R.otherEndingSpaceChar.test(text)
        if (hasNonSpace && hasSpaceAtEnds) text = text.substring(1, text.length - 1)
        return Token("codespan", m.value, text)
    }

    private fun br(src: String): Token? {
        val m = R.inlineBr.exec(src) ?: return null
        return Token("br", m.value)
    }

    private fun del(src: String, maskedSrc: String, prevChar: String): Token? {
        val match = R.inlineDelLDelim.exec(src) ?: return null
        if (match.g(1).truthy() && prevChar.isNotEmpty() && R.inlinePunctuation.exec(prevChar) == null) return null
        val lLength = cpCount(match.value) - 1
        var delimTotal = lLength
        val masked = jsSlice(maskedSrc, -1 * src.length + lLength)
        var pos = 0
        while (true) {
            val m = R.inlineDelRDelim.find(masked, pos) ?: break
            pos = m.range.last + 1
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
            val raw = jsSlice(src, 0, lLength + m.range.first + firstLen + rLength)
            val text = jsSlice(raw, lLength, -lLength)
            return Token("del", raw, text, inlineTokens(text))
        }
        return null
    }

    private fun autolink(src: String): Token? {
        val m = R.inlineAutolink.exec(src) ?: return null
        val text = m.g(1)!!
        val href = if (m.g(2) == "@") "mailto:$text" else text
        return Token("link", m.value, text, mutableListOf(Token("text", text, text))).also {
            it.href = href
            it.autolink = true
        }
    }

    private fun url(src: String): Token? {
        val m = R.inlineUrl.exec(src) ?: return null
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

    private fun inlineText(src: String): Token? {
        val m = R.inlineText.exec(src) ?: return null
        val raw = m.value
        val text = if (inRawBlock) raw else R.otherNumericCharacterReference.replace(raw) { r ->
            val dec = r.g(1)
            val n = if (dec == null) r.g(2)!!.toLong(16) else dec.toLong()
            if (n == 0L || n > 1114111L || n in 55296L..57343L) "�" else StringBuilder().appendCodePoint(n.toInt()).toString()
        }
        return Token("text", raw, text).also { it.escaped = inRawBlock }
    }

    companion object {
        const val BLOCK_TAGS =
            "address|article|aside|base|basefont|blockquote|body|caption|center|col|colgroup|dd|details|dialog|dir|div|dl|dt|fieldset|" +
                "figcaption|figure|footer|form|frame|frameset|h[1-6]|head|header|hr|html|iframe|legend|li|link|main|menu|menuitem|meta|nav|" +
                "noframes|ol|optgroup|option|p|param|search|section|summary|table|tbody|td|tfoot|th|thead|title|tr|track|ul"

        /** JS `+str` for the ordered-list start (digits only here). */
        private fun jsNumber(s: String): Int = s.toLongOrNull()?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt() ?: 0
    }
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
