package app.pocketkit.engines.utilities.qr

/** UTF-8 the way the browser does it, written out so JVM and iOS agree on unpaired surrogates. */
object Utf8 {
    /** Like `TextEncoder`: an unpaired surrogate becomes U+FFFD. */
    fun encode(text: String): ByteArray = encode(text, strict = false)!!

    /** Like `unescape(encodeURIComponent(text))`: null when the text has an unpaired surrogate. */
    fun encodeOrNull(text: String): ByteArray? = encode(text, strict = true)

    fun byteLength(text: String): Int = encode(text).size

    private fun encode(text: String, strict: Boolean): ByteArray? {
        val out = ByteArrayBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            var code = c.code
            if (c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
                code = 0x10000 + ((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00)
                i++
            } else if (c.isSurrogate()) {
                if (strict) return null
                code = 0xFFFD
            }
            when {
                code < 0x80 -> out.add(code)
                code < 0x800 -> {
                    out.add(0xC0 or (code shr 6))
                    out.add(0x80 or (code and 0x3F))
                }
                code < 0x10000 -> {
                    out.add(0xE0 or (code shr 12))
                    out.add(0x80 or ((code shr 6) and 0x3F))
                    out.add(0x80 or (code and 0x3F))
                }
                else -> {
                    out.add(0xF0 or (code shr 18))
                    out.add(0x80 or ((code shr 12) and 0x3F))
                    out.add(0x80 or ((code shr 6) and 0x3F))
                    out.add(0x80 or (code and 0x3F))
                }
            }
            i++
        }
        return out.toByteArray()
    }

    private class ByteArrayBuilder(capacity: Int) {
        private var bytes = ByteArray(maxOf(16, capacity))
        private var size = 0
        fun add(b: Int) {
            if (size == bytes.size) bytes = bytes.copyOf(bytes.size * 2)
            bytes[size++] = b.toByte()
        }
        fun toByteArray(): ByteArray = bytes.copyOf(size)
    }
}

/** Small pieces of JavaScript string behaviour the site relies on. */
internal object JsText {
    /** `String.prototype.trim`: ECMAScript WhiteSpace and LineTerminator only (not U+001C–U+001F or U+0085). */
    fun trim(s: String): String {
        var start = 0
        var end = s.length
        while (start < end && isJsWhitespace(s[start])) start++
        while (end > start && isJsWhitespace(s[end - 1])) end--
        return s.substring(start, end)
    }

    private fun isJsWhitespace(c: Char): Boolean = when (c) {
        '\u0009', '\u000A', '\u000B', '\u000C', '\u000D', ' ', ' ', ' ',
        ' ', ' ', ' ', ' ', '　', '﻿',
        -> true
        else -> c in ' '..' '
    }

    /** What `.` in a non-unicode JS regex refuses to match. */
    fun isLineTerminator(c: Char): Boolean = c == '\n' || c == '\r' || c == ' ' || c == ' '

    /** `/^prefix/i` without the `u` flag: only ASCII letters fold, so "ſ" is not "s" and "İ" is not "i". */
    fun startsWithIgnoreAsciiCase(s: String, prefix: String): Boolean {
        if (s.length < prefix.length) return false
        for (i in prefix.indices) {
            val a = s[i]
            val b = prefix[i]
            if (a != b && !(a.isAsciiLetter() && b.isAsciiLetter() && a.lowercaseChar() == b.lowercaseChar())) return false
        }
        return true
    }

    private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'

    /**
     * `new URLSearchParams(pairs).toString().replace(/\+/g, "%20")`: UTF-8 (unpaired surrogates as
     * U+FFFD), `*-._`, digits and ASCII letters kept, everything else %XX. The serializer writes
     * spaces as `+` and a real `+` as `%2B`, so the replace turns exactly the spaces into `%20`.
     */
    fun formEncodeWithPercent20(pairs: List<Pair<String, String>>): String =
        pairs.joinToString("&") { (name, value) -> "${formEncode(name)}=${formEncode(value)}" }

    private fun formEncode(s: String): String = buildString {
        for (byte in Utf8.encode(s)) {
            val b = byte.toInt() and 0xff
            val c = b.toChar()
            when {
                b == 0x20 -> append("%20")
                c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '*' || c == '-' || c == '.' || c == '_' -> append(c)
                else -> {
                    append('%')
                    append(HEX[b shr 4])
                    append(HEX[b and 0xF])
                }
            }
        }
    }

    private const val HEX = "0123456789ABCDEF"
}
