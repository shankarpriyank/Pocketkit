package app.pocketkit.engines.data.formatters

import app.pocketkit.engine.ChoiceItem
import app.pocketkit.engine.Chip
import app.pocketkit.engine.Condition
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.Summary
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.Tone
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolSpec
import app.pocketkit.engine.fail

/** A well-formedness problem with the site's wording; line and column are 1-based. */
data class XmlProblem(val message: String, val line: Int, val column: Int)

data class XmlStats(val elements: Int, val attributes: Int, val depth: Int)

/**
 * The site's own XML checker and formatter (no library): a tokenizer for tags, text, comments,
 * CDATA, processing instructions and declarations, a tag-matching check, and simple printers.
 */
object XmlFormatter {

    sealed interface Token {
        val raw: String
        val pos: Int
    }

    data class Text(override val raw: String, override val pos: Int) : Token
    data class Other(override val raw: String, override val pos: Int) : Token
    data class Open(val name: String, override val raw: String, val selfClose: Boolean, override val pos: Int) : Token
    data class Close(val name: String, override val raw: String, override val pos: Int) : Token

    private class TokenizeFailure(val problem: XmlProblem) : Exception(problem.message)

    private fun problem(text: String, message: String, offset: Int): XmlProblem {
        val (line, column) = lineAndColumn(text, offset)
        return XmlProblem(message, line, column)
    }

    private fun isNameStart(c: Char) = c in 'A'..'Z' || c in 'a'..'z' || c == '_'
    private fun isNameChar(c: Char) = isNameStart(c) || c in '0'..'9' || c == '.' || c == ':' || c == '-'

    /** `/^[A-Za-z_][\w.:-]*$/`. */
    private fun isName(s: String) = s.isNotEmpty() && isNameStart(s[0]) && s.all(::isNameChar)

    /** Length of the name at the start of [s] after `<`, or 0. */
    private fun nameLength(s: String, from: Int): Int {
        if (from >= s.length || !isNameStart(s[from])) return 0
        var i = from + 1
        while (i < s.length && isNameChar(s[i])) i++
        return i - from
    }

    /** `str.replace(/\s+/g, " ")` with JavaScript's whitespace set. */
    internal fun collapseWhitespace(s: String): String {
        val sb = StringBuilder()
        var inSpace = false
        for (c in s) {
            if (c.isJsWhitespace()) {
                if (!inSpace) sb.append(' ')
                inSpace = true
            } else {
                sb.append(c)
                inSpace = false
            }
        }
        return sb.toString()
    }

    private fun skipWs(s: String, from: Int): Int {
        var i = from
        while (i < s.length && s[i].isJsWhitespace()) i++
        return i
    }

    /**
     * One step of `/\s+([A-Za-z_][\w.:-]*)\s*=\s*("[^"]*"|'[^']*')|\s*$/y` at [from]:
     * returns (attribute name or null, end) or null when nothing matches.
     */
    private fun matchAttribute(s: String, from: Int): Pair<String?, Int>? {
        val afterWs = skipWs(s, from)
        if (afterWs > from) {
            val nameLen = nameLength(s, afterWs)
            if (nameLen > 0) {
                var j = skipWs(s, afterWs + nameLen)
                if (j < s.length && s[j] == '=') {
                    j = skipWs(s, j + 1)
                    if (j < s.length && (s[j] == '"' || s[j] == '\'')) {
                        val close = s.indexOf(s[j], j + 1)
                        if (close >= 0) return s.substring(afterWs, afterWs + nameLen) to close + 1
                    }
                }
            }
        }
        return if (afterWs == s.length) null to afterWs else null
    }

    private fun tokenizeOrThrow(e: String): List<Token> {
        val tokens = ArrayList<Token>()
        var n = 0
        fun fail(message: String, at: Int): Nothing = throw TokenizeFailure(problem(e, message, at))
        while (n < e.length) {
            var r: Int
            if (e[n] != '<') {
                val next = e.indexOf('<', n)
                r = if (next < 0) e.length else next
                tokens.add(Text(e.substring(n, r), n))
                n = r
                continue
            }
            if (e.startsWith("<!--", n)) {
                r = e.indexOf("-->", n + 4)
                if (r < 0) fail("Comment is never closed (missing -->)", n)
                r += 3
                tokens.add(Other(e.substring(n, r), n))
            } else if (e.startsWith("<![CDATA[", n)) {
                r = e.indexOf("]]>", n)
                if (r < 0) fail("CDATA section is never closed (missing ]]>)", n)
                r += 3
                tokens.add(Other(e.substring(n, r), n))
            } else if (e.startsWith("<?", n)) {
                r = e.indexOf("?>", n)
                if (r < 0) fail("Processing instruction is never closed (missing ?>)", n)
                r += 2
                tokens.add(Other(e.substring(n, r), n))
            } else if (e.startsWith("<!", n)) {
                var depth = 0
                r = n + 2
                while (r < e.length) {
                    val c = e[r]
                    if (c == '[') depth++ else if (c == ']') depth-- else if (c == '>' && depth <= 0) break
                    r++
                }
                if (r >= e.length) fail("Declaration is never closed", n)
                r++
                tokens.add(Other(e.substring(n, r), n))
            } else {
                var quote: Char? = null
                r = n + 1
                while (r < e.length) {
                    val c = e[r]
                    if (quote != null) {
                        if (c == quote) quote = null
                    } else if (c == '"' || c == '\'') {
                        quote = c
                    } else if (c == '>') {
                        break
                    } else if (c == '<') {
                        fail("Unexpected “<” inside a tag", r)
                    }
                    r++
                }
                if (r >= e.length) fail("Tag is never closed (missing >)", n)
                val raw = e.substring(n, r + 1)
                r++
                if (raw.length > 1 && raw[1] == '/') {
                    val name = raw.substring(2, raw.length - 1).jsTrim()
                    if (!isName(name)) fail("Invalid closing tag “$raw”", n)
                    tokens.add(Close(name, raw, n))
                } else {
                    val nameLen = nameLength(raw, 1)
                    if (nameLen == 0) fail("Invalid tag “${raw.take(30)}”", n)
                    val name = raw.substring(1, 1 + nameLen)
                    val selfClose = raw.endsWith("/>")
                    val attrEnd = raw.length - if (selfClose) 2 else 1
                    val attrs = if (attrEnd > 1 + nameLen) raw.substring(1 + nameLen, attrEnd) else ""
                    var s = 0
                    val seen = HashSet<String>()
                    while (s < attrs.length) {
                        val m = matchAttribute(attrs, s)
                        if (m == null || m.second == s) {
                            if (attrs.substring(s).all { it.isJsWhitespace() }) break
                            fail("Malformed attribute in <$name>", n + 1 + nameLen + s)
                        }
                        val attrName = m.first
                        if (attrName != null) {
                            if (!seen.add(attrName)) fail("Duplicate attribute “$attrName” in <$name>", n)
                        }
                        s = m.second
                    }
                    tokens.add(Open(name, raw, selfClose, n))
                }
            }
            n = r
        }
        return tokens
    }

    /** The tokenizer, or the first problem it meets. */
    fun tokenize(text: String): Pair<List<Token>?, XmlProblem?> = try {
        tokenizeOrThrow(text) to null
    } catch (f: TokenizeFailure) {
        null to f.problem
    }

    /** The site's well-formedness check; null when the document is fine. */
    fun check(text: String): XmlProblem? {
        val (tokens, problem) = tokenize(text)
        if (tokens == null) return problem
        val open = ArrayList<Open>()
        var roots = 0
        for (t in tokens) {
            when {
                t is Open && !t.selfClose -> {
                    if (open.isEmpty()) roots++
                    open.add(t)
                }
                t is Open -> if (open.isEmpty()) roots++
                t is Close -> {
                    val top = open.removeLastOrNull() ?: return problem(text, "Closing tag </${t.name}> has no matching opening tag", t.pos)
                    if (top.name != t.name) return problem(text, "Expected </${top.name}> but found </${t.name}>", t.pos)
                }
                t is Text && open.isEmpty() && t.raw.jsTrim().isNotEmpty() -> return problem(text, "Text outside the root element", t.pos)
            }
        }
        if (open.isNotEmpty()) {
            val last = open.last()
            return problem(text, "<${last.name}> is never closed", last.pos)
        }
        return when {
            roots == 0 -> XmlProblem("No root element found", 1, 1)
            roots > 1 -> XmlProblem("XML documents must have exactly one root element", 1, 1)
            else -> null
        }
    }

    /** Minify: drops comments, collapses whitespace, trims text. Call [check] first. */
    fun minify(text: String): String = tokenize(text).first!!
        .filter { !(it is Other && it.raw.startsWith("<!--")) }
        .joinToString("") {
            if (it is Text) {
                val trimmed = it.raw.jsTrim()
                if (trimmed.isNotEmpty()) collapseWhitespace(it.raw).jsTrim() else ""
            } else {
                collapseWhitespace(it.raw)
            }
        }

    /** `raw.replace(/\s+/g, " ").replace(/\s+(\/?>)$/, "$1")`. */
    private fun tidyOpenTag(raw: String): String {
        val collapsed = collapseWhitespace(raw)
        val tail = if (collapsed.endsWith("/>")) 2 else if (collapsed.endsWith(">")) 1 else return collapsed
        val beforeTail = collapsed.length - tail
        return if (beforeTail > 0 && collapsed[beforeTail - 1] == ' ') collapsed.substring(0, beforeTail - 1) + collapsed.substring(beforeTail) else collapsed
    }

    /** Pretty-print with [unit] per level. Call [check] first. */
    fun format(text: String, unit: String): String {
        val tokens = tokenize(text).first!!
        val out = ArrayList<String>()
        var level = 0
        var i = 0
        while (i < tokens.size) {
            val t = tokens[i]
            val pad = unit.repeat(level)
            when (t) {
                is Text -> {
                    val trimmed = t.raw.jsTrim()
                    if (trimmed.isNotEmpty()) out.add(pad + collapseWhitespace(trimmed))
                }
                is Other -> out.add(pad + t.raw.jsTrim())
                is Open -> {
                    val next = tokens.getOrNull(i + 1)
                    val after = tokens.getOrNull(i + 2)
                    if (!t.selfClose && next is Text && after is Close && after.name == t.name && !next.raw.contains('\n')) {
                        out.add(pad + t.raw + next.raw.jsTrim() + after.raw)
                        i += 2
                    } else if (!t.selfClose && next is Close && next.name == t.name) {
                        out.add(pad + t.raw + next.raw)
                        i += 1
                    } else {
                        out.add(pad + tidyOpenTag(t.raw))
                        if (!t.selfClose) level++
                    }
                }
                is Close -> {
                    level = maxOf(0, level - 1)
                    out.add(unit.repeat(level) + t.raw)
                }
            }
            i++
        }
        return out.joinToString("\n")
    }

    /** Counts `/\s[\w.:-]+\s*=/g` matches in a tag. */
    private fun countAttributes(raw: String): Int {
        var count = 0
        var k = 0
        while (k < raw.length) {
            if (raw[k].isJsWhitespace()) {
                var j = k + 1
                val nameStart = j
                while (j < raw.length && (raw[j].isLetterOrDigitAscii() || raw[j] == '_' || raw[j] == '.' || raw[j] == ':' || raw[j] == '-')) j++
                if (j > nameStart) {
                    j = skipWs(raw, j)
                    if (j < raw.length && raw[j] == '=') {
                        count++
                        k = j + 1
                        continue
                    }
                }
            }
            k++
        }
        return count
    }

    private fun Char.isLetterOrDigitAscii() = this in 'A'..'Z' || this in 'a'..'z' || this in '0'..'9'

    fun stats(text: String): XmlStats {
        val tokens = tokenize(text).first ?: return XmlStats(0, 0, 0)
        var elements = 0
        var attributes = 0
        var level = 0
        var depth = 0
        for (t in tokens) {
            if (t is Open) {
                elements++
                attributes += countAttributes(t.raw)
                if (!t.selfClose) depth = maxOf(depth, ++level)
            } else if (t is Close) {
                level--
            }
        }
        return XmlStats(elements, attributes, depth)
    }
}

/** XML Formatter (`mode: format`, `minify`) and XML Validator (`mode: validate`). */
class XmlFormatterEngine : ToolEngine {
    override val implId: String = "xml-formatter"

    override fun spec(preset: Preset): ToolSpec = ToolSpec(
        implId = implId,
        input = InputSpec.Text(
            placeholder = "Paste XML here, or open an .xml file",
            acceptsFiles = listOf("application/xml", "text/xml", ".xml", ".svg", ".rss", ".xsd", ".xsl", ".plist", "text/plain"),
            mono = true,
        ),
        options = listOf(
            OptionSpec.Choice(
                key = "mode",
                label = "Mode",
                choices = listOf(ChoiceItem("format", "Format"), ChoiceItem("minify", "Minify"), ChoiceItem("validate", "Validate")),
                default = "format",
            ),
            OptionSpec.Choice(
                key = "indent",
                label = "Indent",
                choices = listOf(ChoiceItem("2", "2 spaces"), ChoiceItem("4", "4 spaces"), ChoiceItem("tab", "Tab")),
                default = "2",
                visibleWhen = Condition("mode", setOf("format")),
            ),
        ),
        layout = ToolLayout.Code,
        runMode = RunMode.Live,
        note = "Checks well-formedness (matching tags, quoted attributes, one root). DTD/XSD schema validation isn’t performed.",
    )

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val text = (input as? ToolInput.Text)?.value ?: ""
        if (text.jsTrim().isEmpty()) return ToolResult.Text("", TextFormat.Xml, summary = Summary(detail = "Paste XML"))
        XmlFormatter.check(text)?.let { fail(ToolError.InvalidInput(it.message, it.line, it.column)) }
        val stats = XmlFormatter.stats(text)
        val summary = Summary(chips = listOf(Chip("Well-formed · ${stats.elements} elements · depth ${stats.depth}", Tone.Success)))
        return when (options.string("mode", "format")) {
            "minify" -> ToolResult.Text(XmlFormatter.minify(text), TextFormat.Xml, summary, fileName = "formatted.xml", mimeType = "application/xml")
            "validate" -> ToolResult.Text("✓ Well-formed XML", TextFormat.Plain, summary)
            else -> {
                val unit = when (val indent = options.string("indent", "2")) {
                    "tab" -> "\t"
                    else -> " ".repeat(indent.toIntOrNull() ?: 2)
                }
                ToolResult.Text(XmlFormatter.format(text, unit), TextFormat.Xml, summary, fileName = "formatted.xml", mimeType = "application/xml")
            }
        }
    }
}
