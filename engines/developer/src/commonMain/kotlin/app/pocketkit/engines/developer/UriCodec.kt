package app.pocketkit.engines.developer

/** JavaScript's `URIError: URI malformed`, from `encodeURI(Component)` and `decodeURIComponent`. */
internal class UriMalformedException : Exception("URI malformed")

/** The site's "Encode as" choice. [key] is the option value. */
internal enum class UrlEncodeMode(val key: String) {
    /** `encodeURIComponent`: for query values and path segments. */
    Component("component"),

    /** `encodeURI`: keeps `:/?#&` and the other URL delimiters. */
    Uri("uri"),

    /** `application/x-www-form-urlencoded`: `encodeURIComponent`, then `%20` becomes `+`. */
    Form("form");

    companion object {
        /** The site treats anything but "uri" and "form" as a component. */
        fun of(key: String): UrlEncodeMode = entries.firstOrNull { it.key == key } ?: Component
    }
}

/** The site's `urlEncode(text, mode)`. Throws [UriMalformedException] on a lone surrogate, as JavaScript does. */
internal fun urlEncode(text: String, mode: UrlEncodeMode): String = when (mode) {
    UrlEncodeMode.Uri -> JsUri.encode(text, keepReserved = true)
    UrlEncodeMode.Component -> JsUri.encode(text, keepReserved = false)
    UrlEncodeMode.Form -> JsUri.encode(text, keepReserved = false).replace("%20", "+")
}

/** The site's `urlDecode(text, plusAsSpace)`. Throws [UriMalformedException] on a malformed escape. */
internal fun urlDecode(text: String, plusAsSpace: Boolean): String =
    JsUri.decodeComponent(if (plusAsSpace) text.replace('+', ' ') else text)

/** ECMAScript's Encode and Decode abstract operations (ECMA-262 §19.2.6). */
internal object JsUri {
    /** Characters `encodeURIComponent` leaves alone. */
    private fun isUnreserved(c: Char): Boolean =
        c in 'A'..'Z' || c in 'a'..'z' || c in '0'..'9' || c in "-_.!~*'()"

    /** Extra characters `encodeURI` leaves alone. */
    private fun isReserved(c: Char): Boolean = c in ";/?:@&=+$,#"

    fun encode(text: String, keepReserved: Boolean): String {
        var sb: StringBuilder? = null
        val bytes = ByteSink(8)
        var i = 0
        val n = text.length
        while (i < n) {
            val c = text[i]
            if (isUnreserved(c) || (keepReserved && isReserved(c))) {
                sb?.append(c)
                i++
                continue
            }
            if (sb == null) sb = StringBuilder(n * 3).append(text, 0, i)
            val cp: Int
            if (c.isHighSurrogate()) {
                if (i + 1 >= n || !text[i + 1].isLowSurrogate()) throw UriMalformedException()
                cp = 0x10000 + ((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00)
                i += 2
            } else {
                if (c.isLowSurrogate()) throw UriMalformedException()
                cp = c.code
                i++
            }
            val start = bytes.size
            Utf8.appendCodePoint(bytes, cp)
            for (k in start until bytes.size) {
                val b = bytes[k]
                sb.append('%').append(UPPER_HEX[b shr 4]).append(UPPER_HEX[b and 0xF])
            }
        }
        return sb?.toString() ?: text
    }

    /** `decodeURIComponent`: every escape is decoded; a malformed escape or invalid UTF-8 throws. */
    fun decodeComponent(text: String): String {
        val first = text.indexOf('%')
        if (first < 0) return text
        val n = text.length
        val sb = StringBuilder(n).append(text, 0, first)
        var k = first
        while (k < n) {
            val c = text[k]
            if (c != '%') {
                sb.append(c)
                k++
                continue
            }
            if (k + 3 > n) throw UriMalformedException()
            val b = hexOctet(text, k + 1)
            k += 2
            if (b < 0x80) {
                sb.append(b.toChar())
            } else {
                val count = leadingOnes(b)
                if (count == 1 || count > 4) throw UriMalformedException()
                if (k + 3 * (count - 1) >= n) throw UriMalformedException()
                val octets = IntArray(count)
                octets[0] = b
                for (j in 1 until count) {
                    k++
                    if (text[k] != '%') throw UriMalformedException()
                    octets[j] = hexOctet(text, k + 1)
                    k += 2
                }
                sb.appendCodePointJs(decodeOneCodePoint(octets))
            }
            k++
        }
        return sb.toString()
    }

    private fun hexOctet(text: String, at: Int): Int {
        val hi = hexValue(text[at])
        val lo = hexValue(text[at + 1])
        if (hi < 0 || lo < 0) throw UriMalformedException()
        return hi * 16 + lo
    }

    private fun leadingOnes(b: Int): Int {
        var count = 0
        var mask = 0x80
        while (mask != 0 && b and mask != 0) {
            count++
            mask = mask shr 1
        }
        return count
    }

    /** "If Octets does not contain a valid UTF-8 encoding of a Unicode code point, throw a URIError." */
    private fun decodeOneCodePoint(octets: IntArray): Int {
        val bytes = ByteArray(octets.size) { octets[it].toByte() }
        // decodeStrict drops a leading BOM; EF BB BF is a valid encoding of U+FEFF here.
        if (octets.size == 3 && octets[0] == 0xEF && octets[1] == 0xBB && octets[2] == 0xBF) return 0xFEFF
        val decoded = Utf8.decodeStrict(bytes) ?: throw UriMalformedException()
        var cp = -1
        var count = 0
        forEachCodePoint(decoded) { point, _, _ ->
            cp = point
            count++
        }
        if (count != 1) throw UriMalformedException()
        return cp
    }
}
