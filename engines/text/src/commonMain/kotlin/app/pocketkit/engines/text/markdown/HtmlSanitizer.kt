package app.pocketkit.engines.text.markdown

import app.pocketkit.engines.text.unicode.appendCodePoint

/**
 * The site's `sanitizeMarkdownHtml`: task-list checkboxes become ☑/☐, then DOMPurify (default
 * allowlists, plus the site's forbidden tags, URI rule and link/image hook) and the browser's
 * `innerHTML` serialisation. The site runs this on a real DOM; here a small HTML parser builds the
 * tree. It follows the HTML parsing rules for everything marked produces and for common inline and
 * block HTML, but not every error-recovery rule of a browser (foster parenting, the adoption agency).
 */
internal object HtmlSanitizer {
    private val checkbox = Regex("<input disabled=\"\" type=\"checkbox\"[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]*/?>")
    private val checkedBox = Regex("<input checked=\"\" disabled=\"\" type=\"checkbox\"[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]*/?>")
    private val forbidTags = setOf("style", "iframe", "form", "input", "button", "textarea", "select", "object", "embed")
    private val allowedUri = Regex("^(?:(?:https?|mailto|tel):|#|/|\\.|[^a-z]|[a-z+.-]+(?:[^a-z+.\\-:]|(?![\\s\\S])))", RegexOption.IGNORE_CASE)
    private val attrWhitespace = Regex("[\\u0000-\\u0020\\u00A0\\u1680\\u180E\\u2000-\\u2029\\u205F\\u3000]")
    private val dataAttr = Regex("^data-[\\-A-Za-z0-9_.\\u00B7-\\uFFFF]+$")
    private val ariaAttr = Regex("^aria-[\\-A-Za-z0-9_]+$")
    private val unsafeAttrValue = Regex("((--!?|])>)|</(style|title)", RegexOption.IGNORE_CASE)
    private val scriptishHref = Regex("^[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]*(javascript|vbscript|data):", RegexOption.IGNORE_CASE)
    private val localImage = Regex("^[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]*(data:image/|blob:)", RegexOption.IGNORE_CASE)
    private val remoteImage = Regex("^[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]*(https?:|//)", RegexOption.IGNORE_CASE)

    fun sanitize(html: String, allowRemoteImages: Boolean = false): String {
        // Two passes with plain replacements (a lambda replacement copies the whole string per match on Android).
        val replaced = checkedBox.replace(checkbox.replace(html, "☐\u00A0"), "☑\u00A0")
        val body = HtmlParser(replaced).parse()
        val mxss = MxssCheck()
        // DOMPurify parses a whole document (where leading whitespace is dropped) and then puts the
        // input's leading whitespace back at the start of the body.
        val lead = replaced.takeWhile { it == '\r' || it == '\n' || it == '\t' || it == ' ' }
        if (lead.isNotEmpty()) body.children.add(0, Text(lead).also { it.parent = body })
        sanitizeChildren(body, allowRemoteImages, mxss)
        val out = StringBuilder()
        for (child in body.children) serialize(child, out)
        return out.toString()
    }

    // ---- DOMPurify ----

    /**
     * DOMPurify's mXSS check: an element whose children are only text and comments, and whose text and
     * then HTML both contain `<` followed by `/`, `!` or a word character, is removed with its content.
     * The site's DOMPurify tests with one shared `/<[/\w!]/g` regex, so a search starts where the last
     * successful one ended (lastIndex), even in another string; a failed search starts over at 0.
     */
    private class MxssCheck {
        private var lastIndex = 0

        fun test(s: String): Boolean {
            if (lastIndex <= s.length) {
                var i = s.indexOf('<', lastIndex)
                while (i >= 0 && i + 1 < s.length) {
                    val c = s[i + 1]
                    if (c == '/' || c == '!' || c == '_' || c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9') {
                        lastIndex = i + 2
                        return true
                    }
                    i = s.indexOf('<', i + 1)
                }
            }
            lastIndex = 0
            return false
        }

        fun removes(el: Element): Boolean =
            el.children.isNotEmpty() && el.children.none { it is Element } && test(textContent(el)) && test(innerHtml(el))

        private fun textContent(el: Element): String = el.children.filterIsInstance<Text>().joinToString("") { it.data }

        private fun innerHtml(el: Element): String = StringBuilder().also { out -> for (c in el.children) serialize(c, out) }.toString()
    }

    private fun sanitizeChildren(parent: Element, allowRemote: Boolean, mxss: MxssCheck) {
        var i = 0
        while (i < parent.children.size) {
            val node = parent.children[i]
            when (node) {
                is Text -> i++
                is Comment -> parent.children.removeAt(i)
                is Element -> {
                    val name = node.name
                    if (mxss.removes(node)) {
                        parent.children.removeAt(i)
                    } else if (name !in SanitizerData.allowedTags || name in forbidTags) {
                        parent.children.removeAt(i)
                        if (name !in SanitizerData.forbidContents) {
                            // KEEP_CONTENT: the children take its place and are sanitised in turn. Text
                            // nodes are not merged (as in the DOM): merging would shift the nodes still to visit.
                            for ((k, child) in node.children.withIndex()) {
                                child.parent = parent
                                parent.children.add(i + k, child)
                            }
                        }
                    } else {
                        sanitizeAttributes(node)
                        hook(node, allowRemote)
                        sanitizeChildren(node, allowRemote, mxss)
                        i++
                    }
                }
            }
        }
    }

    private fun jsTrim(s: String): String = app.pocketkit.engines.text.JsText.trim(s)

    private fun sanitizeAttributes(el: Element) {
        // DOMPurify walks attributes from last to first; removals don't move the others.
        for (k in el.attributes.size - 1 downTo 0) {
            val (name, raw) = el.attributes[k]
            val value = if (name == "value") raw else jsTrim(raw)
            val keep = !unsafeAttrValue.containsMatchIn(value) && name != "is" && isValidAttribute(el.name, name, value)
            if (!keep) el.attributes.removeAt(k) else if (value != raw) el.attributes[k] = name to value
        }
    }

    private fun isValidAttribute(tag: String, name: String, value: String): Boolean {
        return when {
            dataAttr.matches(name) -> true
            ariaAttr.matches(name) -> true
            name !in SanitizerData.allowedAttributes -> false
            name in SanitizerData.uriSafeAttributes -> true
            allowedUri.containsMatchIn(attrWhitespace.replace(value, "")) -> true
            (name == "src" || name == "xlink:href" || name == "href") && tag != "script" && value.startsWith("data:") && tag in SanitizerData.dataUriTags -> true
            value.isNotEmpty() -> false
            else -> true
        }
    }

    /** The site's afterSanitizeAttributes hook. */
    private fun hook(el: Element, allowRemote: Boolean) {
        if (el.name == "a") {
            val href = el.get("href") ?: ""
            if (scriptishHref.containsMatchIn(href)) el.remove("href")
            el.set("rel", "noopener noreferrer nofollow")
            el.set("target", "_blank")
        }
        if (el.name == "img") {
            val src = el.get("src") ?: ""
            val local = localImage.containsMatchIn(src)
            val remote = remoteImage.containsMatchIn(src)
            if (!(local || (allowRemote && remote))) {
                el.set("data-blocked-src", src)
                el.remove("src")
                val alt = el.get("alt").takeUnless { it.isNullOrEmpty() } ?: src
                el.set("alt", "[${if (remote) "remote image blocked" else "image not available"}: $alt]")
            }
            el.remove("srcset")
        }
    }

    // ---- serialisation (innerHTML) ----

    private val voidElements = setOf(
        "area", "base", "basefont", "bgsound", "br", "col", "embed", "frame", "hr", "img", "input", "keygen", "link", "meta", "param",
        "source", "track", "wbr",
    )
    private val rawTextParents = setOf("style", "script", "xmp", "iframe", "noembed", "noframes", "plaintext")

    private fun serialize(node: Node, out: StringBuilder) {
        when (node) {
            is Text -> if (node.parent?.name in rawTextParents) out.append(node.data) else escapeText(node.data, out)
            is Comment -> out.append("<!--").append(node.data).append("-->")
            is Element -> {
                out.append('<').append(node.name)
                for ((n, v) in node.attributes) {
                    out.append(' ').append(n).append("=\"")
                    escapeAttribute(v, out)
                    out.append('"')
                }
                out.append('>')
                if (node.name in voidElements) return
                for (c in node.children) serialize(c, out)
                out.append("</").append(node.name).append('>')
            }
        }
    }

    private fun escapeText(s: String, out: StringBuilder) {
        for (c in s) when (c) {
            '&' -> out.append("&amp;")
            ' ' -> out.append("&nbsp;")
            '<' -> out.append("&lt;")
            '>' -> out.append("&gt;")
            else -> out.append(c)
        }
    }

    /** Current browsers also escape < and > inside attribute values. */
    private fun escapeAttribute(s: String, out: StringBuilder) {
        for (c in s) when (c) {
            '&' -> out.append("&amp;")
            ' ' -> out.append("&nbsp;")
            '"' -> out.append("&quot;")
            '<' -> out.append("&lt;")
            '>' -> out.append("&gt;")
            else -> out.append(c)
        }
    }
}

// ---- A small DOM ----

internal sealed class Node {
    var parent: Element? = null
}

internal class Text(var data: String) : Node()

internal class Comment(val data: String) : Node()

internal class Element(val name: String, val attributes: MutableList<Pair<String, String>> = mutableListOf()) : Node() {
    val children = mutableListOf<Node>()

    fun get(name: String): String? = attributes.firstOrNull { it.first == name }?.second

    fun set(name: String, value: String) {
        val i = attributes.indexOfFirst { it.first == name }
        if (i >= 0) attributes[i] = name to value else attributes.add(name to value)
    }

    fun remove(name: String) {
        attributes.removeAll { it.first == name }
    }

    /** Moves [node] here as the last child, without merging text (the DOM's appendChild). */
    fun adopt(node: Node) {
        node.parent = this
        children.add(node)
    }

    fun detach() {
        parent?.children?.remove(this)
        parent = null
    }

    fun append(node: Node) {
        if (node is Text) {
            val last = children.lastOrNull()
            if (last is Text) {
                last.data += node.data
                return
            }
        }
        node.parent = this
        children.add(node)
    }
}

/** HTML tokenizer and a simplified "in body" tree builder (a fragment parsed into `<body>`). */
internal class HtmlParser(private val input: String) {
    private var pos = 0
    private val body = Element("body")
    private val stack = mutableListOf(body)
    private var formOpen: Element? = null
    private var ignoreNextLineFeed = false

    // The document parse before <body> exists ("initial" to "after head" modes): whitespace is dropped,
    // comments go to the document, head elements (<script>, <style>, <meta>…) go into <head>, stray
    // end tags are ignored. A leading <!DOCTYPE html> switches quirks mode off.
    private var bodyStarted = false
    private var initialMode = true
    private var quirks = true
    private val headElements = setOf("base", "basefont", "bgsound", "link", "meta", "title", "noframes", "style", "script")

    private val current: Element get() = stack.last()

    fun parse(): Element {
        while (pos < input.length) {
            val c = input[pos]
            if (c == '<') {
                if (!tag()) text("<").also { pos++ }
            } else {
                val start = pos
                val sb = StringBuilder()
                while (pos < input.length && input[pos] != '<') {
                    if (input[pos] == '&') {
                        sb.append(CharRefs.consume(input, pos, inAttribute = false).also { pos = it.second }.first)
                    } else {
                        sb.append(if (input[pos] == '\u0000') "" else input[pos].toString())
                        pos++
                    }
                }
                if (pos > start) text(sb.toString())
            }
        }
        return body
    }

    private fun text(s: String) {
        var t = s
        if (!bodyStarted) {
            t = t.trimStart { it == '\t' || it == '\n' || it == '\u000C' || it == '\r' || it == ' ' }
            if (t.isEmpty()) return
            startBody()
        }
        if (ignoreNextLineFeed) {
            ignoreNextLineFeed = false
            if (t.startsWith("\n")) t = t.substring(1)
        }
        if (t.isEmpty()) return
        // In a table (not in a cell), text with anything but whitespace is moved before the table.
        fosterParenting = current.name in tableParts && t.any { !isSpace(it) }
        reconstruct()
        insertNode(Text(t))
        fosterParenting = false
    }

    /** At '<': a start tag, end tag, comment or bogus comment. False when it's just a '<'. */
    private fun tag(): Boolean {
        val next = input.getOrNull(pos + 1) ?: return false
        // Only a line feed straight after <pre>/<textarea> is dropped; any other token cancels that
        // (an empty code block's `<pre><code></code></pre>` keeps the newline after it).
        val emitsToken = next.isAsciiLetter() || next == '!' || next == '?' ||
            (next == '/' && input.getOrNull(pos + 2).let { it != null && it != '>' })
        if (emitsToken) ignoreNextLineFeed = false
        when {
            next.isAsciiLetter() -> {
                startTag()
                return true
            }
            next == '/' -> {
                val after = input.getOrNull(pos + 2)
                when {
                    after == null -> return false
                    after.isAsciiLetter() -> endTag()
                    after == '>' -> pos += 3
                    else -> bogusComment(pos + 2)
                }
                return true
            }
            next == '!' -> {
                when {
                    input.startsWith("<!--", pos) -> comment()
                    input.regionMatches(pos + 2, "DOCTYPE", 0, 7, ignoreCase = true) -> doctype()
                    else -> bogusComment(pos + 2)
                }
                return true
            }
            next == '?' -> {
                bogusComment(pos + 1)
                return true
            }
            else -> return false
        }
    }

    private fun comment() {
        val p = pos + 4
        if (input.startsWith(">", p)) {
            pos = p + 1
            addComment("")
            return
        }
        if (input.startsWith("->", p)) {
            pos = p + 2
            addComment("")
            return
        }
        val end = input.indexOf("-->", p)
        val endBang = input.indexOf("--!>", p)
        val stop = listOf(end, endBang).filter { it >= 0 }.minOrNull()
        if (stop == null) {
            addComment(input.substring(p))
            pos = input.length
        } else {
            addComment(input.substring(p, stop))
            pos = stop + if (stop == endBang) 4 else 3
        }
    }

    private fun bogusComment(from: Int) {
        val end = input.indexOf('>', from)
        val data = if (end < 0) input.substring(from) else input.substring(from, end)
        addComment(data)
        pos = if (end < 0) input.length else end + 1
    }

    /** `<!DOCTYPE …>`: only as the document's first token does it count, and only "html" means no quirks. */
    private fun doctype() {
        val end = input.indexOf('>', pos)
        val data = (if (end < 0) input.substring(pos + 9) else input.substring(pos + 9, end)).trim { isSpace(it) }
        pos = if (end < 0) input.length else end + 1
        if (initialMode) quirks = !data.equals("html", ignoreCase = true)
        initialMode = false
    }

    private fun addComment(data: String) {
        if (bodyStarted) current.append(Comment(data))
    }

    private fun startBody() {
        bodyStarted = true
        initialMode = false
    }

    private fun isSpace(c: Char) = c == '\t' || c == '\n' || c == '\u000C' || c == '\r' || c == ' '
    private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'

    private fun readTagName(): String {
        val sb = StringBuilder()
        while (pos < input.length) {
            val c = input[pos]
            if (isSpace(c) || c == '/' || c == '>') break
            sb.append(if (c in 'A'..'Z') c + 32 else if (c == '\u0000') '�' else c)
            pos++
        }
        return sb.toString()
    }

    /** Attributes after the tag name; returns (attributes, selfClosing) or null at EOF. */
    private fun readAttributes(): Pair<MutableList<Pair<String, String>>, Boolean>? {
        val attrs = mutableListOf<Pair<String, String>>()
        var selfClosing = false
        while (true) {
            while (pos < input.length && isSpace(input[pos])) pos++
            if (pos >= input.length) return null
            val c = input[pos]
            if (c == '>') {
                pos++
                return attrs to selfClosing
            }
            if (c == '/') {
                pos++
                if (input.getOrNull(pos) == '>') {
                    selfClosing = true
                }
                continue
            }
            // Attribute name (a leading '=' belongs to the name).
            val name = StringBuilder()
            name.append(if (c in 'A'..'Z') c + 32 else c)
            pos++
            while (pos < input.length) {
                val d = input[pos]
                if (isSpace(d) || d == '/' || d == '>' || d == '=') break
                name.append(if (d in 'A'..'Z') d + 32 else if (d == '\u0000') '�' else d)
                pos++
            }
            while (pos < input.length && isSpace(input[pos])) pos++
            var value = ""
            if (input.getOrNull(pos) == '=') {
                pos++
                while (pos < input.length && isSpace(input[pos])) pos++
                if (pos >= input.length) return null
                val q = input[pos]
                if (q == '"' || q == '\'') {
                    pos++
                    val sb = StringBuilder()
                    while (pos < input.length && input[pos] != q) {
                        if (input[pos] == '&') {
                            val (s, p) = CharRefs.consume(input, pos, inAttribute = true)
                            sb.append(s)
                            pos = p
                        } else {
                            sb.append(if (input[pos] == '\u0000') '�' else input[pos])
                            pos++
                        }
                    }
                    if (pos >= input.length) return null
                    pos++
                    value = sb.toString()
                } else if (q == '>') {
                    value = ""
                } else {
                    val sb = StringBuilder()
                    while (pos < input.length && !isSpace(input[pos]) && input[pos] != '>') {
                        if (input[pos] == '&') {
                            val (s, p) = CharRefs.consume(input, pos, inAttribute = true)
                            sb.append(s)
                            pos = p
                        } else {
                            sb.append(input[pos])
                            pos++
                        }
                    }
                    value = sb.toString()
                }
            }
            val n = name.toString()
            if (attrs.none { it.first == n }) attrs.add(n to value)
        }
    }

    private fun startTag() {
        pos++
        var name = readTagName()
        val (attrs, _) = readAttributes() ?: run {
            pos = input.length
            return
        }
        if (name == "image") name = "img"
        if (!bodyStarted) {
            initialMode = false
            when (name) {
                "html", "head" -> return
                "body" -> {
                    startBody()
                    return
                }
                in headElements -> {
                    // Parsed into <head>, which the sanitizer never returns.
                    stack.add(Element("head"))
                    when (name) {
                        "script", "style", "noframes" -> rawText(name, decode = false)
                        "title" -> rawText(name, decode = true)
                    }
                    stack.removeAt(stack.size - 1)
                    return
                }
                else -> startBody()
            }
        }
        handleStart(name, attrs)
        // Text-only elements: their content is read raw up to the matching end tag.
        when (name) {
            "script", "style", "xmp", "iframe", "noembed", "noframes" -> rawText(name, decode = false)
            "textarea", "title" -> rawText(name, decode = true)
            "plaintext" -> {
                current.append(Text(input.substring(pos)))
                pos = input.length
            }
        }
    }

    private fun rawText(name: String, decode: Boolean) {
        val end = if (name == "script") scriptDataEnd() else rawTextEnd(name)
        val content = if (end < 0) input.substring(pos) else input.substring(pos, end)
        var data = if (decode) decodeAll(content) else content
        if (ignoreNextLineFeed) {
            ignoreNextLineFeed = false
            if (data.startsWith("\n")) data = data.substring(1)
        }
        if (data.isNotEmpty()) current.append(Text(data))
        pos = if (end < 0) input.length else end
        if (end >= 0) endTag()
    }

    private fun isTagDelimiter(c: Char) = isSpace(c) || c == '/' || c == '>'

    /** ASCII letters from [from], lower-cased, and the index after them (the tokenizer's tag-name buffer). */
    private fun letters(from: Int): Pair<String, Int> {
        var i = from
        val sb = StringBuilder()
        while (i < input.length && input[i].isAsciiLetter()) {
            sb.append(input[i].lowercaseChar())
            i++
        }
        return sb.toString() to i
    }

    /** At [i]: `</` + [name] (ASCII case-insensitive) + a space, `/` or `>`: the end tag that closes raw text. */
    private fun endTagAt(i: Int, name: String): Boolean {
        if (!input.startsWith("</", i)) return false
        val (tag, after) = letters(i + 2)
        return tag == name && after < input.length && isTagDelimiter(input[after])
    }

    /** Where the text of a <style>, <title>, <textarea>… ends: its end tag, or -1. */
    private fun rawTextEnd(name: String): Int {
        var p = pos
        while (true) {
            val i = input.indexOf("</", p)
            if (i < 0) return -1
            if (endTagAt(i, name)) return i
            p = i + 2
        }
    }

    /**
     * Where a <script>'s text ends, following the tokenizer's script data states: after `<!--` the text
     * is "escaped", and there `<script` (then a space, `/` or `>`) starts a "double escaped" part that
     * `</script` ends; `-->` returns to plain script data. Only `</script` in plain or escaped data ends it.
     */
    private fun scriptDataEnd(): Int {
        val data = 0
        val escaped = 1
        val escapedDash = 2
        val escapedDashDash = 3
        val double = 4
        val doubleDash = 5
        val doubleDashDash = 6
        var state = data
        var i = pos
        val n = input.length
        while (i < n) {
            val c = input[i]
            when (state) {
                data -> {
                    if (c == '<') {
                        if (endTagAt(i, "script")) return i
                        if (input.startsWith("<!--", i)) {
                            state = escapedDashDash
                            i += 4
                            continue
                        }
                    }
                    i++
                }
                escaped, escapedDash, escapedDashDash -> when {
                    c == '-' -> {
                        state = if (state == escaped) escapedDash else escapedDashDash
                        i++
                    }
                    c == '<' -> {
                        if (endTagAt(i, "script")) return i
                        if (i + 1 < n && input[i + 1].isAsciiLetter()) {
                            val (tag, after) = letters(i + 1)
                            if (after < n && isTagDelimiter(input[after])) {
                                state = if (tag == "script") double else escaped
                                i = after + 1
                            } else {
                                state = escaped
                                i = after
                            }
                        } else {
                            state = escaped
                            i++
                        }
                    }
                    c == '>' && state == escapedDashDash -> {
                        state = data
                        i++
                    }
                    else -> {
                        state = escaped
                        i++
                    }
                }
                else -> when {
                    c == '-' -> {
                        state = if (state == double) doubleDash else doubleDashDash
                        i++
                    }
                    c == '<' -> {
                        if (i + 1 < n && input[i + 1] == '/') {
                            val (tag, after) = letters(i + 2)
                            if (after < n && isTagDelimiter(input[after]) && tag == "script") {
                                state = escaped
                                i = after + 1
                            } else {
                                state = double
                                i = after
                            }
                        } else {
                            state = double
                            i++
                        }
                    }
                    c == '>' && state == doubleDashDash -> {
                        state = data
                        i++
                    }
                    else -> {
                        state = double
                        i++
                    }
                }
            }
        }
        return -1
    }

    private fun decodeAll(s: String): String {
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            if (s[i] == '&') {
                val (t, p) = CharRefs.consume(s, i, inAttribute = false)
                sb.append(t)
                i = p
            } else {
                sb.append(s[i++])
            }
        }
        return sb.toString()
    }

    private fun endTag() {
        pos += 2
        val name = readTagName()
        // Attributes on end tags are read and dropped.
        readAttributes() ?: run {
            pos = input.length
            return
        }
        if (!bodyStarted) {
            initialMode = false
            when (name) {
                "br" -> startBody()
                "body", "html" -> {
                    startBody()
                    return
                }
                else -> return
            }
        }
        handleEnd(name)
    }

    // ---- tree construction (in body) ----
    // The "in body" rules of the HTML standard, with its list of active formatting elements (so an
    // unclosed <b> or <a> reopens in the blocks that follow) and the adoption agency algorithm.
    // Not reproduced: foster parenting and the other table insertion modes (marked's own tables are
    // always well formed).

    private val closesParagraph = setOf(
        "address", "article", "aside", "blockquote", "center", "details", "dialog", "dir", "div", "dl", "fieldset", "figcaption", "figure",
        "footer", "header", "hgroup", "main", "menu", "nav", "ol", "p", "search", "section", "summary", "ul",
    )
    private val headings = setOf("h1", "h2", "h3", "h4", "h5", "h6")
    private val voids = setOf("area", "br", "embed", "img", "keygen", "wbr", "input", "param", "source", "track", "hr", "base", "basefont", "bgsound", "link", "meta", "col")

    /** Void elements whose start tag first reopens formatting elements. */
    private val reconstructingVoids = setOf("area", "br", "embed", "img", "keygen", "wbr", "input")
    private val impliedEnd = setOf("dd", "dt", "li", "optgroup", "option", "p", "rb", "rp", "rt", "rtc")
    private val scopeBoundary = setOf("applet", "caption", "html", "table", "td", "th", "marquee", "object", "template")
    private val special = setOf(
        "address", "applet", "area", "article", "aside", "base", "basefont", "bgsound", "blockquote", "body", "br", "button", "caption",
        "center", "col", "colgroup", "dd", "details", "dir", "div", "dl", "dt", "embed", "fieldset", "figcaption", "figure", "footer", "form",
        "frame", "frameset", "h1", "h2", "h3", "h4", "h5", "h6", "head", "header", "hgroup", "hr", "html", "iframe", "img", "input", "keygen",
        "li", "link", "listing", "main", "marquee", "menu", "meta", "nav", "noembed", "noframes", "noscript", "object", "ol", "p", "param",
        "plaintext", "pre", "script", "search", "section", "select", "source", "style", "summary", "table", "tbody", "td", "template",
        "textarea", "tfoot", "th", "thead", "title", "tr", "track", "ul", "wbr", "xmp",
    )
    private val formatting = setOf("a", "b", "big", "code", "em", "font", "i", "nobr", "s", "small", "strike", "strong", "tt", "u")
    private val blockEnds = setOf(
        "address", "article", "aside", "blockquote", "button", "center", "details", "dialog", "dir", "div", "dl", "fieldset", "figcaption",
        "figure", "footer", "header", "hgroup", "listing", "main", "menu", "nav", "ol", "pre", "search", "section", "summary", "ul",
    )

    /** Elements that put a marker on the list of active formatting elements; closing one clears back to it. */
    private val markerElements = setOf("applet", "marquee", "object", "td", "th", "caption")

    /** The list of active formatting elements; null is a marker. */
    private val active = mutableListOf<Element?>()

    private fun pop(): Element {
        val e = stack.removeAt(stack.size - 1)
        if (e.name in markerElements) clearToLastMarker()
        return e
    }

    private fun clearToLastMarker() {
        while (active.isNotEmpty()) {
            if (active.removeAt(active.size - 1) == null) return
        }
    }

    private fun sameToken(a: Element, b: Element): Boolean =
        a.name == b.name && a.attributes.size == b.attributes.size && a.attributes.toSet() == b.attributes.toSet()

    /** Adds a formatting element, keeping at most three identical ones after the last marker ("Noah's Ark"). */
    private fun pushActive(el: Element) {
        var count = 0
        var earliest = -1
        for (i in active.size - 1 downTo 0) {
            val e = active[i] ?: break
            if (sameToken(e, el)) {
                count++
                earliest = i
            }
        }
        if (count >= 3) active.removeAt(earliest)
        active.add(el)
    }

    /** Reopens formatting elements that were closed implicitly (an unclosed <b> carries into the next block). */
    private fun reconstruct() {
        val last = active.lastOrNull() ?: return
        if (stack.contains(last)) return
        var i = active.size - 1
        while (i > 0) {
            val e = active[i - 1]
            if (e == null || stack.contains(e)) break
            i--
        }
        while (i < active.size) {
            val e = active[i]!!
            active[i] = insert(e.name, e.attributes.toMutableList())
            i++
        }
    }

    private fun inScope(name: String, extra: Set<String> = emptySet()): Boolean {
        for (i in stack.size - 1 downTo 1) {
            val n = stack[i].name
            if (n == name) return true
            if (n in scopeBoundary || n in extra) return false
        }
        return false
    }

    private fun anyInScope(names: Set<String>): Boolean {
        for (i in stack.size - 1 downTo 1) {
            val n = stack[i].name
            if (n in names) return true
            if (n in scopeBoundary) return false
        }
        return false
    }

    private fun popUntil(name: String) {
        while (stack.size > 1) {
            if (pop().name == name) return
        }
    }

    private fun popUntilAny(names: Set<String>) {
        while (stack.size > 1) {
            if (pop().name in names) return
        }
    }

    private fun generateImpliedEndTags(except: String? = null) {
        while (stack.size > 1 && current.name in impliedEnd && current.name != except) pop()
    }

    private fun closeParagraph() {
        if (inScope("p", setOf("button"))) {
            generateImpliedEndTags("p")
            popUntil("p")
        }
    }

    private fun insert(name: String, attrs: MutableList<Pair<String, String>>, push: Boolean = true): Element {
        val el = Element(name, attrs)
        insertNode(el)
        if (push) stack.add(el)
        return el
    }

    /** Table elements whose content model has no room for text or ordinary elements. */
    private val tableParts = setOf("table", "tbody", "tfoot", "thead", "tr")

    /** Start tags a table handles itself; anything else met directly in a table is foster-parented. */
    private val tableTags = setOf("caption", "colgroup", "col", "tbody", "tfoot", "thead", "td", "th", "tr", "table", "style", "script", "template", "form")
    private var fosterParenting = false

    /** Inserts at the appropriate place: the current node, or with foster parenting, just before the table. */
    private fun insertNode(node: Node) {
        val target = current
        if (fosterParenting && target.name in tableParts) {
            val tableIndex = stack.indexOfLast { it.name == "table" }
            val table = stack[tableIndex]
            val parent = table.parent
            if (parent != null) {
                val at = parent.children.indexOf(table)
                val before = parent.children.getOrNull(at - 1)
                if (node is Text && before is Text) {
                    before.data += node.data
                } else {
                    node.parent = parent
                    parent.children.add(at, node)
                }
                return
            }
            stack[tableIndex - 1].append(node)
            return
        }
        target.append(node)
    }

    private fun handleStart(name: String, attrs: MutableList<Pair<String, String>>) {
        when (name) {
            "html", "body", "head", "frameset", "frame" -> return
            // Table parts outside a table are parse errors that browsers drop.
            "caption", "col", "colgroup", "tbody", "td", "tfoot", "th", "thead", "tr" -> if (!inTable()) return
        }
        fosterParenting = current.name in tableParts && name !in tableTags
        try {
            startInBody(name, attrs)
        } finally {
            fosterParenting = false
        }
    }

    private fun startInBody(name: String, attrs: MutableList<Pair<String, String>>) {
        when (name) {
            in closesParagraph -> {
                closeParagraph()
                insert(name, attrs)
            }
            in headings -> {
                closeParagraph()
                if (current.name in headings) pop()
                insert(name, attrs)
            }
            "pre", "listing" -> {
                closeParagraph()
                insert(name, attrs)
                ignoreNextLineFeed = true
            }
            "form" -> {
                if (formOpen != null && stack.contains(formOpen)) return
                closeParagraph()
                formOpen = insert(name, attrs)
            }
            "li" -> {
                for (i in stack.size - 1 downTo 1) {
                    val n = stack[i].name
                    if (n == "li") {
                        generateImpliedEndTags("li")
                        popUntil("li")
                        break
                    }
                    if (n in special && n != "address" && n != "div" && n != "p") break
                }
                closeParagraph()
                insert(name, attrs)
            }
            "dd", "dt" -> {
                for (i in stack.size - 1 downTo 1) {
                    val n = stack[i].name
                    if (n == "dd" || n == "dt") {
                        generateImpliedEndTags(n)
                        popUntil(n)
                        break
                    }
                    if (n in special && n != "address" && n != "div" && n != "p") break
                }
                closeParagraph()
                insert(name, attrs)
            }
            "plaintext" -> {
                closeParagraph()
                insert(name, attrs)
            }
            "xmp" -> {
                closeParagraph()
                reconstruct()
                insert(name, attrs)
            }
            "button" -> {
                if (inScope("button")) {
                    generateImpliedEndTags()
                    popUntil("button")
                }
                reconstruct()
                insert(name, attrs)
            }
            "a" -> {
                val open = active.asReversed().takeWhile { it != null }.firstOrNull { it!!.name == "a" }
                if (open != null) {
                    if (!adoptionAgency("a")) anyOtherEndTag("a")
                    active.remove(open)
                    stack.remove(open)
                }
                reconstruct()
                pushActive(insert(name, attrs))
            }
            "nobr" -> {
                reconstruct()
                if (inScope("nobr")) {
                    if (!adoptionAgency("nobr")) anyOtherEndTag("nobr")
                    reconstruct()
                }
                pushActive(insert(name, attrs))
            }
            in formatting -> {
                reconstruct()
                pushActive(insert(name, attrs))
            }
            "applet", "marquee", "object" -> {
                reconstruct()
                insert(name, attrs)
                active.add(null)
            }
            "hr" -> {
                closeParagraph()
                insert(name, attrs, push = false)
            }
            "textarea" -> {
                insert(name, attrs)
                ignoreNextLineFeed = true
            }
            "select" -> {
                reconstruct()
                insert(name, attrs)
            }
            "option", "optgroup" -> {
                if (current.name == "option") pop()
                reconstruct()
                insert(name, attrs)
            }
            "rb", "rtc" -> {
                if (inScope("ruby")) generateImpliedEndTags()
                insert(name, attrs)
            }
            "rp", "rt" -> {
                if (inScope("ruby")) generateImpliedEndTags("rtc")
                insert(name, attrs)
            }
            "table" -> {
                if (!quirks) closeParagraph() // in quirks mode (no doctype) a table doesn't close an open <p>
                insert(name, attrs)
            }
            "caption", "colgroup", "tbody", "thead", "tfoot" -> {
                clearToTableContext()
                insert(name, attrs)
                if (name == "caption") active.add(null)
            }
            "tr" -> {
                if (current.name == "table") insert("tbody", mutableListOf())
                else if (current.name in setOf("tr", "td", "th")) clearToSectionContext()
                insert(name, attrs)
            }
            "td", "th" -> {
                if (current.name in setOf("td", "th")) popUntilAny(setOf("td", "th"))
                if (current.name == "table") insert("tbody", mutableListOf())
                if (current.name in setOf("tbody", "thead", "tfoot")) insert("tr", mutableListOf())
                insert(name, attrs)
                active.add(null)
            }
            in reconstructingVoids -> {
                reconstruct()
                insert(name, attrs, push = false)
            }
            in voids -> insert(name, attrs, push = false)
            "iframe", "noembed", "noframes", "script", "style", "title" -> insert(name, attrs)
            else -> {
                reconstruct()
                insert(name, attrs)
            }
        }
    }

    private fun inTable(): Boolean = stack.any { it.name == "table" }

    private fun clearToTableContext() {
        while (stack.size > 1 && current.name != "table") pop()
    }

    private fun clearToSectionContext() {
        while (stack.size > 1 && current.name !in setOf("tbody", "thead", "tfoot", "table")) pop()
    }

    private fun handleEnd(name: String) {
        when (name) {
            "body", "html", "head" -> return
            in blockEnds -> if (inScope(name)) {
                // Closes everything opened inside it, special elements included.
                generateImpliedEndTags()
                popUntil(name)
            }
            "p" -> {
                if (!inScope("p", setOf("button"))) {
                    insert("p", mutableListOf())
                }
                generateImpliedEndTags("p")
                popUntil("p")
            }
            "li" -> if (inScope("li", setOf("ol", "ul"))) {
                generateImpliedEndTags("li")
                popUntil("li")
            }
            "dd", "dt" -> if (inScope(name)) {
                generateImpliedEndTags(name)
                popUntil(name)
            }
            in headings -> if (anyInScope(headings)) {
                generateImpliedEndTags()
                popUntilAny(headings)
            }
            "br" -> {
                reconstruct()
                insert("br", mutableListOf(), push = false)
            }
            "form" -> {
                val f = formOpen
                formOpen = null
                if (f != null && stack.contains(f)) {
                    generateImpliedEndTags()
                    while (stack.size > 1) {
                        if (pop() === f) break
                    }
                }
            }
            "applet", "marquee", "object" -> if (inScope(name)) {
                generateImpliedEndTags()
                popUntil(name) // and back to the marker
            }
            // Closing a table or one of its parts also closes any cell or row still open inside it.
            "table", "caption", "tbody", "tfoot", "thead", "tr", "td", "th" -> {
                val table = stack.indexOfLast { it.name == "table" }
                if (table >= 0 && stack.subList(table, stack.size).any { it.name == name }) popUntil(name)
            }
            in formatting -> if (!adoptionAgency(name)) anyOtherEndTag(name)
            else -> anyOtherEndTag(name)
        }
    }

    /** "Any other end tag": close the nearest open element with this name unless a special element sits above it. */
    private fun anyOtherEndTag(name: String) {
        for (i in stack.size - 1 downTo 1) {
            val n = stack[i].name
            if (n == name) {
                generateImpliedEndTags(name)
                while (stack.size > i) pop()
                return
            }
            if (n in special) return
        }
    }

    /**
     * The adoption agency algorithm for a formatting end tag (or a nested <a>/<nobr> start tag):
     * mis-nested formatting is closed and re-created around the blocks it overlaps. Returns false when
     * the token should be handled as "any other end tag" instead.
     */
    private fun adoptionAgency(subject: String): Boolean {
        val cur = current
        if (cur.name == subject && !active.contains(cur)) {
            pop()
            return true
        }
        repeat(8) {
            var fi = -1
            for (i in active.size - 1 downTo 0) {
                val e = active[i] ?: break
                if (e.name == subject) {
                    fi = i
                    break
                }
            }
            if (fi < 0) return false
            val formattingElement = active[fi]!!
            val si = stack.indexOf(formattingElement)
            if (si < 0) {
                active.removeAt(fi)
                return true
            }
            if (!inScope(subject)) return true
            var furthestIndex = -1
            for (k in si + 1 until stack.size) {
                if (stack[k].name in special) {
                    furthestIndex = k
                    break
                }
            }
            if (furthestIndex < 0) {
                while (stack.size > si) stack.removeAt(stack.size - 1)
                active.removeAt(fi)
                return true
            }
            val furthestBlock = stack[furthestIndex]
            val commonAncestor = stack[si - 1]
            var bookmark: Element = formattingElement
            var lastNode = furthestBlock
            var nodeIndex = furthestIndex
            var inner = 0
            while (true) {
                inner++
                nodeIndex--
                var node = stack[nodeIndex]
                if (node === formattingElement) break
                var ai = active.indexOf(node)
                if (inner > 3 && ai >= 0) {
                    active.removeAt(ai)
                    ai = -1
                }
                if (ai < 0) {
                    stack.removeAt(nodeIndex)
                    continue
                }
                val clone = Element(node.name, node.attributes.toMutableList())
                active[ai] = clone
                stack[nodeIndex] = clone
                node = clone
                if (lastNode === furthestBlock) bookmark = clone
                lastNode.detach()
                node.adopt(lastNode)
                lastNode = node
            }
            lastNode.detach()
            commonAncestor.adopt(lastNode)
            val replacement = Element(formattingElement.name, formattingElement.attributes.toMutableList())
            for (child in furthestBlock.children) {
                child.parent = replacement
                replacement.children.add(child)
            }
            furthestBlock.children.clear()
            furthestBlock.adopt(replacement)
            active.add(active.indexOf(bookmark) + 1, replacement)
            active.remove(formattingElement)
            stack.remove(formattingElement)
            stack.add(stack.indexOf(furthestBlock) + 1, replacement)
        }
        return true
    }
}

/** HTML character references, as the tokenizer decodes them in text and attribute values. */
internal object CharRefs {
    private val named: Map<String, String> by lazy {
        val map = HashMap<String, String>(2400)
        for (entry in SanitizerData.entities().split(',')) {
            val colon = entry.indexOf(':')
            val name = entry.substring(0, colon)
            val sb = StringBuilder()
            for (hex in entry.substring(colon + 1).split('+')) sb.appendCodePoint(hex.toInt(16))
            map[name] = sb.toString()
        }
        map
    }
    private val legacy: Set<String> by lazy { SanitizerData.LEGACY_ENTITIES.split(',').toSet() }
    private val longest: Int by lazy { named.keys.maxOf { it.length } + 1 }

    private val c1 = mapOf(
        0x80 to 0x20AC, 0x82 to 0x201A, 0x83 to 0x0192, 0x84 to 0x201E, 0x85 to 0x2026, 0x86 to 0x2020, 0x87 to 0x2021, 0x88 to 0x02C6,
        0x89 to 0x2030, 0x8A to 0x0160, 0x8B to 0x2039, 0x8C to 0x0152, 0x8E to 0x017D, 0x91 to 0x2018, 0x92 to 0x2019, 0x93 to 0x201C,
        0x94 to 0x201D, 0x95 to 0x2022, 0x96 to 0x2013, 0x97 to 0x2014, 0x98 to 0x02DC, 0x99 to 0x2122, 0x9A to 0x0161, 0x9B to 0x203A,
        0x9C to 0x0153, 0x9E to 0x017E, 0x9F to 0x0178,
    )

    /** At '&' in [s] at [at]: the decoded text and the position after it. */
    fun consume(s: String, at: Int, inAttribute: Boolean): Pair<String, Int> {
        val p = at + 1
        if (p < s.length && s[p] == '#') {
            var q = p + 1
            val hex = q < s.length && (s[q] == 'x' || s[q] == 'X')
            if (hex) q++
            val digitsStart = q
            var value = 0L
            while (q < s.length) {
                val d = s[q]
                val v = when {
                    d in '0'..'9' -> d - '0'
                    hex && d in 'a'..'f' -> d - 'a' + 10
                    hex && d in 'A'..'F' -> d - 'A' + 10
                    else -> -1
                }
                if (v < 0) break
                if (value <= 0x10FFFF) value = value * (if (hex) 16 else 10) + v
                q++
            }
            if (q == digitsStart) return "&" to p
            if (q < s.length && s[q] == ';') q++
            val cp = when {
                value == 0L || value > 0x10FFFF || value in 0xD800L..0xDFFFL -> 0xFFFD
                else -> c1[value.toInt()] ?: value.toInt()
            }
            return StringBuilder().appendCodePoint(cp).toString() to q
        }
        // Named: the longest name that matches, with its semicolon or as a legacy name without one.
        var best: String? = null
        var bestEnd = -1
        var bestHasSemicolon = false
        val limit = minOf(s.length, p + longest)
        var q = p
        while (q < limit && (s[q].isLetterOrDigit() && s[q].code < 128)) {
            q++
            val name = s.substring(p, q)
            if (q < s.length && s[q] == ';' && named.containsKey(name)) {
                best = name
                bestEnd = q + 1
                bestHasSemicolon = true
            } else if (name in legacy) {
                if (!(bestHasSemicolon && bestEnd > q)) {
                    best = name
                    bestEnd = q
                    bestHasSemicolon = false
                }
            }
        }
        if (best == null) return "&" to p
        if (!bestHasSemicolon && inAttribute) {
            val next = s.getOrNull(bestEnd)
            if (next != null && (next == '=' || (next.isLetterOrDigit() && next.code < 128))) return "&" to p
        }
        return named.getValue(best) to bestEnd
    }
}
