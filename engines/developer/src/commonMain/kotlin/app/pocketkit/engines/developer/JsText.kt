package app.pocketkit.engines.developer

/**
 * JavaScript's idea of whitespace: what `\s` matches and what `String.prototype.trim` removes.
 * Kotlin's `isWhitespace` differs (it includes U+001C–U+001F and leaves out U+FEFF), so the
 * ports use this set wherever the site uses `\s` or `trim()`.
 */
internal fun isJsWhitespace(c: Char): Boolean = when (c) {
    '\t', '\n', '\u000B', '\u000C', '\r', ' ', ' ', ' ',
    ' ', ' ', ' ', ' ', '　', '﻿',
    -> true
    else -> c in ' '..' '
}

/** `s.trim()` in JavaScript. */
internal fun String.jsTrim(): String {
    var start = 0
    var end = length
    while (start < end && isJsWhitespace(this[start])) start++
    while (end > start && isJsWhitespace(this[end - 1])) end--
    return substring(start, end)
}

/** `s.replace(/\s+/g, "")` in JavaScript. */
internal fun String.removeJsWhitespace(): String {
    if (none(::isJsWhitespace)) return this
    return buildString(length) { for (c in this@removeJsWhitespace) if (!isJsWhitespace(c)) append(c) }
}

/** Appends a Unicode code point as UTF-16 (`String.fromCodePoint`); surrogate code points stay lone. */
internal fun StringBuilder.appendCodePointJs(codePoint: Int): StringBuilder {
    if (codePoint < 0x10000) {
        append(codePoint.toChar())
    } else {
        val v = codePoint - 0x10000
        append((0xD800 + (v shr 10)).toChar())
        append((0xDC00 + (v and 0x3FF)).toChar())
    }
    return this
}

/**
 * Walks [text] by code point the way `for (const ch of text)` does: a valid surrogate pair is one
 * code point, a lone surrogate is reported as itself.
 */
internal inline fun forEachCodePoint(text: String, action: (codePoint: Int, start: Int, end: Int) -> Unit) {
    var i = 0
    val n = text.length
    while (i < n) {
        val c = text[i]
        if (c.isHighSurrogate() && i + 1 < n && text[i + 1].isLowSurrogate()) {
            val cp = 0x10000 + ((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00)
            action(cp, i, i + 2)
            i += 2
        } else {
            action(c.code, i, i + 1)
            i++
        }
    }
}

internal const val UPPER_HEX = "0123456789ABCDEF"

internal fun hexValue(c: Char): Int = when (c) {
    in '0'..'9' -> c - '0'
    in 'a'..'f' -> c - 'a' + 10
    in 'A'..'F' -> c - 'A' + 10
    else -> -1
}
