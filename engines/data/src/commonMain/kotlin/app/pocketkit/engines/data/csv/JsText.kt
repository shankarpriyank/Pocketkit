package app.pocketkit.engines.data.csv

import app.pocketkit.engine.JsNumbers
import kotlin.math.floor

/** JavaScript string and number rules the site relies on, so results match what V8 does. */
internal object JsText {

    /** `\s` and the characters `String.prototype.trim` removes. */
    fun isWhitespace(c: Char): Boolean = when (c) {
        '\t', '\n', '\u000B', '\u000C', '\r', ' ', ' ', ' ', ' ', ' ', ' ', ' ', '　', '﻿' -> true
        else -> c in ' '..' '
    }

    fun trim(s: String): String {
        var start = 0
        var end = s.length
        while (start < end && isWhitespace(s[start])) start++
        while (end > start && isWhitespace(s[end - 1])) end--
        return if (start == 0 && end == s.length) s else s.substring(start, end)
    }

    /** Lower-cases A–Z only, like a non-unicode `/i` comparison against ASCII words. */
    fun asciiLower(s: String): String {
        if (s.none { it in 'A'..'Z' }) return s
        val chars = s.toCharArray()
        for (i in chars.indices) if (chars[i] in 'A'..'Z') chars[i] = chars[i] + 32
        return chars.concatToString()
    }

    fun isAsciiDigit(c: Char): Boolean = c in '0'..'9'

    /** `\w` without the unicode flag. */
    fun isWordChar(c: Char): Boolean = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_'

    /** `Number(s)`: StringToNumber. */
    fun toNumber(input: String): Double {
        val s = trim(input)
        if (s.isEmpty()) return 0.0
        when (s) {
            "Infinity", "+Infinity" -> return Double.POSITIVE_INFINITY
            "-Infinity" -> return Double.NEGATIVE_INFINITY
        }
        if (s.length > 2 && s[0] == '0') {
            val radix = when (s[1]) {
                'x', 'X' -> 16
                'o', 'O' -> 8
                'b', 'B' -> 2
                else -> 0
            }
            if (radix != 0) return parseRadix(s.substring(2), radix)
        }
        return parseDecimal(s)
    }

    private fun parseRadix(digits: String, radix: Int): Double {
        var value = 0.0
        for (c in digits) {
            val d = when (c) {
                in '0'..'9' -> c - '0'
                in 'a'..'z' -> c - 'a' + 10
                in 'A'..'Z' -> c - 'A' + 10
                else -> return Double.NaN
            }
            if (d >= radix) return Double.NaN
            value = value * radix + d
        }
        return value
    }

    /** StrDecimalLiteral: sign, digits, optional fraction, optional exponent. Anything else is NaN. */
    private fun parseDecimal(s: String): Double {
        var i = 0
        val n = s.length
        val negative = s[0] == '-'
        if (s[0] == '+' || s[0] == '-') i++
        val intStart = i
        while (i < n && isAsciiDigit(s[i])) i++
        val intDigits = s.substring(intStart, i)
        var fracDigits = ""
        if (i < n && s[i] == '.') {
            i++
            val fracStart = i
            while (i < n && isAsciiDigit(s[i])) i++
            fracDigits = s.substring(fracStart, i)
        }
        if (intDigits.isEmpty() && fracDigits.isEmpty()) return Double.NaN
        var exponent = ""
        if (i < n && (s[i] == 'e' || s[i] == 'E')) {
            i++
            val expStart = i
            if (i < n && (s[i] == '+' || s[i] == '-')) i++
            val digitsStart = i
            while (i < n && isAsciiDigit(s[i])) i++
            if (i == digitsStart) return Double.NaN
            exponent = "e" + s.substring(expStart, i)
        }
        if (i != n) return Double.NaN
        val text = (if (negative) "-" else "") + intDigits.ifEmpty { "0" } + "." + fracDigits.ifEmpty { "0" } + exponent
        return text.toDouble()
    }

    /** `Math.round(x)`. */
    fun round(x: Double): Double {
        if (x.isNaN() || x.isInfinite()) return x
        val f = floor(x)
        return if (x - f >= 0.5) f + 1 else f
    }

    /** `String(x)`. */
    fun str(x: Double): String = JsNumbers.jsToString(x)

    /** `x.toLocaleString()` in en-US. */
    fun locale(x: Double): String = JsNumbers.jsToLocaleString(x)

    fun locale(x: Int): String = JsNumbers.jsToLocaleString(x.toLong())

    /** The site's `formatNumber(x, digits)`. */
    fun formatNumber(x: Double, maxFractionDigits: Int = 2): String =
        if (x.isFinite()) JsNumbers.jsToLocaleString(x, 0, maxFractionDigits) else "-"

    fun formatNumber(x: Int): String = JsNumbers.jsToLocaleString(x.toLong())

    /** The site's `formatPercent(x)`. */
    fun formatPercent(x: Double, digits: Int = 1): String =
        if (x.isFinite()) JsNumbers.jsToFixed(100 * x, digits) + "%" else "-"

    /** Iterates code points the way `for (const c of s)` does (lone surrogates come out alone). */
    inline fun forEachCodePoint(s: String, action: (start: Int, end: Int, codePoint: Int) -> Unit) {
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) {
                val cp = 0x10000 + ((c.code - 0xD800) shl 10) + (s[i + 1].code - 0xDC00)
                action(i, i + 2, cp)
                i += 2
            } else {
                action(i, i + 1, c.code)
                i++
            }
        }
    }
}

/** The site's rules for empty cells and numbers (helpers `a` and `l` in the csv worker). */
internal object CellRules {
    private val missingWords = setOf("na", "n/a", "null", "nan", "none", "-")

    /** Empty, or one of NA, N/A, null, NaN, none, "-" (any case, ignoring surrounding spaces). */
    fun isMissing(cell: String): Boolean = cell.isEmpty() || JsText.asciiLower(JsText.trim(cell)) in missingWords

    /** Trims, drops thousands separators (`,` before three digits and a word boundary), then `Number()`. */
    fun toNumber(cell: String): Double {
        val t = dropThousandsCommas(JsText.trim(cell))
        return if (t.isNotEmpty() && t.any { JsText.isAsciiDigit(it) }) JsText.toNumber(t) else Double.NaN
    }

    /** `s.replace(/,(?=\d{3}\b)/g, "")`. */
    private fun dropThousandsCommas(s: String): String {
        if (',' !in s) return s
        val sb = StringBuilder(s.length)
        for (i in s.indices) {
            if (s[i] == ',' && followedByThreeDigitsAndBoundary(s, i)) continue
            sb.append(s[i])
        }
        return sb.toString()
    }

    private fun followedByThreeDigitsAndBoundary(s: String, comma: Int): Boolean {
        if (comma + 3 >= s.length) return false
        for (k in 1..3) if (!JsText.isAsciiDigit(s[comma + k])) return false
        val after = comma + 4
        return after >= s.length || !JsText.isWordChar(s[after])
    }

    private val booleanWords = setOf("true", "false", "yes", "no", "y", "n", "t", "f")

    fun isBooleanWord(trimmed: String): Boolean = JsText.asciiLower(trimmed) in booleanWords
}
