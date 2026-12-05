package app.pocketkit.engine

import kotlin.math.abs

/**
 * Number formatting that matches JavaScript exactly, so ported tools print what the site prints.
 *
 * - [jsToString] is `String(x)` / `x.toString()`.
 * - [jsToFixed] is `x.toFixed(digits)`: rounds the exact binary value, so `(1.005).toFixed(2)` is `"1.00"`.
 * - [jsToLocaleString] is `x.toLocaleString("en-US", { minimumFractionDigits, maximumFractionDigits })`:
 *   rounds the shortest decimal form half away from zero, with comma grouping.
 */
object JsNumbers {

    fun jsToString(x: Double): String {
        if (x.isNaN()) return "NaN"
        if (x == Double.POSITIVE_INFINITY) return "Infinity"
        if (x == Double.NEGATIVE_INFINITY) return "-Infinity"
        if (x == 0.0) return "0"
        val negative = x < 0
        val (digits, pointPos) = shortestDigits(abs(x))
        val body = layoutJs(digits, pointPos)
        return if (negative) "-$body" else body
    }

    fun jsToString(x: Long): String = x.toString()

    fun jsToFixed(x: Double, digits: Int): String {
        require(digits in 0..100)
        if (x.isNaN()) return "NaN"
        if (abs(x) >= 1e21 || x.isInfinite()) return jsToString(x)
        val negative = x < 0
        val (intPart, fracPart) = exactDecimal(abs(x))
        val rounded = roundDecimal(intPart, fracPart, digits, halfUp = true)
        val text = if (digits == 0) rounded.first else rounded.first + "." + rounded.second
        // JS keeps the sign of negative numbers that round to zero, e.g. (-0.0001).toFixed(2) is "-0.00".
        return if (negative) "-$text" else text
    }

    fun jsToLocaleString(x: Double, minFractionDigits: Int = 0, maxFractionDigits: Int = 3, grouping: Boolean = true): String {
        if (x.isNaN()) return "NaN"
        if (x == Double.POSITIVE_INFINITY) return "∞"
        if (x == Double.NEGATIVE_INFINITY) return "-∞"
        val negative = x < 0 || (x == 0.0 && 1.0 / x < 0)
        val (digits, pointPos) = if (x == 0.0) "0" to 1 else shortestDigits(abs(x))
        val (intPart, fracPart) = splitDigits(digits, pointPos)
        val (roundedInt, roundedFrac) = roundDecimal(intPart, fracPart, maxFractionDigits, halfUp = true)
        var frac = roundedFrac.trimEnd('0')
        while (frac.length < minFractionDigits) frac += "0"
        val intText = if (grouping) group(roundedInt) else roundedInt
        val text = if (frac.isEmpty()) intText else "$intText.$frac"
        // Intl keeps the sign of negative values that round to zero: (-0.0001).toLocaleString() is "-0".
        return if (negative) "-$text" else text
    }

    fun jsToLocaleString(x: Long, grouping: Boolean = true): String {
        val text = abs(x).toString()
        val grouped = if (grouping) group(text) else text
        return if (x < 0) "-$grouped" else grouped
    }

    /** `x.toPrecision(p)`. */
    fun jsToPrecision(x: Double, precision: Int): String {
        require(precision in 1..100)
        if (x.isNaN()) return "NaN"
        if (x.isInfinite()) return jsToString(x)
        if (x == 0.0) return if (precision == 1) "0" else "0." + "0".repeat(precision - 1)
        val negative = x < 0
        val (intPart, fracPart) = exactDecimal(abs(x))
        val all = (intPart.trimStart('0') + fracPart)
        // Position of the first significant digit relative to the decimal point.
        val firstSig: Int
        val sigDigits: String
        if (intPart.trimStart('0').isNotEmpty()) {
            firstSig = intPart.trimStart('0').length // e = firstSig - 1
            sigDigits = all
        } else {
            val leadingZeros = fracPart.indexOfFirst { it != '0' }
            firstSig = -leadingZeros
            sigDigits = fracPart.substring(leadingZeros)
        }
        // Round sigDigits to `precision` digits, half up.
        var head = sigDigits.take(precision).padEnd(precision, '0')
        var e = firstSig - 1
        val next = sigDigits.getOrNull(precision)
        if (next != null && next >= '5') {
            val bumped = incrementDigits(head)
            if (bumped.length > precision) {
                head = bumped.take(precision)
                e += 1
            } else {
                head = bumped
            }
        }
        val body = if (e < -6 || e >= precision) {
            val mantissa = if (precision == 1) head else head[0] + "." + head.substring(1)
            mantissa + "e" + (if (e >= 0) "+" else "-") + abs(e)
        } else if (e >= 0) {
            val intDigits = head.take(e + 1)
            val rest = head.substring(e + 1)
            if (rest.isEmpty()) intDigits else "$intDigits.$rest"
        } else {
            "0." + "0".repeat(-e - 1) + head
        }
        return if (negative) "-$body" else body
    }

    // ---- internals ----

    /** Shortest round-trip digits of a positive finite double, and the decimal point position: value = 0.d1d2... × 10^pointPos. */
    internal fun shortestDigits(x: Double): Pair<String, Int> {
        val (digits, pointPos) = platformDigits(x)
        // Android's Double.toString isn't always shortest (1e23 prints as 9.999999999999999E22).
        // When it gives 16 or 17 digits, find the shortest digits that read back as the same double,
        // rounding the exact value, which is what JavaScript's Number#toString does.
        if (digits.length >= 16) return searchShortest(x) ?: (digits to pointPos)
        return digits to pointPos
    }

    private fun searchShortest(x: Double): Pair<String, Int>? {
        val (intPart, fracPart) = exactDecimal(x)
        val intDigits = intPart.trimStart('0')
        val all: String
        val firstPos: Int // decimal point position for "0.d1d2..." form
        if (intDigits.isNotEmpty()) {
            all = intDigits + fracPart
            firstPos = intDigits.length
        } else {
            val zeros = fracPart.indexOfFirst { it != '0' }
            if (zeros < 0) return null
            all = fracPart.substring(zeros)
            firstPos = -zeros
        }
        for (p in 1..17) {
            var head = all.take(p).padEnd(p, '0')
            var pos = firstPos
            if ((all.getOrNull(p) ?: '0') >= '5') {
                val bumped = incrementDigits(head)
                if (bumped.length > p) {
                    head = bumped.take(p)
                    pos += 1
                } else {
                    head = bumped
                }
            }
            val candidate = "0.${head}E$pos".toDouble()
            if (candidate == x) {
                val trimmed = head.trimEnd('0')
                return (trimmed.ifEmpty { "0" }) to pos
            }
        }
        return null
    }

    /** Digits and point position from the platform's Double.toString, normalised. */
    private fun platformDigits(x: Double): Pair<String, Int> {
        val s = x.toString()
        val mantissa: String
        val exponent: Int
        val eIndex = s.indexOfFirst { it == 'E' || it == 'e' }
        if (eIndex >= 0) {
            mantissa = s.substring(0, eIndex)
            exponent = s.substring(eIndex + 1).toInt()
        } else {
            mantissa = s
            exponent = 0
        }
        val dot = mantissa.indexOf('.')
        val intDigits = if (dot >= 0) mantissa.substring(0, dot) else mantissa
        val fracDigits = if (dot >= 0) mantissa.substring(dot + 1) else ""
        var digits = intDigits + fracDigits
        var pointPos = intDigits.length + exponent
        val leading = digits.indexOfFirst { it != '0' }
        digits = digits.substring(leading)
        pointPos -= leading
        digits = digits.trimEnd('0')
        if (digits.isEmpty()) return "0" to 1
        // Java always prints two digits ("4.9E-324") where a single digit may already round-trip ("5e-324").
        if (digits.length == 2) {
            val twoDigits = digits.toInt()
            val first = digits[0].digitToInt()
            val best = listOf(first, first + 1)
                .filter { c -> if (c == 10) "1E$pointPos".toDouble() == x else "${c}E${pointPos - 1}".toDouble() == x }
                .minByOrNull { abs(it * 10 - twoDigits) } // JS picks the round-tripping digit closest to the value.
            if (best == 10) return "1" to pointPos + 1
            if (best != null) return best.toString() to pointPos
        }
        return digits to pointPos
    }

    private fun layoutJs(s: String, n: Int): String {
        val k = s.length
        return when {
            n in k..21 -> s + "0".repeat(n - k)
            n in 1..21 -> s.substring(0, n) + "." + s.substring(n)
            n in -5..0 -> "0." + "0".repeat(-n) + s
            else -> {
                val e = n - 1
                val sign = if (e >= 0) "+" else "-"
                if (k == 1) "${s}e$sign${abs(e)}" else "${s[0]}.${s.substring(1)}e$sign${abs(e)}"
            }
        }
    }

    private fun splitDigits(digits: String, pointPos: Int): Pair<String, String> = when {
        pointPos <= 0 -> "0" to ("0".repeat(-pointPos) + digits)
        pointPos >= digits.length -> (digits + "0".repeat(pointPos - digits.length)) to ""
        else -> digits.substring(0, pointPos) to digits.substring(pointPos)
    }

    /** Rounds intPart.fracPart to [digits] fraction digits. Returns the new integer and fraction strings. */
    private fun roundDecimal(intPart: String, fracPart: String, digits: Int, halfUp: Boolean): Pair<String, String> {
        val padded = fracPart.padEnd(digits, '0')
        val keep = padded.take(digits)
        val next = padded.getOrNull(digits)
        val roundUp = next != null && halfUp && next >= '5'
        if (!roundUp) return intPart.ifEmpty { "0" } to keep
        val combined = incrementDigits(intPart.ifEmpty { "0" } + keep)
        val newInt = combined.substring(0, combined.length - digits)
        val newFrac = combined.substring(combined.length - digits)
        return newInt.ifEmpty { "0" } to newFrac
    }

    private fun incrementDigits(s: String): String {
        val chars = s.toCharArray()
        var i = chars.size - 1
        while (i >= 0) {
            if (chars[i] == '9') {
                chars[i] = '0'
                i--
            } else {
                chars[i] = chars[i] + 1
                return chars.concatToString()
            }
        }
        return "1" + chars.concatToString()
    }

    private fun group(intDigits: String): String {
        val sb = StringBuilder()
        val len = intDigits.length
        for (i in intDigits.indices) {
            if (i > 0 && (len - i) % 3 == 0) sb.append(',')
            sb.append(intDigits[i])
        }
        return sb.toString()
    }

    /** The exact decimal expansion of a positive finite double: integer digits and all fraction digits. */
    internal fun exactDecimal(x: Double): Pair<String, String> {
        val bits = x.toRawBits()
        val exponentBits = ((bits ushr 52) and 0x7ff).toInt()
        val fraction = bits and 0xfffffffffffffL
        val mantissa: Long
        val e: Int
        if (exponentBits == 0) {
            mantissa = fraction
            e = -1074
        } else {
            mantissa = fraction or (1L shl 52)
            e = exponentBits - 1075
        }
        if (mantissa == 0L) return "0" to ""
        val big = BigDecimalDigits.fromLong(mantissa)
        return if (e >= 0) {
            var remaining = e
            while (remaining > 0) {
                val step = minOf(remaining, 30)
                big.multiply(1 shl step)
                remaining -= step
            }
            big.toDecimalString() to ""
        } else {
            // m × 2^e = m × 5^k / 10^k with k = -e.
            val k = -e
            var remaining = k
            while (remaining > 0) {
                val step = minOf(remaining, 13) // 5^13 fits in an Int.
                var p = 1
                repeat(step) { p *= 5 }
                big.multiply(p)
                remaining -= step
            }
            val digits = big.toDecimalString()
            if (digits.length > k) {
                digits.substring(0, digits.length - k) to digits.substring(digits.length - k)
            } else {
                "0" to digits.padStart(k, '0')
            }
        }
    }

    /** A tiny unsigned big integer in base 10^9, enough for exact double expansion. */
    private class BigDecimalDigits private constructor(private val limbs: MutableList<Long>) {
        fun multiply(factor: Int) {
            var carry = 0L
            for (i in limbs.indices) {
                val v = limbs[i] * factor + carry
                limbs[i] = v % BASE
                carry = v / BASE
            }
            while (carry > 0) {
                limbs.add(carry % BASE)
                carry /= BASE
            }
        }

        fun toDecimalString(): String {
            val sb = StringBuilder()
            sb.append(limbs.last())
            for (i in limbs.size - 2 downTo 0) sb.append(limbs[i].toString().padStart(9, '0'))
            return sb.toString()
        }

        companion object {
            const val BASE = 1_000_000_000L
            fun fromLong(value: Long): BigDecimalDigits {
                val limbs = mutableListOf<Long>()
                var v = value
                if (v == 0L) limbs.add(0)
                while (v > 0) {
                    limbs.add(v % BASE)
                    v /= BASE
                }
                return BigDecimalDigits(limbs)
            }
        }
    }
}
