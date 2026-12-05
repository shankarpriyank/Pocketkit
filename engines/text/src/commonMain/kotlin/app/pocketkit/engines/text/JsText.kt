package app.pocketkit.engines.text

import app.pocketkit.engines.text.unicode.charCount
import app.pocketkit.engines.text.unicode.cpAt

/** Small JavaScript string behaviours the ported tools rely on. */
internal object JsText {
    /** JS `\s` and the characters `String.prototype.trim` removes (WhiteSpace + LineTerminator). */
    fun isWhitespace(c: Char): Boolean = when (c) {
        '\t', '\n', '\u000B', '\u000C', '\r', ' ', ' ', ' ', ' ', ' ', ' ', ' ', '　', '﻿' -> true
        else -> c in ' '..' '
    }

    /** The JS `\s` class, for use inside Kotlin regex character classes. */
    const val WHITESPACE_CLASS = "\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"

    /** `s.trim()` */
    fun trim(s: String): String {
        var start = 0
        var end = s.length
        while (start < end && isWhitespace(s[start])) start++
        while (end > start && isWhitespace(s[end - 1])) end--
        return s.substring(start, end)
    }

    /** `s.trimEnd()` */
    fun trimEnd(s: String): String {
        var end = s.length
        while (end > 0 && isWhitespace(s[end - 1])) end--
        return s.substring(0, end)
    }

    /** `s.trimStart()` */
    fun trimStart(s: String): String {
        var start = 0
        while (start < s.length && isWhitespace(s[start])) start++
        return s.substring(start)
    }

    /** `s.replace(/\s+/g, "")` */
    fun removeWhitespace(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) if (!isWhitespace(c)) sb.append(c)
        return sb.toString()
    }

    /** `new TextEncoder().encode(s).length`: lone surrogates count as U+FFFD (3 bytes). */
    fun utf8Length(s: String): Int {
        var n = 0
        var i = 0
        while (i < s.length) {
            val cp = s.cpAt(i)
            n += when {
                cp < 0x80 -> 1
                cp < 0x800 -> 2
                cp < 0x10000 -> 3
                else -> 4
            }
            i += charCount(cp)
        }
        return n
    }

    /** `s.split(/\r?\n/)` */
    fun splitLines(s: String): List<String> {
        val out = ArrayList<String>()
        var start = 0
        var i = 0
        while (i < s.length) {
            if (s[i] == '\n') {
                val end = if (i > start && s[i - 1] == '\r') i - 1 else i
                out.add(s.substring(start, end))
                start = i + 1
            }
            i++
        }
        out.add(s.substring(start))
        return out
    }

    /** True when every char is an ASCII digit and there is at least one (`/^\d+$/`). */
    fun isAsciiDigits(s: String): Boolean = s.isNotEmpty() && s.all { it in '0'..'9' }
}
