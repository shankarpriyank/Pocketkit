package app.pocketkit.engines.data.formatters

/** JavaScript's WhiteSpace and LineTerminator set, used by `\s` in regexes and by `String.prototype.trim`. */
internal fun Char.isJsWhitespace(): Boolean = when (this) {
    '\t', '\n', '\u000B', '\u000C', '\r', ' ', ' ', ' ', ' ', ' ', ' ', ' ', '　', '﻿' -> true
    else -> this in ' '..' '
}

/** `String.prototype.trim`. */
internal fun String.jsTrim(): String {
    var start = 0
    var end = length
    while (start < end && this[start].isJsWhitespace()) start++
    while (end > start && this[end - 1].isJsWhitespace()) end--
    return substring(start, end)
}

/** Bytes in UTF-8, like `new TextEncoder().encode(text).length` (lone surrogates become U+FFFD, 3 bytes). */
internal fun String.utf8Length(): Long {
    var bytes = 0L
    var i = 0
    while (i < length) {
        val c = this[i]
        when {
            c.code < 0x80 -> bytes += 1
            c.code < 0x800 -> bytes += 2
            c.isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate() -> {
                bytes += 4
                i++
            }
            else -> bytes += 3
        }
        i++
    }
    return bytes
}

/** 1-based line and column of a UTF-16 offset, counting only `\n` as a line break (the site's helper). */
internal fun lineAndColumn(text: String, offset: Int): Pair<Int, Int> {
    var line = 1
    var lastBreak = -1
    var i = 0
    while (i < offset && i < text.length) {
        if (text[i] == '\n') {
            line++
            lastBreak = i
        }
        i++
    }
    return line to (offset - lastBreak)
}

/** Lines in a text as an editor numbers them; a final line break does not start a new line. */
internal fun countLines(text: String): Int {
    if (text.isEmpty()) return 0
    var lines = 1
    for (c in text) if (c == '\n') lines++
    if (text.endsWith('\n')) lines--
    return lines
}
