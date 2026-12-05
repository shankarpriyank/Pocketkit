package app.pocketkit.ui.util

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.sp

/**
 * Turns the HTML that Markdown and HTML tools produce into styled text for a native preview
 * (there is no WebView in Pocketkit). Covers headings, paragraphs, emphasis, code, links, lists,
 * quotes, rules and line breaks; anything else shows its text. Pure Kotlin, so iOS renders the same.
 */
fun htmlToAnnotated(
    html: String,
    mono: FontFamily,
    linkColor: Color,
    codeBackground: Color,
    quoteColor: Color,
): AnnotatedString = buildAnnotatedString {
    val tagRegex = Regex("<(/?)([a-zA-Z0-9]+)([^>]*)>|([^<]+)", RegexOption.DOT_MATCHES_ALL)
    val listStack = ArrayDeque<Pair<Boolean, Int>>() // ordered?, counter
    var preDepth = 0
    var pendingBreaks = 0
    // AnnotatedString.Builder can't be read back, so keep the plain text alongside it.
    val plain = StringBuilder()
    fun add(text: String) {
        append(text)
        plain.append(text)
    }

    fun ensureBreaks(n: Int) {
        if (plain.isEmpty()) return
        pendingBreaks = maxOf(pendingBreaks, n)
    }

    fun flushBreaks() {
        if (pendingBreaks > 0) {
            val trailing = plain.takeLastWhile { it == '\n' }.length
            repeat((pendingBreaks - trailing).coerceAtLeast(0)) { add("\n") }
            pendingBreaks = 0
        }
    }

    fun headingStyle(level: Int) = SpanStyle(
        fontWeight = FontWeight.Bold,
        fontSize = when (level) { 1 -> 26.sp; 2 -> 22.sp; 3 -> 19.sp; else -> 17.sp },
    )

    for (match in tagRegex.findAll(html)) {
        val text = match.groups[4]?.value
        if (text != null) {
            val decoded = decodeEntities(text)
            if (preDepth == 0 && decoded.isBlank()) {
                // Newlines between block tags are layout, not text; a plain space between inline tags is kept.
                val last = if (plain.isNotEmpty()) plain.last() else '\n'
                if ('\n' !in decoded && pendingBreaks == 0 && !last.isWhitespace()) add(" ")
                continue
            }
            var content = if (preDepth > 0) decoded else decoded.replace(Regex("\\s+"), " ")
            if (preDepth == 0 && (pendingBreaks > 0 || plain.isEmpty() || plain.endsWith("\n"))) content = content.trimStart()
            flushBreaks()
            add(content)
            continue
        }
        val closing = match.groupValues[1] == "/"
        val tag = match.groupValues[2].lowercase()
        val attrs = match.groupValues[3]
        when (tag) {
            "h1", "h2", "h3", "h4", "h5", "h6" -> if (!closing) {
                ensureBreaks(2); flushBreaks(); pushStyle(headingStyle(tag[1].digitToInt()))
            } else { pop(); ensureBreaks(2) }
            "p", "div" -> if (!closing) { ensureBreaks(2) } else ensureBreaks(2)
            "br" -> { add("\n") }
            "hr" -> { ensureBreaks(1); flushBreaks(); add("────────"); ensureBreaks(2) }
            "strong", "b" -> if (!closing) { flushBreaks(); pushStyle(SpanStyle(fontWeight = FontWeight.Bold)) } else pop()
            "em", "i" -> if (!closing) { flushBreaks(); pushStyle(SpanStyle(fontStyle = FontStyle.Italic)) } else pop()
            "del", "s" -> if (!closing) { flushBreaks(); pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough)) } else pop()
            "code" -> if (!closing) {
                flushBreaks(); pushStyle(SpanStyle(fontFamily = mono, background = if (preDepth > 0) Color.Unspecified else codeBackground))
            } else pop()
            "pre" -> if (!closing) {
                ensureBreaks(2); flushBreaks(); preDepth++; pushStyle(SpanStyle(fontFamily = mono, background = codeBackground))
            } else { pop(); preDepth--; ensureBreaks(2) }
            "blockquote" -> if (!closing) {
                ensureBreaks(2); flushBreaks(); pushStyle(SpanStyle(color = quoteColor, fontStyle = FontStyle.Italic))
            } else { pop(); ensureBreaks(2) }
            "ul", "ol" -> if (!closing) { ensureBreaks(1); listStack.addLast((tag == "ol") to 0) } else { listStack.removeLastOrNull(); ensureBreaks(2) }
            "li" -> if (!closing) {
                ensureBreaks(1); flushBreaks()
                val depth = listStack.size.coerceAtLeast(1)
                val (ordered, count) = listStack.removeLastOrNull() ?: (false to 0)
                listStack.addLast(ordered to count + 1)
                add("    ".repeat(depth - 1))
                add(if (ordered) "${count + 1}. " else "•  ")
            } else ensureBreaks(1)
            "a" -> if (!closing) {
                flushBreaks()
                val href = Regex("href\\s*=\\s*\"([^\"]*)\"").find(attrs)?.groupValues?.get(1)
                if (href != null) {
                    pushLink(LinkAnnotation.Url(decodeEntities(href), TextLinkStyles(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline))))
                } else {
                    pushStyle(SpanStyle(color = linkColor))
                }
            } else pop()
            "img" -> {
                val alt = Regex("alt\\s*=\\s*\"([^\"]*)\"").find(attrs)?.groupValues?.get(1)
                flushBreaks(); add("[${alt?.let(::decodeEntities) ?: "image"}]")
            }
            "tr" -> if (closing) ensureBreaks(1)
            "td", "th" -> if (!closing) { flushBreaks(); if (!plain.endsWith("\n") && plain.isNotEmpty()) add("  ·  ") }
            else -> Unit
        }
    }
}

private val namedEntities = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to "\u00A0",
    "mdash" to "—", "ndash" to "–", "hellip" to "…", "copy" to "©", "reg" to "®", "trade" to "™",
    "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”", "laquo" to "«", "raquo" to "»",
)

fun decodeEntities(s: String): String = Regex("&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);").replace(s) { m ->
    val body = m.groupValues[1]
    when {
        body.startsWith("#x") || body.startsWith("#X") -> body.substring(2).toIntOrNull(16)?.let(::codePointToString) ?: m.value
        body.startsWith("#") -> body.substring(1).toIntOrNull()?.let(::codePointToString) ?: m.value
        else -> namedEntities[body] ?: m.value
    }
}

private fun codePointToString(cp: Int): String = when {
    cp < 0 || cp > 0x10FFFF -> "\uFFFD"
    cp < 0x10000 -> cp.toChar().toString()
    else -> {
        val v = cp - 0x10000
        charArrayOf((0xD800 + (v shr 10)).toChar(), (0xDC00 + (v and 0x3FF)).toChar()).concatToString()
    }
}
