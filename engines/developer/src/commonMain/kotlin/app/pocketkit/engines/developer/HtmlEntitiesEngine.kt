package app.pocketkit.engines.developer

import app.pocketkit.engine.ChoiceItem
import app.pocketkit.engine.Condition
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.Summary
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolSpec

/**
 * HTML escaping and unescaping: tools `html-entities` (`dir: encode`) and `html-decode` (`dir: decode`).
 * Shares its module with the URL encoder on the site.
 */
class HtmlEntitiesEngine : ToolEngine {
    override val implId: String = "html-entities"

    override fun spec(preset: Preset): ToolSpec {
        val decoding = preset.string(DIR) == DECODE
        return ToolSpec(
            implId = implId,
            input = InputSpec.Text(
                placeholder = if (decoding) "Paste text with &amp; or &#x27; to turn back into characters" else "Type or paste text or HTML",
                acceptsFiles = listOf("text/plain", "text/html", ".txt", ".html", ".htm"),
                mono = true,
            ),
            options = listOf(
                OptionSpec.Choice(
                    key = DIR,
                    label = "Direction",
                    choices = listOf(ChoiceItem(ENCODE, "Encode"), ChoiceItem(DECODE, "Decode")),
                    default = ENCODE,
                ),
                OptionSpec.Toggle(
                    key = QUOTES,
                    label = "Escape quotes",
                    default = true,
                    subtitle = "\" and ' become &quot; and &#39;",
                    visibleWhen = Condition(DIR, setOf(ENCODE)),
                ),
                OptionSpec.Toggle(
                    key = NON_ASCII,
                    label = "Escape accents, emoji and symbols",
                    default = false,
                    subtitle = "As &#x…; codes: é becomes &#xE9;",
                    visibleWhen = Condition(DIR, setOf(ENCODE)),
                ),
            ),
            layout = ToolLayout.Text,
            runMode = RunMode.Live,
        )
    }

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val text = (input as? ToolInput.Text)?.value ?: ""
        val decoding = options.string(DIR, ENCODE) == DECODE
        return if (decoding) {
            ToolResult.Text(
                value = htmlDecode(text),
                format = TextFormat.Plain,
                summary = Summary(detail = "Entities decoded as plain text (nothing is rendered)"),
                fileName = "decoded.txt",
            )
        } else {
            ToolResult.Text(
                value = htmlEncode(text, nonAscii = options.bool(NON_ASCII, false), quotes = options.bool(QUOTES, true)),
                format = TextFormat.Mono,
                summary = Summary(detail = "Escaped: safe to place inside HTML"),
                fileName = "escaped.html",
                mimeType = "text/html",
            )
        }
    }

    companion object {
        const val DIR = "dir"
        const val QUOTES = "quotes"
        const val NON_ASCII = "nonAscii"
        const val ENCODE = "encode"
        const val DECODE = "decode"
    }
}

/** The site's `htmlEncode(text, { nonAscii, quotes })`. */
internal fun htmlEncode(text: String, nonAscii: Boolean, quotes: Boolean): String {
    val sb = StringBuilder(text.length + 16)
    forEachCodePoint(text) { cp, start, end ->
        when {
            cp == '&'.code -> sb.append("&amp;")
            cp == '<'.code -> sb.append("&lt;")
            cp == '>'.code -> sb.append("&gt;")
            cp == '"'.code && quotes -> sb.append("&quot;")
            cp == '\''.code && quotes -> sb.append("&#39;")
            nonAscii && cp > 126 -> sb.append("&#x").append(cp.toString(16).uppercase()).append(';')
            else -> sb.append(text, start, end)
        }
    }
    return sb.toString()
}

/** The site's named entities, including its `&mdash;` that becomes a plain hyphen. */
private val NAMED_ENTITIES: Map<String, String> = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ",
    "copy" to "©", "reg" to "®", "trade" to "™", "hellip" to "…", "mdash" to "-", "ndash" to "–",
    "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”", "laquo" to "«", "raquo" to "»",
    "bull" to "•", "middot" to "·", "deg" to "°", "euro" to "€", "pound" to "£", "yen" to "¥",
    "cent" to "¢", "sect" to "§", "para" to "¶", "times" to "×", "divide" to "÷", "plusmn" to "±",
    "frac12" to "½", "frac14" to "¼", "frac34" to "¾", "hearts" to "♥", "rarr" to "→", "larr" to "←",
    "uarr" to "↑", "darr" to "↓", "iexcl" to "¡", "iquest" to "¿", "eacute" to "é", "egrave" to "è",
    "aacute" to "á", "agrave" to "à", "ntilde" to "ñ", "uuml" to "ü", "ouml" to "ö", "auml" to "ä",
    "ccedil" to "ç", "szlig" to "ß",
)

/**
 * The site's `htmlDecode(text)`: `text.replace(/&(#x[0-9a-f]+|#\d+|[a-z][a-z0-9]*);/gi, ...)`, scanned by hand
 * so it behaves the same on every platform. Unknown names and out-of-range numbers are left as written.
 */
internal fun htmlDecode(text: String): String {
    val first = text.indexOf('&')
    if (first < 0) return text
    val sb = StringBuilder(text.length).append(text, 0, first)
    var i = first
    val n = text.length
    while (i < n) {
        val c = text[i]
        if (c != '&') {
            sb.append(c)
            i++
            continue
        }
        val end = matchEntity(text, i + 1)
        if (end < 0) {
            sb.append('&')
            i++
            continue
        }
        val match = text.substring(i, end + 1) // "&...;"
        val body = text.substring(i + 1, end)
        sb.append(replacement(body) ?: match)
        i = end + 1
    }
    return sb.toString()
}

/** Index of the closing `;` if an entity starts at [from] (just after `&`), else -1. */
private fun matchEntity(text: String, from: Int): Int {
    val n = text.length
    if (from >= n) return -1
    val c = text[from]
    if (c == '#') {
        // #x[0-9a-f]+ first, then #\d+.
        if (from + 1 < n && (text[from + 1] == 'x' || text[from + 1] == 'X')) {
            var j = from + 2
            while (j < n && hexValue(text[j]) >= 0) j++
            if (j > from + 2 && j < n && text[j] == ';') return j
        }
        var j = from + 1
        while (j < n && text[j] in '0'..'9') j++
        return if (j > from + 1 && j < n && text[j] == ';') j else -1
    }
    if (c !in 'a'..'z' && c !in 'A'..'Z') return -1
    var j = from + 1
    while (j < n && (text[j] in 'a'..'z' || text[j] in 'A'..'Z' || text[j] in '0'..'9')) j++
    return if (j < n && text[j] == ';') j else -1
}

private fun replacement(body: String): String? {
    if (body[0] == '#') {
        val hex = body.length > 1 && (body[1] == 'x' || body[1] == 'X')
        val digits = if (hex) body.substring(2) else body.substring(1)
        val radix = if (hex) 16 else 10
        var value = 0L
        for (d in digits) {
            value = value * radix + hexValue(d)
            if (value > 0x10FFFF) return null
        }
        if (value <= 0) return null
        return StringBuilder(2).appendCodePointJs(value.toInt()).toString()
    }
    return NAMED_ENTITIES[body] ?: NAMED_ENTITIES[body.lowercase()]
}
