package app.pocketkit.engines.developer

import app.pocketkit.engine.ChoiceItem
import app.pocketkit.engine.Condition
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.JsNumbers
import app.pocketkit.engine.Notice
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

/**
 * Base64 text encoder and decoder: tools `base64` (`dir: encode`), `base64-decode` (`dir: decode`)
 * and, for now, the text half of `image-to-base64` (`tab: file`; the file tab is not ported yet).
 *
 * Matches the site's text tab: UTF-8 in and out, optional URL-safe output (base64url, no padding),
 * decoding that accepts data: URLs, whitespace, missing padding and URL-safe letters, and binary
 * results reported instead of shown.
 */
class Base64Engine : ToolEngine {
    override val implId: String = "base64"

    /** The file tab (image-to-base64) needs file input, which comes later; hide that tool until then. */
    override fun supports(preset: Preset): Boolean = preset.string("tab") != "file"

    override fun spec(preset: Preset): ToolSpec {
        val decoding = preset.string(DIR) == DECODE
        return ToolSpec(
            implId = implId,
            input = InputSpec.Text(
                placeholder = if (decoding) "Base64 or a data: URL to decode" else "Text to encode (UTF-8)",
                mono = decoding,
            ),
            options = listOf(
                OptionSpec.Choice(
                    key = DIR,
                    label = "Direction",
                    choices = listOf(ChoiceItem(ENCODE, "Encode"), ChoiceItem(DECODE, "Decode")),
                    default = ENCODE,
                ),
                OptionSpec.Toggle(
                    key = URL_SAFE,
                    label = "URL-safe",
                    default = false,
                    subtitle = "Uses - and _ instead of + and /, and drops the = padding",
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
        val format = if (decoding) TextFormat.Plain else TextFormat.Mono
        if (text.isEmpty()) return ToolResult.Text("", format)

        if (!decoding) {
            val encoded = Base64.encodeText(text, urlSafe = options.bool(URL_SAFE))
            return ToolResult.Text(encoded, format, Summary(detail = "Encoded locally"), fileName = "base64.txt")
        }

        val bytes = try {
            Base64.decodeToBytes(text)
        } catch (e: Base64Exception) {
            fail(ToolError.InvalidInput(e.message))
        }
        val decoded = Utf8.decodeStrict(bytes)
        if (decoded != null) {
            return ToolResult.Text(decoded, format, Summary(detail = "Decoded locally"), fileName = "decoded.txt")
        }
        // Not UTF-8 text: the site offers the bytes as a download and says what they look like.
        val mime = sniffMime(bytes) ?: Base64.dataUrlMime(text) ?: "application/octet-stream"
        val size = formatBytes(bytes.size.toLong())
        return ToolResult.Text(
            value = "",
            format = format,
            summary = Summary(
                detail = "Decoded $size of binary data",
                notice = Notice("The decoded data is binary ($mime, $size), not UTF-8 text.", Tone.Neutral),
            ),
        )
    }

    companion object {
        const val DIR = "dir"
        const val URL_SAFE = "urlSafe"
        const val ENCODE = "encode"
        const val DECODE = "decode"
    }
}

internal class Base64Exception(override val message: String) : Exception(message)

/** The site's Base64 helpers (`bytesToBase64`, `toUrlSafe`, `base64ToBytes`, `dataUrlMime`, `encodeText`). */
internal object Base64 {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    /** `btoa` over the bytes: standard alphabet with `=` padding. */
    fun encode(bytes: ByteArray): String {
        val sb = StringBuilder((bytes.size + 2) / 3 * 4)
        var i = 0
        while (i + 3 <= bytes.size) {
            val n = (bytes[i].toInt() and 0xFF shl 16) or (bytes[i + 1].toInt() and 0xFF shl 8) or (bytes[i + 2].toInt() and 0xFF)
            sb.append(ALPHABET[n shr 18]).append(ALPHABET[(n shr 12) and 63]).append(ALPHABET[(n shr 6) and 63]).append(ALPHABET[n and 63])
            i += 3
        }
        when (bytes.size - i) {
            1 -> {
                val n = bytes[i].toInt() and 0xFF shl 16
                sb.append(ALPHABET[n shr 18]).append(ALPHABET[(n shr 12) and 63]).append("==")
            }
            2 -> {
                val n = (bytes[i].toInt() and 0xFF shl 16) or (bytes[i + 1].toInt() and 0xFF shl 8)
                sb.append(ALPHABET[n shr 18]).append(ALPHABET[(n shr 12) and 63]).append(ALPHABET[(n shr 6) and 63]).append('=')
            }
        }
        return sb.toString()
    }

    /** `toUrlSafe(b64)`: `+` to `-`, `/` to `_`, trailing `=` removed. */
    fun toUrlSafe(base64: String): String =
        base64.replace('+', '-').replace('/', '_').trimEnd('=')

    fun encodeText(text: String, urlSafe: Boolean): String {
        val standard = encode(Utf8.encode(text))
        return if (urlSafe) toUrlSafe(standard) else standard
    }

    /** `base64ToBytes`: lenient about data: URLs, whitespace, URL-safe letters and padding; strict about everything else. */
    fun decodeToBytes(input: String): ByteArray {
        var t = input.jsTrim()
        // /^data:([^;,]*)(;[^,]*)?,/ always ends at the first comma.
        if (t.startsWith("data:")) {
            val comma = t.indexOf(',', 5)
            if (comma >= 0) t = t.substring(comma + 1)
        }
        t = t.removeJsWhitespace().replace('-', '+').replace('_', '/')
        val bad = t.firstOrNull { !isBase64Char(it) }
        if (bad != null) {
            throw Base64Exception(
                "Invalid character “$bad”. Base64 may only contain A–Z, a–z, 0–9, +, / (or - and _ for URL-safe) and = padding.",
            )
        }
        val body = t.trimEnd('=')
        if ('=' in body) throw Base64Exception("Padding (=) can only appear at the end.")
        if (body.length % 4 == 1) throw Base64Exception("The input length is not valid Base64, it may be truncated.")
        return decodeBody(body)
    }

    /** `atob` on unpadded, already-validated input. Leftover bits in the last character are ignored, as in browsers. */
    private fun decodeBody(body: String): ByteArray {
        val out = ByteArray(body.length * 3 / 4)
        var acc = 0
        var bits = 0
        var o = 0
        for (c in body) {
            acc = (acc shl 6) or sextet(c)
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out[o++] = (acc shr bits).toByte()
                acc = acc and ((1 shl bits) - 1)
            }
        }
        return if (o == out.size) out else out.copyOf(o)
    }

    private fun isBase64Char(c: Char): Boolean =
        c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c == '+' || c == '/' || c == '='

    private fun sextet(c: Char): Int = when (c) {
        in 'A'..'Z' -> c - 'A'
        in 'a'..'z' -> c - 'a' + 26
        in '0'..'9' -> c - '0' + 52
        '+' -> 62
        else -> 63
    }

    /** `dataUrlMime`: the type named by a leading `data:` URL, if any. */
    fun dataUrlMime(input: String): String? {
        val t = input.jsTrim()
        if (!t.startsWith("data:")) return null
        var end = 5
        while (end < t.length && t[end] != ';' && t[end] != ',') end++
        return if (end > 5) t.substring(5, end) else null
    }
}

private val BYTE_UNITS = listOf("B", "KB", "MB", "GB", "TB")

/** The site's `formatBytes(n)`: "1023 B", "1.5 KB", "150 KB", "1.0 MB". */
internal fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    var unit = 0
    var value = bytes.toDouble()
    while (value >= 1024 && unit < BYTE_UNITS.size - 1) {
        value /= 1024
        unit++
    }
    return JsNumbers.jsToFixed(value, if (value >= 100) 0 else 1) + " " + BYTE_UNITS[unit]
}

/** The site's `sniffSignature(bytes)?.mime`: file type from the first bytes. */
internal fun sniffMime(e: ByteArray): String? {
    fun at(i: Int): Int = if (i < e.size) e[i].toInt() and 0xFF else -1
    fun starts(vararg sig: Int, offset: Int = 0): Boolean {
        if (e.size < offset + sig.size) return false
        return sig.indices.all { at(offset + it) == sig[it] }
    }
    fun latin1(from: Int, to: Int): String = buildString {
        for (i in from until minOf(to, e.size)) append((e[i].toInt() and 0xFF).toChar())
    }

    if (starts(137, 80, 78, 71, 13, 10, 26, 10)) return "image/png"
    if (starts(255, 216, 255)) return "image/jpeg"
    if (latin1(0, 6) == "GIF87a" || latin1(0, 6) == "GIF89a") return "image/gif"
    if (latin1(0, 4) == "RIFF" && latin1(8, 12) == "WEBP") return "image/webp"
    if (latin1(4, 8) == "ftyp") {
        val brand = latin1(8, 12)
        if (brand == "avif" || brand == "avis") return "image/avif"
        if (brand in listOf("heic", "heix", "mif1", "msf1", "hevc")) return "image/heic"
    }
    if (starts(66, 77)) return "image/bmp"
    if (starts(73, 73, 42, 0) || starts(77, 77, 0, 42)) return "image/tiff"
    if (starts(0, 0, 1, 0)) return "image/x-icon"
    if (latin1(0, 5) == "%PDF-") return "application/pdf"
    if (starts(0, 1, 0, 0) || latin1(0, 4) == "true") return "font/ttf"
    if (latin1(0, 4) == "OTTO") return "font/otf"
    if (latin1(0, 4) == "wOFF") return "font/woff"
    if (latin1(0, 4) == "wOF2") return "font/woff2"
    if (starts(80, 75, 3, 4) || starts(80, 75, 5, 6)) return "application/zip"
    // `224 & undefined` is 0 in JavaScript, so a missing second byte never matches.
    val second = at(1).coerceAtLeast(0)
    if (latin1(0, 3) == "ID3" || (at(0) == 255 && (224 and second) == 224 && (6 and second) != 0)) return "audio/mpeg"
    if (latin1(0, 4) == "RIFF" && latin1(8, 12) == "WAVE") return "audio/wav"
    if (latin1(0, 4) == "fLaC") return "audio/flac"
    if (latin1(0, 4) == "OggS") return "audio/ogg"
    if (latin1(4, 8) == "ftyp") {
        val brand = latin1(8, 12)
        return when {
            brand.startsWith("M4A ") || brand.startsWith("M4B ") -> "audio/mp4"
            brand.startsWith("qt  ") -> "video/quicktime"
            else -> "video/mp4"
        }
    }
    if (starts(26, 69, 223, 163)) return "video/webm"
    if (latin1(0, 4) == "RIFF" && latin1(8, 11) == "AVI") return "video/x-msvideo"
    return null
}
