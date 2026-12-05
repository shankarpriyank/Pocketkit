package app.pocketkit.engines.utilities.units

import app.pocketkit.engine.JsNumbers
import kotlin.math.abs

/** How the site reads the value field and prints numbers. */
internal object UnitText {

    /**
     * The value field as the site reads it: commas are dropped, then JavaScript's `Number()`;
     * the value counts only when the field isn't blank and the number is finite.
     * Returns null when the site would say "Enter a number". Note that "," alone reads as 0, as on the site.
     */
    fun readValue(text: String): Double? {
        val number = jsNumber(text.replace(",", ""))
        return if (jsTrim(text).isNotEmpty() && number.isFinite()) number else null
    }

    /**
     * The site's number formatter: "-" for non-finite values, exponential with up to 7 significant
     * digits for very large or tiny values, otherwise 10 significant digits printed en-US with
     * up to 12 decimals ("16,404.19948", "0.000621371192").
     */
    fun format(x: Double): String {
        if (!x.isFinite()) return "-"
        if (x == 0.0) return "0"
        val magnitude = abs(x)
        return if (magnitude >= 1e15 || magnitude < 1e-9) {
            // The site uses x.toExponential(6). In these two ranges x.toPrecision(7) always picks the
            // exponential form and rounds the same way, so it prints exactly the same string.
            JsNumbers.jsToPrecision(x, 7).replaceFirst(TRAILING_ZEROS, "e")
        } else {
            JsNumbers.jsToLocaleString(JsNumbers.jsToPrecision(x, 10).toDouble(), maxFractionDigits = 12)
        }
    }

    private val TRAILING_ZEROS = Regex("""\.?0+e""")

    // ---- JavaScript's Number(string) ----

    /** JavaScript's `Number(text)`: decimal, `Infinity`, or 0x/0o/0b integers, surrounded by optional whitespace. */
    fun jsNumber(text: String): Double {
        val s = jsTrim(text)
        if (s.isEmpty()) return 0.0
        if (s.length > 2 && s[0] == '0') {
            val radix = when (s[1]) {
                'x', 'X' -> 16
                'o', 'O' -> 8
                'b', 'B' -> 2
                else -> 0
            }
            if (radix != 0) return parsePowerOfTwoRadix(s.substring(2), radix) ?: Double.NaN
        }
        val unsigned = if (s[0] == '+' || s[0] == '-') s.substring(1) else s
        val negative = s[0] == '-'
        if (unsigned == "Infinity") return if (negative) Double.NEGATIVE_INFINITY else Double.POSITIVE_INFINITY
        if (!DECIMAL.matches(unsigned)) return Double.NaN
        // The pattern only admits forms that Kotlin parses the same way, correctly rounded.
        val value = unsigned.toDouble()
        return if (negative) -value else value
    }

    /** StrUnsignedDecimalLiteral without Infinity: ASCII digits, optional fraction and exponent. */
    private val DECIMAL = Regex("""(?:[0-9]+(?:\.[0-9]*)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?""")

    /** JavaScript's `String.prototype.trim()`: WhiteSpace (including every Zs space) and LineTerminator. */
    fun jsTrim(text: String): String = text.trim { it.isJsWhitespace() }

    private fun Char.isJsWhitespace(): Boolean = when (this) {
        '\u0009', '\u000A', '\u000B', '\u000C', '\u000D', ' ', ' ', ' ',
        ' ', ' ', ' ', ' ', '　', '﻿',
        -> true
        else -> this in ' '..' '
    }

    /**
     * An unsigned integer in base 2, 8 or 16, rounded to the nearest double (ties to even),
     * as JavaScript does for `0x...`, `0o...` and `0b...`. Null if a digit is invalid.
     */
    private fun parsePowerOfTwoRadix(digits: String, radix: Int): Double? {
        val bitsPerDigit = when (radix) {
            16 -> 4
            8 -> 3
            else -> 1
        }
        val bits = BooleanArray(digits.length * bitsPerDigit)
        for ((i, ch) in digits.withIndex()) {
            val d = ch.digitToIntOrNull(radix) ?: return null
            if (ch !in '0'..'9' && ch.lowercaseChar() !in 'a'..'f') return null // ASCII digits only
            for (b in 0 until bitsPerDigit) {
                bits[i * bitsPerDigit + b] = (d shr (bitsPerDigit - 1 - b)) and 1 == 1
            }
        }
        val first = bits.indexOfFirst { it }
        if (first < 0) return 0.0
        val significant = bits.size - first
        if (significant <= 53) {
            var value = 0L
            for (i in first until bits.size) value = (value shl 1) or (if (bits[i]) 1L else 0L)
            return value.toDouble()
        }
        // Keep the top 53 bits, then round half to even using the next bit and any bit after it.
        var mantissa = 0L
        for (i in first until first + 53) mantissa = (mantissa shl 1) or (if (bits[i]) 1L else 0L)
        val roundBit = bits[first + 53]
        var sticky = false
        for (i in first + 54 until bits.size) if (bits[i]) { sticky = true; break }
        var shift = significant - 53
        if (roundBit && (sticky || mantissa and 1L == 1L)) {
            mantissa++
            if (mantissa == 1L shl 53) {
                mantissa = 1L shl 52
                shift++
            }
        }
        if (shift > 1023) return Double.POSITIVE_INFINITY
        return mantissa.toDouble() * Double.fromBits((shift + 1023).toLong() shl 52)
    }
}
