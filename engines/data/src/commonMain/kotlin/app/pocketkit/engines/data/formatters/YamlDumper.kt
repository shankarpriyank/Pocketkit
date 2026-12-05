package app.pocketkit.engines.data.formatters

import app.pocketkit.engine.JsNumbers

/**
 * The library's `dump(value, { indent, sortKeys, lineWidth, noRefs: true })` for the values JSON and
 * YAML loading produce. It builds the same node tree (with the default YAML 1.1 schema deciding which
 * strings need quotes) and presents it with the same style rules, folding and escapes.
 */
object YamlDumper {

    fun dump(value: JsValue, indent: Int = 2, lineWidth: Int = 80, sortKeys: Boolean = false): String {
        val root = represent(value)
        if (sortKeys) sortMappings(root)
        val presenter = Presenter(indent, lineWidth)
        var out = presenter.present(root, 0, null, block = true, compact = true).text + "\n"
        if (presenter.openEnded) out += "...\n"
        return out
    }

    // ------------------------------------------------------------ nodes

    internal sealed interface Node

    internal class Scalar(val tag: String, val value: String) : Node

    internal class Sequence(val items: List<Node>) : Node

    internal class Mapping(var items: List<Pair<Node, Node>>) : Node

    private fun isInteger(x: Double): Boolean = x.isFinite() && kotlin.math.floor(x) == x

    private fun represent(value: JsValue): Node = when (value) {
        JsNull -> Scalar(TAG_NULL, "null")
        is JsBool -> Scalar(TAG_BOOL, if (value.value) "true" else "false")
        is JsNumber -> {
            val x = value.value
            val isNegativeZero = x == 0.0 && 1.0 / x < 0
            val text = JsNumbers.jsToString(x)
            if (isInteger(x) && !isNegativeZero && 'e' !in text) {
                Scalar(TAG_INT, text)
            } else {
                Scalar(TAG_FLOAT, representFloat(x, isNegativeZero))
            }
        }
        is JsString -> Scalar(TAG_STR, value.value)
        is JsArray -> Sequence(value.items.map(::represent))
        is JsObject -> Mapping(value.entries().map { (k, v) -> Scalar(TAG_STR, k) to represent(v) })
    }

    private fun representFloat(x: Double, isNegativeZero: Boolean): String {
        if (x.isNaN()) return ".nan"
        if (x == Double.POSITIVE_INFINITY) return ".inf"
        if (x == Double.NEGATIVE_INFINITY) return "-.inf"
        if (isNegativeZero) return "-0.0"
        val t = JsNumbers.jsToString(x)
        // /^[-+]?[0-9]+e/ → "1e+21" becomes "1.e+21".
        var i = 0
        if (i < t.length && (t[i] == '-' || t[i] == '+')) i++
        val digitsStart = i
        while (i < t.length && t[i] in '0'..'9') i++
        return if (i > digitsStart && i < t.length && t[i] == 'e') t.replaceFirst("e", ".e") else t
    }

    private fun sortMappings(node: Node) {
        when (node) {
            is Mapping -> {
                node.items = node.items.sortedWith { a, b ->
                    val ka = (a.first as? Scalar)?.value ?: ""
                    val kb = (b.first as? Scalar)?.value ?: ""
                    ka.compareTo(kb).coerceIn(-1, 1)
                }
                for ((k, v) in node.items) {
                    sortMappings(k)
                    sortMappings(v)
                }
            }
            is Sequence -> node.items.forEach(::sortMappings)
            is Scalar -> Unit
        }
    }

    // ------------------------------------------------------------ presenter

    private class Rendered(val text: String, val noBody: Boolean)

    private class ScalarContext(
        val node: Scalar,
        val level: Int,
        val isKey: Boolean,
        val flowOnly: Boolean,
        val shiftOfParent: Int,
        val shiftOfContent: Int,
        val shiftOfFirstLine: Int,
    ) {
        var allowedStylesMask = 0
        var style = STYLE_PLAIN
    }

    private class Presenter(val indent: Int, val lineWidth: Int) {
        var openEnded = false

        private fun newline(level: Int) = "\n" + " ".repeat(indent * level)

        fun present(n: Node, level: Int, parent: Node?, block: Boolean = false, compact: Boolean = false, isKey: Boolean = false, isBlockSeq: Boolean = false): Rendered {
            var c = compact
            val isBlockCollection = block && ((n is Mapping && n.items.isNotEmpty()) || (n is Sequence && n.items.isNotEmpty()))
            var showTag = false
            var a: String = when (n) {
                is Mapping -> if (isBlockCollection) blockMapping(level, n, c) else flowMapping(level, n)
                is Sequence -> if (isBlockCollection) blockSequence(level, n, c) else flowSequence(level, n)
                is Scalar -> {
                    val ctx = ScalarContext(
                        node = n,
                        level = level,
                        isKey = isKey,
                        flowOnly = !block,
                        shiftOfParent = if (level == 0) -1 else indent * (level - 1),
                        shiftOfContent = indent * maxOf(1, level),
                        shiftOfFirstLine = if (level == 0) 0 else indent * level,
                    )
                    var mask = 8
                    if (plainAllowed(ctx)) mask = mask or 2
                    if (singleQuotedAllowed(ctx)) mask = mask or 4
                    if (blockAllowed(ctx)) mask = 16 or mask or 32
                    ctx.allowedStylesMask = mask
                    applyStyleRules(ctx)
                    val text = render(ctx)
                    openEnded = (ctx.style == STYLE_LITERAL || ctx.style == STYLE_FOLDED) && (n.value == "\n" || n.value.endsWith("\n\n"))
                    showTag = (text == "" && ctx.flowOnly && parent is Sequence) || (ctx.style != STYLE_PLAIN && n.tag != TAG_STR)
                    text
                }
            }
            if ((n is Mapping || n is Sequence) && !isBlockCollection) openEnded = false
            if (isBlockCollection && c && level > 0 && indent > 2) a = " ".repeat(indent - 2) + a
            val noBody = a == ""
            var h = a
            if (showTag) {
                val tagText = shortTag((n as Scalar).tag)
                val sep = if (a == "" || a[0] == '\n') "" else " "
                h = tagText + sep + a
            }
            return Rendered(h, noBody)
        }

        /** `ey`: the short form of a tag. Only core tags (plain ASCII words) reach it here, so no URI escaping is needed. */
        private fun shortTag(tag: String): String = when {
            tag.startsWith("!") -> tag
            tag.startsWith("tag:yaml.org,2002:") -> "!!" + tag.substring(18)
            else -> "!<$tag>"
        }

        private fun blockSequence(level: Int, n: Sequence, compact: Boolean): String {
            val sb = StringBuilder()
            for (item in n.items) {
                val o = present(item, level + 1, n, block = true, compact = true, isBlockSeq = true).text
                if (!(compact && sb.isEmpty())) sb.append(newline(level))
                sb.append(if (o == "" || o[0] == '\n') "-" else "- ")
                sb.append(o)
            }
            return sb.toString()
        }

        private fun blockMapping(level: Int, n: Mapping, compact: Boolean): String {
            val sb = StringBuilder()
            for ((key, value) in n.items) {
                val o = StringBuilder()
                if (!(compact && sb.isEmpty())) o.append(newline(level))
                // Keys are always strings here; the library also treats non-empty collection keys as complex.
                val complexKey = (key is Mapping && key.items.isNotEmpty()) || (key is Sequence && key.items.isNotEmpty())
                val u = if (complexKey) {
                    present(key, level + 1, n, block = true, compact = true, isBlockSeq = true)
                } else {
                    present(key, level + 1, n, block = true, compact = true, isKey = true)
                }
                val p = u.text
                val multilineKey = key is Scalar && key.value.indexOf('\n') != -1
                val longKey = p.length > 1024 && codePointCountAtLeast(p, 1025)
                val explicit = complexKey || multilineKey || longKey
                if (explicit) o.append(if (p.isNotEmpty() && p[0] == '\n') "?" else "? ")
                o.append(p)
                if (explicit) o.append(newline(level))
                val g = present(value, level + 1, n, block = true, compact = explicit, isBlockSeq = explicit).text
                o.append(if (g == "" || g[0] == '\n') ":" else ": ")
                o.append(g)
                sb.append(o)
            }
            return sb.toString()
        }

        private fun flowMapping(level: Int, n: Mapping): String {
            val sb = StringBuilder()
            for ((key, value) in n.items) {
                if (sb.isNotEmpty()) sb.append(", ")
                val l = present(key, level, n, isKey = true).text
                val c = present(value, level, n).text
                sb.append(l).append(':').append(if (c == "") "" else " ").append(c)
            }
            return "{$sb}"
        }

        private fun flowSequence(level: Int, n: Sequence): String {
            val sb = StringBuilder()
            for ((i, item) in n.items.withIndex()) {
                if (i > 0) sb.append(", ")
                sb.append(present(item, level, n).text)
            }
            return "[$sb]"
        }

        // -------------------------------------------------------- style decisions

        private fun plainAllowed(ctx: ScalarContext): Boolean {
            val t = ctx.node.value
            if (t != "") {
                val ok = PlainPattern.matches(t, flow = ctx.flowOnly, multiline = !ctx.isKey)
                if (!ok || (ctx.shiftOfFirstLine == 0 && startsWithDocumentMarker(t))) return false
                if (ctx.shiftOfContent == 0) {
                    val nl = t.indexOf('\n')
                    if (nl != -1 && hasDocumentMarkerLine(t.substring(nl + 1))) return false
                }
            }
            val tag = DefaultSchemaResolver.implicitTag(t)
            return tag == ctx.node.tag && (t != "=" || tag != TAG_STR)
        }

        private fun singleQuotedAllowed(ctx: ScalarContext): Boolean {
            val t = ctx.node.value
            val okChars = if (ctx.isKey) allCodePoints(t) { isTu(it) } else allCodePoints(t) { isTu(it) || it == 10 }
            if (!okChars) return false
            for (i in 0 until t.length - 1) {
                val a = t[i]
                val b = t[i + 1]
                if (((a == ' ' || a == '\t') && b == '\n') || (a == '\n' && (b == ' ' || b == '\t'))) return false
            }
            if (!ctx.isKey && ctx.shiftOfContent == 0) {
                val nl = t.indexOf('\n')
                if (nl != -1 && hasDocumentMarkerLine(t.substring(nl + 1))) return false
            }
            return true
        }

        private fun blockAllowed(ctx: ScalarContext): Boolean {
            if (ctx.flowOnly || !allCodePoints(ctx.node.value) { isPrintableNonBreak(it) || it == 10 }) return false
            val t = ctx.shiftOfContent - ctx.shiftOfParent
            val v = ctx.node.value
            val leadingSpaceAfterBreaks = v.trimStart('\n').startsWith(" ")
            return !(t < 1 || (t > 9 && leadingSpaceAfterBreaks) || (ctx.shiftOfContent == 0 && hasDocumentMarkerLine(v)))
        }

        private fun quoteStyleFor(ctx: ScalarContext): Int = if ((4 and ctx.allowedStylesMask) != 0) STYLE_SINGLE else STYLE_DOUBLE

        private fun applyStyleRules(ctx: ScalarContext) {
            val value = ctx.node.value
            // doubleQuoteForInvisibles
            if (ctx.style == STYLE_PLAIN && value.any { it == '\t' || it in '\u007F'..' ' || it == ' ' || it == ' ' || it == '﻿' || it == '￾' || it == '￿' }) {
                ctx.style = STYLE_DOUBLE
            }
            // doubleQuoteWhitespaceOnly
            if (ctx.style == STYLE_PLAIN && value.isNotEmpty() && value.all { it.isJsWhitespace() }) ctx.style = STYLE_DOUBLE
            // tryLongOrMultilineAsBlock
            tryLongOrMultilineAsBlock(ctx)
            // quoteInvalidPlain
            if (ctx.style == STYLE_PLAIN && (2 and ctx.allowedStylesMask) == 0) ctx.style = quoteStyleFor(ctx)
            // fallbackToDoubleQuoted
            if ((ctx.allowedStylesMask and (1 shl ctx.style)) == 0) ctx.style = STYLE_DOUBLE
        }

        private fun tryLongOrMultilineAsBlock(ctx: ScalarContext) {
            if (ctx.style != STYLE_PLAIN || ctx.isKey) return
            val t = ctx.node.value
            val multiline = t.indexOf('\n') != -1
            if ((16 and ctx.allowedStylesMask) == 0) {
                if (multiline) ctx.style = STYLE_DOUBLE
                return
            }
            if (lineWidth == -1) {
                if (multiline) ctx.style = STYLE_LITERAL
                return
            }
            val width = maxOf(minOf(lineWidth, 40), lineWidth - ctx.shiftOfContent)
            var start = 0
            var long = false
            while (start <= t.length) {
                val nl = t.indexOf('\n', start)
                val end = if (nl == -1) t.length else nl
                val line = t.substring(start, end)
                if (line.length > width && (line.isEmpty() || line[0] != ' ') && hasSpaceThenNonBlank(line)) long = true
                if (nl == -1) break
                start = nl + 1
            }
            if (long) ctx.style = STYLE_FOLDED else if (multiline) ctx.style = STYLE_LITERAL
        }

        // -------------------------------------------------------- rendering

        private fun render(ctx: ScalarContext): String = when (ctx.style) {
            STYLE_PLAIN -> indentContinuation(ctx.node.value, ctx.shiftOfContent)
            STYLE_SINGLE -> "'" + indentContinuation(ctx.node.value, ctx.shiftOfContent).replace("'", "''") + "'"
            STYLE_LITERAL -> {
                val v = ctx.node.value
                "|" + blockHeader(v, ctx.shiftOfParent, ctx.shiftOfContent) + dropFinalBreak(indentLines(v, ctx.shiftOfContent))
            }
            STYLE_FOLDED -> {
                val v = ctx.node.value
                val width = if (lineWidth == -1) Int.MAX_VALUE else maxOf(minOf(lineWidth, 40), lineWidth - ctx.shiftOfContent)
                ">" + blockHeader(v, ctx.shiftOfParent, ctx.shiftOfContent) + dropFinalBreak(indentLines(foldText(v, width), ctx.shiftOfContent))
            }
            else -> "\"" + escapeDouble(ctx.node.value) + "\""
        }
    }

    // ------------------------------------------------------------ text helpers

    /** `tM`: a run of n breaks becomes n + 1 breaks, then the content indent. */
    internal fun indentContinuation(e: String, shift: Int): String {
        val first = e.indexOf('\n')
        if (first == -1) return e
        val pad = " ".repeat(shift)
        val sb = StringBuilder(e.substring(0, first))
        var i = first
        while (i < e.length) {
            var breaks = 0
            while (i < e.length && e[i] == '\n') {
                breaks++
                i++
            }
            val start = i
            while (i < e.length && e[i] != '\n') i++
            sb.append("\n".repeat(breaks + 1)).append(pad).append(e, start, i)
        }
        return sb.toString()
    }

    /** `tq`: indents every non-empty line. */
    internal fun indentLines(e: String, shift: Int): String {
        val pad = " ".repeat(shift)
        val sb = StringBuilder()
        var i = 0
        while (i < e.length) {
            val nl = e.indexOf('\n', i)
            val line = if (nl == -1) e.substring(i) else e.substring(i, nl + 1)
            i = if (nl == -1) e.length else nl + 1
            if (line.isNotEmpty() && line != "\n") sb.append(pad)
            sb.append(line)
        }
        return sb.toString()
    }

    /** `tL`: the indentation and chomping indicators, then a break. */
    internal fun blockHeader(e: String, shiftOfParent: Int, shiftOfContent: Int): String {
        val indicator = if (e.trimStart('\n').startsWith(" ")) (shiftOfContent - shiftOfParent).toString() else ""
        val endsWithBreak = e.endsWith("\n")
        val chomp = if (endsWithBreak && (e.length >= 2 && e[e.length - 2] == '\n' || e == "\n")) "+" else if (endsWithBreak) "" else "-"
        return "$indicator$chomp\n"
    }

    internal fun dropFinalBreak(e: String): String = if (e.endsWith("\n")) e.dropLast(1) else e

    private fun isBlank(c: Char?) = c == ' ' || c == '\t'

    /** `/ [^ \t]/.test(s)`. */
    internal fun hasSpaceThenNonBlank(s: String): Boolean {
        for (i in 0 until s.length - 1) if (s[i] == ' ' && !isBlank(s[i + 1])) return true
        return false
    }

    /** `tP`: folds one line at [width], breaking only at single spaces before a non-blank. */
    internal fun foldLine(e: String, width: Int): String {
        if (e == "" || isBlank(e[0])) return e
        var start = 0
        var lastSpace = 0
        val sb = StringBuilder()
        var searchFrom = 0
        while (true) {
            var k = -1
            var j = searchFrom
            while (j < e.length - 1) {
                if (e[j] == ' ' && !isBlank(e[j + 1])) {
                    k = j
                    break
                }
                j++
            }
            if (k == -1) break
            searchFrom = k + 2
            if (k - start > width) {
                val end = if (lastSpace > start) lastSpace else k
                sb.append('\n').append(e, start, end)
                start = end + 1
            }
            lastSpace = k
        }
        sb.append('\n')
        if (e.length - start > width && lastSpace > start) {
            sb.append(e, start, lastSpace).append('\n').append(e, lastSpace + 1, e.length)
        } else {
            sb.append(e, start, e.length)
        }
        return sb.substring(1)
    }

    /** The folded-style transform: folds each line and keeps more-indented lines as they are. */
    internal fun foldText(e: String, width: Int): String {
        var firstBreak = e.indexOf('\n')
        if (firstBreak == -1) firstBreak = e.length
        val sb = StringBuilder(foldLine(e.substring(0, firstBreak), width))
        var prevMoreIndented = e.isNotEmpty() && (e[0] == '\n' || isBlank(e[0]))
        var i = firstBreak
        while (i < e.length) {
            val breaksStart = i
            while (i < e.length && e[i] == '\n') i++
            val breaks = e.substring(breaksStart, i)
            val lineStart = i
            while (i < e.length && e[i] != '\n') i++
            val line = e.substring(lineStart, i)
            val moreIndented = line != "" && isBlank(line[0])
            sb.append(breaks).append(if (prevMoreIndented || moreIndented || line == "") "" else "\n").append(foldLine(line, width))
            prevMoreIndented = moreIndented
        }
        return sb.toString()
    }

    /** `tB` / `tD`: double-quoted escapes. */
    internal fun escapeDouble(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) {
                sb.append(c).append(s[i + 1])
                i += 2
                continue
            }
            val code = c.code
            val needs = c == '"' || c == '\\' || code <= 0x1F || code in 0x7F..0xA0 || c == ' ' || c == ' ' ||
                code in 0xD800..0xDFFF || c == '﻿' || c == '￾' || c == '￿'
            if (!needs) {
                sb.append(c)
            } else {
                sb.append(
                    when (c) {
                        '\u0000' -> "\\0"
                        '\u0007' -> "\\a"
                        '\b' -> "\\b"
                        '\t' -> "\\t"
                        '\n' -> "\\n"
                        '\u000B' -> "\\v"
                        '\u000C' -> "\\f"
                        '\r' -> "\\r"
                        '\u001B' -> "\\e"
                        '"' -> "\\\""
                        '\\' -> "\\\\"
                        '\u0085' -> "\\N"
                        ' ' -> "\\_"
                        ' ' -> "\\L"
                        ' ' -> "\\P"
                        else -> {
                            val hex = code.toString(16).uppercase()
                            if (code <= 0xFF) "\\x" + hex.padStart(2, '0') else "\\u" + hex.padStart(4, '0')
                        }
                    },
                )
            }
            i++
        }
        return sb.toString()
    }

    private fun startsWithDocumentMarker(t: String): Boolean =
        (t.startsWith("---") || t.startsWith("...")) && (t.length == 3 || t[3] == ' ' || t[3] == '\t' || t[3] == '\n' || t[3] == '\r')

    /** `/^(?:---|\.\.\.)(?=$|[ \t\n\r])/m`. */
    private fun hasDocumentMarkerLine(t: String): Boolean {
        var lineStart = 0
        while (true) {
            val rest = t.substring(lineStart)
            if ((rest.startsWith("---") || rest.startsWith("...")) &&
                (rest.length == 3 || rest[3] == ' ' || rest[3] == '\t' || rest[3] == '\n' || rest[3] == '\r' || rest[3] == ' ' || rest[3] == ' ')
            ) return true
            var next = -1
            for (i in lineStart until t.length) {
                val c = t[i]
                if (c == '\n' || c == '\r' || c == ' ' || c == ' ') {
                    next = i + 1
                    break
                }
            }
            if (next == -1) return false
            lineStart = next
        }
    }

    private fun codePointCountAtLeast(s: String, n: Int): Boolean {
        var count = 0
        var i = 0
        while (i < s.length) {
            if (s[i].isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) i += 2 else i++
            count++
            if (count >= n) return true
        }
        return false
    }
}

// ---------------------------------------------------------------- code point classes and the plain pattern

internal inline fun allCodePoints(s: String, predicate: (Int) -> Boolean): Boolean {
    var i = 0
    while (i < s.length) {
        val c = s[i]
        val cp: Int
        if (c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) {
            cp = 0x10000 + ((c.code - 0xD800) shl 10) + (s[i + 1].code - 0xDC00)
            i += 2
        } else {
            cp = c.code
            i++
        }
        if (!predicate(cp)) return false
    }
    return true
}

/** `tl`: printable, not a line break, not a BOM. */
internal fun isPrintableNonBreak(cp: Int): Boolean =
    cp == 0x09 || cp in 0x20..0x7E || cp == 0x85 || cp in 0xA0..0xD7FF || (cp in 0xE000..0xFFFD && cp != 0xFEFF) || cp in 0x10000..0x10FFFF

/** `tu`: what single quotes can hold. */
internal fun isTu(cp: Int): Boolean = cp == 0x09 || cp in 0x20..0xD7FF || cp in 0xE000..0xFFFF || cp in 0x10000..0x10FFFF

/** The presenter's plain-scalar patterns (`t$`, `tF`, `tO`, `tI`), as a scanner over code points. */
internal object PlainPattern {
    private fun isNonSpace(cp: Int) = isPrintableNonBreak(cp) && cp != 0x20 && cp != 0x09
    private fun isFlowIndicator(cp: Int) = cp == ','.code || cp == '['.code || cp == ']'.code || cp == '{'.code || cp == '}'.code
    private fun isIndicator(cp: Int) = cp in INDICATORS
    private val INDICATORS = "-?:,[]{}#&*!|>'\"%@`".map { it.code }.toSet()

    private fun codePoints(s: String): IntArray {
        val out = ArrayList<Int>(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) {
                out.add(0x10000 + ((c.code - 0xD800) shl 10) + (s[i + 1].code - 0xDC00))
                i += 2
            } else {
                out.add(c.code)
                i++
            }
        }
        return out.toIntArray()
    }

    fun matches(s: String, flow: Boolean, multiline: Boolean): Boolean {
        val cps = codePoints(s)
        val n = cps.size
        if (n == 0) return false
        fun safe(cp: Int) = if (flow) isNonSpace(cp) && !isFlowIndicator(cp) else isNonSpace(cp)
        fun isTgStart(j: Int): Boolean {
            val c = cps[j]
            if (c == ':'.code) return j + 1 < n && safe(cps[j + 1])
            return c != '#'.code && safe(c)
        }
        fun afterTg(j: Int): Int {
            var k = j + 1
            while (k < n && cps[k] == '#'.code) k++
            return k
        }
        val c0 = cps[0]
        var i = if (isNonSpace(c0) && !isIndicator(c0)) {
            1
        } else if ((c0 == '?'.code || c0 == ':'.code || c0 == '-'.code) && n > 1 && safe(cps[1])) {
            1
        } else {
            return false
        }
        while (i < n && cps[i] == '#'.code) i++
        while (i < n) {
            var j = i
            while (j < n && (cps[j] == ' '.code || cps[j] == '\t'.code)) j++
            if (j < n && isTgStart(j)) {
                i = afterTg(j)
                continue
            }
            if (multiline && cps[i] == '\n'.code) {
                var k = i
                while (k < n && cps[k] == '\n'.code) k++
                if (k < n && isTgStart(k)) {
                    i = afterTg(k)
                    continue
                }
            }
            return false
        }
        return true
    }
}
