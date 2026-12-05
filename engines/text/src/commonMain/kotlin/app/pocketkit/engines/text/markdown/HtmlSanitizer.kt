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
    private val checkbox = Regex("<input (checked=\"\" )?disabled=\"\" type=\"checkbox\"[\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF]*/?>")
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
        val replaced = checkbox.replace(html) { if (it.groups[1] != null) "☑ " else "☐ " }
        val body = HtmlParser(replaced).parse()
        sanitizeChildren(body, allowRemoteImages)
        val out = StringBuilder()
        for (child in body.children) serialize(child, out)
        return out.toString()
    }

    // ---- DOMPurify ----

    private fun sanitizeChildren(parent: Element, allowRemote: Boolean) {
        var i = 0
        while (i < parent.children.size) {
            val node = parent.children[i]
            when (node) {
                is Text -> i++
                is Comment -> parent.children.removeAt(i)
                is Element -> {
                    val name = node.name
                    if (name !in SanitizerData.allowedTags || name in forbidTags) {
                        parent.children.removeAt(i)
                        if (name !in SanitizerData.forbidContents) {
                            // KEEP_CONTENT: the children take its place and are sanitised in turn.
                            for ((k, child) in node.children.withIndex()) {
                                child.parent = parent
                                parent.children.add(i + k, child)
                            }
                        }
                        mergeTexts(parent)
                    } else {
                        sanitizeAttributes(node)
                        hook(node, allowRemote)
                        sanitizeChildren(node, allowRemote)
                        i++
                    }
                }
            }
        }
    }

    private fun mergeTexts(parent: Element) {
        var i = 0
        while (i + 1 < parent.children.size) {
            val a = parent.children[i]
            val b = parent.children[i + 1]
            if (a is Text && b is Text) {
                a.data += b.data
                parent.children.removeAt(i + 1)
            } else {
                i++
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
        if (ignoreNextLineFeed) {
            ignoreNextLineFeed = false
            if (t.startsWith("\n")) t = t.substring(1)
        }
        if (t.isNotEmpty()) current.append(Text(t))
    }

    /** At '<': a start tag, end tag, comment or bogus comment. False when it's just a '<'. */
    private fun tag(): Boolean {
        val next = input.getOrNull(pos + 1) ?: return false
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
                if (input.startsWith("<!--", pos)) comment() else bogusComment(pos + 2)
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
            current.append(Comment(""))
            return
        }
        if (input.startsWith("->", p)) {
            pos = p + 2
            current.append(Comment(""))
            return
        }
        val end = input.indexOf("-->", p)
        val endBang = input.indexOf("--!>", p)
        val stop = listOf(end, endBang).filter { it >= 0 }.minOrNull()
        if (stop == null) {
            current.append(Comment(input.substring(p)))
            pos = input.length
        } else {
            current.append(Comment(input.substring(p, stop)))
            pos = stop + if (stop == endBang) 4 else 3
        }
    }

    private fun bogusComment(from: Int) {
        val end = input.indexOf('>', from)
        val data = if (end < 0) input.substring(from) else input.substring(from, end)
        current.append(Comment(data))
        pos = if (end < 0) input.length else end + 1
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
        var p = pos
        var end = -1
        while (true) {
            val i = input.indexOf("</", p)
            if (i < 0) break
            if (input.regionMatches(i + 2, name, 0, name.length, ignoreCase = true)) {
                val after = input.getOrNull(i + 2 + name.length)
                if (after == null || isSpace(after) || after == '/' || after == '>') {
                    end = i
                    break
                }
            }
            p = i + 2
        }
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
        handleEnd(name)
    }

    // ---- tree construction (in body) ----

    private val closesParagraph = setOf(
        "address", "article", "aside", "blockquote", "center", "details", "dialog", "dir", "div", "dl", "fieldset", "figcaption", "figure",
        "footer", "header", "hgroup", "main", "menu", "nav", "ol", "p", "search", "section", "summary", "ul",
    )
    private val headings = setOf("h1", "h2", "h3", "h4", "h5", "h6")
    private val voids = setOf("area", "br", "embed", "img", "keygen", "wbr", "input", "param", "source", "track", "hr", "base", "basefont", "bgsound", "link", "meta", "col")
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
            val e = stack.removeAt(stack.size - 1)
            if (e.name == name) return
        }
    }

    private fun popUntilAny(names: Set<String>) {
        while (stack.size > 1) {
            val e = stack.removeAt(stack.size - 1)
            if (e.name in names) return
        }
    }

    private fun generateImpliedEndTags(except: String? = null) {
        while (stack.size > 1 && current.name in impliedEnd && current.name != except) stack.removeAt(stack.size - 1)
    }

    private fun closeParagraph() {
        if (inScope("p", setOf("button"))) {
            generateImpliedEndTags("p")
            popUntil("p")
        }
    }

    private fun insert(name: String, attrs: MutableList<Pair<String, String>>, push: Boolean = true): Element {
        val el = Element(name, attrs)
        current.append(el)
        if (push) stack.add(el)
        return el
    }

    private fun handleStart(name: String, attrs: MutableList<Pair<String, String>>) {
        when (name) {
            "html", "body", "head", "frameset", "frame" -> return
            in closesParagraph -> {
                closeParagraph()
                insert(name, attrs)
            }
            in headings -> {
                closeParagraph()
                if (current.name in headings) stack.removeAt(stack.size - 1)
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
            "plaintext", "xmp" -> {
                closeParagraph()
                insert(name, attrs)
            }
            "button" -> {
                if (inScope("button")) {
                    generateImpliedEndTags()
                    popUntil("button")
                }
                insert(name, attrs)
            }
            "a" -> {
                if (stack.any { it.name == "a" }) popUntil("a")
                insert(name, attrs)
            }
            "nobr" -> {
                if (inScope("nobr")) popUntil("nobr")
                insert(name, attrs)
            }
            "hr" -> {
                closeParagraph()
                insert(name, attrs, push = false)
            }
            "textarea" -> {
                insert(name, attrs)
                ignoreNextLineFeed = true
            }
            "option" -> {
                if (current.name == "option") stack.removeAt(stack.size - 1)
                insert(name, attrs)
            }
            "optgroup" -> {
                if (current.name == "option") stack.removeAt(stack.size - 1)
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
            "table" -> insert(name, attrs) // quirks mode (no doctype): a table doesn't close an open <p>
            "caption", "colgroup", "tbody", "thead", "tfoot" -> {
                if (inTable()) clearToTableContext()
                insert(name, attrs)
            }
            "tr" -> {
                if (inTable()) {
                    if (current.name == "table") insert("tbody", mutableListOf())
                    else if (current.name in setOf("tr", "td", "th")) clearToSectionContext()
                }
                insert(name, attrs)
            }
            "td", "th" -> {
                if (inTable()) {
                    if (current.name in setOf("td", "th")) popUntilAny(setOf("td", "th"))
                    if (current.name == "table") insert("tbody", mutableListOf())
                    if (current.name in setOf("tbody", "thead", "tfoot")) insert("tr", mutableListOf())
                }
                insert(name, attrs)
            }
            in voids -> insert(name, attrs, push = false)
            else -> insert(name, attrs)
        }
    }

    private fun inTable(): Boolean = stack.any { it.name == "table" }

    private fun clearToTableContext() {
        while (stack.size > 1 && current.name != "table") stack.removeAt(stack.size - 1)
    }

    private fun clearToSectionContext() {
        while (stack.size > 1 && current.name !in setOf("tbody", "thead", "tfoot", "table")) stack.removeAt(stack.size - 1)
    }

    private fun handleEnd(name: String) {
        when (name) {
            "body", "html", "head" -> return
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
            "br" -> insert("br", mutableListOf(), push = false)
            "form" -> {
                val f = formOpen
                formOpen = null
                if (f != null && stack.contains(f)) {
                    generateImpliedEndTags()
                    while (stack.size > 1) {
                        val e = stack.removeAt(stack.size - 1)
                        if (e === f) break
                    }
                }
            }
            else -> {
                // "Any other end tag": close the nearest open element with this name unless a special
                // element sits above it.
                for (i in stack.size - 1 downTo 1) {
                    val n = stack[i].name
                    if (n == name) {
                        generateImpliedEndTags(name)
                        while (stack.size > i) stack.removeAt(stack.size - 1)
                        return
                    }
                    if (n in special && name !in formatting) return
                }
            }
        }
    }

    private val formatting = setOf("a", "b", "big", "code", "em", "font", "i", "nobr", "s", "small", "strike", "strong", "tt", "u")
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
