package app.pocketkit.engines.data.csv

import kotlin.math.abs
import kotlin.math.floor

/**
 * `Date.parse` as V8 implements it (ES5 ISO strings, then V8's lenient legacy parser), and
 * `Date.prototype.toISOString`. The site uses it to recognise dates, sort and filter them, and
 * convert columns to ISO dates.
 *
 * Strings without a time zone are local time in the browser. Pocketkit treats local time as UTC,
 * so results equal the site running in a UTC time zone.
 */
internal object JsDate {
    private const val NONE = Int.MIN_VALUE
    private const val MAX_SIGNIFICANT_DIGITS = 9
    private const val MS_PER_DAY = 86_400_000.0
    private const val MAX_TIME_MS = 8.64e15
    private const val MAX_TIME_BEFORE_UTC_MS = 8.64e15 + 864_000_000.0

    fun parse(s: String): Double {
        val out = DoubleArray(OUTPUT_SIZE)
        if (!Parser(s).parse(out)) return Double.NaN
        val day = makeDay(out[YEAR], out[MONTH], out[DAY])
        val time = out[HOUR] * 3_600_000.0 + out[MINUTE] * 60_000.0 + out[SECOND] * 1000.0 + out[MILLISECOND]
        var date = makeDate(day, time)
        if (out[UTC_OFFSET].isNaN()) {
            if (date < -MAX_TIME_BEFORE_UTC_MS || date > MAX_TIME_BEFORE_UTC_MS) return Double.NaN
            // Local time is UTC.
        } else {
            date -= out[UTC_OFFSET] * 1000.0
            if (date < -MAX_TIME_MS || date > MAX_TIME_MS) return Double.NaN
        }
        return timeClip(date)
    }

    /** `new Date(ms).toISOString()` for a valid time value. */
    fun toIsoString(ms: Double): String {
        val days = floor(ms / MS_PER_DAY).toLong()
        val msOfDay = (ms - days * MS_PER_DAY).toLong()
        val (y, m, d) = civilFromDays(days)
        val year = when {
            y in 0..9999 -> y.toString().padStart(4, '0')
            y < 0 -> "-" + (-y).toString().padStart(6, '0')
            else -> "+" + y.toString().padStart(6, '0')
        }
        val h = msOfDay / 3_600_000
        val mi = msOfDay / 60_000 % 60
        val sec = msOfDay / 1000 % 60
        val milli = msOfDay % 1000
        return "$year-${two(m)}-${two(d)}T${two(h)}:${two(mi)}:${two(sec)}.${milli.toString().padStart(3, '0')}Z"
    }

    private fun two(v: Number) = v.toString().padStart(2, '0')

    /** Howard Hinnant's civil_from_days. */
    private fun civilFromDays(z0: Long): Triple<Long, Int, Int> {
        val z = z0 + 719468
        val era = (if (z >= 0) z else z - 146096) / 146097
        val doe = z - era * 146097
        val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
        val y = yoe + era * 400
        val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
        val mp = (5 * doy + 2) / 153
        val d = (doy - (153 * mp + 2) / 5 + 1).toInt()
        val m = (if (mp < 10) mp + 3 else mp - 9).toInt()
        return Triple(if (m <= 2) y + 1 else y, m, d)
    }

    private fun timeClip(t: Double): Double {
        if (!t.isFinite() || abs(t) > MAX_TIME_MS) return Double.NaN
        val i = if (t < 0) -floor(-t) else floor(t)
        return i + 0.0
    }

    private fun makeDate(day: Double, time: Double): Double {
        if (!day.isFinite() || !time.isFinite()) return Double.NaN
        if (time == 0.0 && day != 0.0) return day * MS_PER_DAY
        return time + day * MS_PER_DAY
    }

    private val daysBeforeMonth = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
    private val daysBeforeMonthLeap = intArrayOf(0, 31, 60, 91, 121, 152, 182, 213, 244, 274, 305, 335)

    /** V8's MakeDay. */
    private fun makeDay(year: Double, month: Double, date: Double): Double {
        if (!(year >= -1_000_000 && year <= 1_000_000) || !(month >= -10_000_000 && month <= 10_000_000) || !date.isFinite()) {
            return Double.NaN
        }
        var y = year.toInt()
        var m = month.toInt()
        y += m / 12
        m %= 12
        if (m < 0) {
            m += 12
            y -= 1
        }
        val yearDelta = 399999
        val baseDay = 365 * (1970 + yearDelta) + (1970 + yearDelta) / 4 - (1970 + yearDelta) / 100 + (1970 + yearDelta) / 400
        var dayFromYear = 365 * (y + yearDelta) + (y + yearDelta) / 4 - (y + yearDelta) / 100 + (y + yearDelta) / 400 - baseDay
        val leap = !((y % 4 != 0) || (y % 100 == 0 && y % 400 != 0))
        dayFromYear += if (leap) daysBeforeMonthLeap[m] else daysBeforeMonth[m]
        return (dayFromYear - 1).toDouble() + date
    }

    private const val YEAR = 0
    private const val MONTH = 1
    private const val DAY = 2
    private const val HOUR = 3
    private const val MINUTE = 4
    private const val SECOND = 5
    private const val MILLISECOND = 6
    private const val UTC_OFFSET = 7
    private const val OUTPUT_SIZE = 8

    // ---- tokens ----

    private enum class Tag { Invalid, Unknown, WhiteSpace, Number, Symbol, EndOfInput, Keyword }

    private enum class KeywordType { Invalid, MonthName, TimeZoneName, TimeSeparator, AmPm }

    private class Token(val tag: Tag, val value: Int = 0, val length: Int = 0, val keywordType: KeywordType = KeywordType.Invalid) {
        val isNumber get() = tag == Tag.Number
        val isKeyword get() = tag == Tag.Keyword
        val isEndOfInput get() = tag == Tag.EndOfInput
        val isWhiteSpace get() = tag == Tag.WhiteSpace
        val isInvalid get() = tag == Tag.Invalid
        fun isSymbol(c: Char) = tag == Tag.Symbol && value == c.code
        fun isFixedLengthNumber(n: Int) = tag == Tag.Number && length == n
        val isAsciiSign get() = tag == Tag.Symbol && (value == '-'.code || value == '+'.code)
        val asciiSign get() = 44 - value
        val isKeywordZ get() = tag == Tag.Keyword && keywordType == KeywordType.TimeZoneName && length == 1 && value == 0
    }

    private val endOfInput = Token(Tag.EndOfInput)
    private val invalid = Token(Tag.Invalid)

    private class KeywordEntry(val prefix: String, val type: KeywordType, val value: Int)

    private val keywords = listOf(
        KeywordEntry("jan", KeywordType.MonthName, 1), KeywordEntry("feb", KeywordType.MonthName, 2),
        KeywordEntry("mar", KeywordType.MonthName, 3), KeywordEntry("apr", KeywordType.MonthName, 4),
        KeywordEntry("may", KeywordType.MonthName, 5), KeywordEntry("jun", KeywordType.MonthName, 6),
        KeywordEntry("jul", KeywordType.MonthName, 7), KeywordEntry("aug", KeywordType.MonthName, 8),
        KeywordEntry("sep", KeywordType.MonthName, 9), KeywordEntry("oct", KeywordType.MonthName, 10),
        KeywordEntry("nov", KeywordType.MonthName, 11), KeywordEntry("dec", KeywordType.MonthName, 12),
        KeywordEntry("am\u0000", KeywordType.AmPm, 0), KeywordEntry("pm\u0000", KeywordType.AmPm, 12),
        KeywordEntry("ut\u0000", KeywordType.TimeZoneName, 0), KeywordEntry("utc", KeywordType.TimeZoneName, 0),
        KeywordEntry("z\u0000\u0000", KeywordType.TimeZoneName, 0), KeywordEntry("gmt", KeywordType.TimeZoneName, 0),
        KeywordEntry("cdt", KeywordType.TimeZoneName, -5), KeywordEntry("cst", KeywordType.TimeZoneName, -6),
        KeywordEntry("edt", KeywordType.TimeZoneName, -4), KeywordEntry("est", KeywordType.TimeZoneName, -5),
        KeywordEntry("mdt", KeywordType.TimeZoneName, -6), KeywordEntry("mst", KeywordType.TimeZoneName, -7),
        KeywordEntry("pdt", KeywordType.TimeZoneName, -7), KeywordEntry("pst", KeywordType.TimeZoneName, -8),
        KeywordEntry("t\u0000\u0000", KeywordType.TimeSeparator, 0),
    )

    /** V8 `IsWhiteSpace` (not line terminators). */
    private fun isWhiteSpaceChar(c: Int): Boolean = when (c) {
        0x09, 0x0B, 0x0C, 0x20, 0xA0, 0xFEFF, 0x1680, 0x202F, 0x205F, 0x3000 -> true
        else -> c in 0x2000..0x200A
    }

    private fun isWhiteSpaceOrLineTerminator(c: Int): Boolean =
        isWhiteSpaceChar(c) || c == 0x0A || c == 0x0D || c == 0x2028 || c == 0x2029

    /** Reads UTF-16 units; a NUL character ends the input, as in V8. */
    private class InputReader(private val s: String) {
        private var index = 0
        var ch: Int = 0
            private set

        init {
            next()
        }

        val position get() = index

        fun next() {
            ch = if (index < s.length) s[index].code else 0
            index++
        }

        fun readUnsignedNumeral(): Int {
            var n = 0
            var i = 0
            while (ch == '0'.code) next()
            while (isAsciiDigit) {
                if (i < MAX_SIGNIFICANT_DIGITS) n = n * 10 + ch - '0'.code
                i++
                next()
            }
            return n
        }

        fun readWord(prefix: IntArray): Int {
            var len = 0
            while (isAsciiAlphaOrAbove && !isWhiteSpaceChar(ch)) {
                if (len < prefix.size) prefix[len] = ch or 0x20
                next()
                len++
            }
            for (i in len until prefix.size) prefix[i] = 0
            return len
        }

        fun skip(c: Char): Boolean {
            if (ch == c.code) {
                next()
                return true
            }
            return false
        }

        fun skipWhiteSpace(): Boolean {
            if (isWhiteSpaceOrLineTerminator(ch)) {
                next()
                return true
            }
            return false
        }

        fun skipParentheses(): Boolean {
            if (ch != '('.code) return false
            var balance = 0
            do {
                if (ch == ')'.code) --balance else if (ch == '('.code) ++balance
                next()
            } while (balance > 0 && ch != 0)
            return true
        }

        val isEnd get() = ch == 0
        val isAsciiDigit get() = ch in '0'.code..'9'.code
        val isAsciiAlphaOrAbove get() = ch >= 'A'.code
    }

    private class Tokenizer(private val input: InputReader) {
        private var nextToken: Token = scan()

        fun next(): Token {
            val result = nextToken
            nextToken = scan()
            return result
        }

        fun peek(): Token = nextToken

        fun skipSymbol(c: Char): Boolean {
            if (nextToken.isSymbol(c)) {
                nextToken = scan()
                return true
            }
            return false
        }

        private fun scan(): Token {
            val prePos = input.position
            if (input.isEnd) return endOfInput
            if (input.isAsciiDigit) {
                val n = input.readUnsignedNumeral()
                return Token(Tag.Number, n, input.position - prePos)
            }
            for (c in charArrayOf(':', '-', '+', '.', ')')) if (input.skip(c)) return Token(Tag.Symbol, c.code, 1)
            if (input.isAsciiAlphaOrAbove && !isWhiteSpaceChar(input.ch)) {
                val buffer = IntArray(3)
                val length = input.readWord(buffer)
                val entry = lookup(buffer, length)
                return if (entry == null) {
                    Token(Tag.Keyword, 0, length, KeywordType.Invalid)
                } else {
                    Token(Tag.Keyword, entry.value, length, entry.type)
                }
            }
            if (input.skipWhiteSpace()) return Token(Tag.WhiteSpace, 0, input.position - prePos)
            if (input.skipParentheses()) return Token(Tag.Unknown)
            input.next()
            return Token(Tag.Unknown)
        }

        private fun lookup(prefix: IntArray, length: Int): KeywordEntry? {
            for (entry in keywords) {
                var j = 0
                while (j < 3 && prefix[j] == entry.prefix[j].code) j++
                if (j == 3 && (length <= 3 || entry.type == KeywordType.MonthName)) return entry
            }
            return null
        }
    }

    private class DayComposer {
        private val comp = IntArray(3)
        private var index = 0
        private var namedMonth = NONE
        var isIsoDate = false

        val isEmpty get() = index == 0

        fun add(n: Int): Boolean {
            if (index == 3) return false
            comp[index++] = n
            return true
        }

        fun setNamedMonth(n: Int) {
            namedMonth = n
        }

        fun write(out: DoubleArray): Boolean {
            if (index < 1) return false
            while (index < 3) comp[index++] = 1
            var year = 0
            val month: Int
            val day: Int
            if (namedMonth == NONE) {
                if (isIsoDate || (index == 3 && !isDay(comp[0]))) {
                    year = comp[0]
                    month = comp[1]
                    day = comp[2]
                } else {
                    month = comp[0]
                    day = comp[1]
                    if (index == 3) year = comp[2]
                }
            } else {
                month = namedMonth
                if (index == 1) {
                    day = comp[0]
                } else if (!isDay(comp[0])) {
                    year = comp[0]
                    day = comp[1]
                } else {
                    day = comp[0]
                    year = comp[1]
                }
            }
            if (!isIsoDate) {
                if (year in 0..49) year += 2000 else if (year in 50..99) year += 1900
            }
            if (!isMonth(month) || !isDay(day)) return false
            out[YEAR] = year.toDouble()
            out[MONTH] = (month - 1).toDouble()
            out[DAY] = day.toDouble()
            return true
        }

        companion object {
            fun isMonth(x: Int) = x in 1..12
            fun isDay(x: Int) = x in 1..31
        }
    }

    private class TimeComposer {
        private val comp = IntArray(4)
        private var index = 0
        private var hourOffset = NONE

        val isEmpty get() = index == 0

        fun isExpecting(n: Int): Boolean =
            (index == 1 && isMinute(n)) || (index == 2 && isSecond(n)) || (index == 3 && isMillisecond(n))

        fun add(n: Int): Boolean {
            if (index >= 4) return false
            comp[index++] = n
            return true
        }

        fun addFinal(n: Int): Boolean {
            if (!add(n)) return false
            while (index < 4) comp[index++] = 0
            return true
        }

        fun setHourOffset(n: Int) {
            hourOffset = n
        }

        fun write(out: DoubleArray): Boolean {
            while (index < 4) comp[index++] = 0
            var hour = comp[0]
            val minute = comp[1]
            val second = comp[2]
            val millisecond = comp[3]
            if (hourOffset != NONE) {
                if (hour !in 0..12) return false
                hour %= 12
                hour += hourOffset
            }
            if (!isHour(hour) || !isMinute(minute) || !isSecond(second) || !isMillisecond(millisecond)) {
                if (hour != 24 || minute != 0 || second != 0 || millisecond != 0) return false
            }
            out[HOUR] = hour.toDouble()
            out[MINUTE] = minute.toDouble()
            out[SECOND] = second.toDouble()
            out[MILLISECOND] = millisecond.toDouble()
            return true
        }

        companion object {
            fun isMinute(x: Int) = x in 0..59
            fun isHour(x: Int) = x in 0..23
            fun isSecond(x: Int) = x in 0..59
            fun isMillisecond(x: Int) = x in 0..999
        }
    }

    private class TimeZoneComposer {
        private var sign = NONE
        private var hour = NONE
        private var minute = NONE

        fun set(offsetInHours: Int) {
            sign = if (offsetInHours < 0) -1 else 1
            hour = offsetInHours * sign
            minute = 0
        }

        fun setSign(s: Int) {
            sign = if (s < 0) -1 else 1
        }

        fun setAbsoluteHour(h: Int) {
            hour = h
        }

        fun setAbsoluteMinute(m: Int) {
            minute = m
        }

        fun isExpecting(n: Int) = hour != NONE && minute == NONE && TimeComposer.isMinute(n)
        val isUtc get() = hour == 0 && minute == 0
        val isEmpty get() = hour == NONE

        fun write(out: DoubleArray): Boolean {
            if (sign != NONE) {
                if (hour == NONE) hour = 0
                if (minute == NONE) minute = 0
                val total = hour.toLong() * 3600 + minute.toLong() * 60
                if (total > 0x3FFFFFFF) return false
                out[UTC_OFFSET] = (if (sign < 0) -total else total).toDouble()
            } else {
                out[UTC_OFFSET] = Double.NaN
            }
            return true
        }
    }

    private fun readMilliseconds(token: Token): Int {
        var number = token.value
        var length = token.length
        if (length < 3) {
            if (length == 1) number *= 100 else if (length == 2) number *= 10
        } else if (length > 3) {
            if (length > MAX_SIGNIFICANT_DIGITS) length = MAX_SIGNIFICANT_DIGITS
            var factor = 1
            do {
                factor *= 10
                length--
            } while (length > 3)
            number /= factor
        }
        return number
    }

    private class Parser(s: String) {
        private val scanner = Tokenizer(InputReader(s))
        private val tz = TimeZoneComposer()
        private val time = TimeComposer()
        private val day = DayComposer()

        fun parse(out: DoubleArray): Boolean {
            val nextUnhandled = parseEs5DateTime()
            if (nextUnhandled.isInvalid) return false
            var hasReadNumber = !day.isEmpty
            var token = nextUnhandled
            while (!token.isEndOfInput) {
                if (token.isNumber) {
                    hasReadNumber = true
                    val n = token.value
                    if (scanner.skipSymbol(':')) {
                        if (scanner.skipSymbol(':')) {
                            if (!time.isEmpty) return false
                            time.add(n)
                            time.add(0)
                        } else {
                            if (!time.add(n)) return false
                            if (scanner.peek().isSymbol('.')) scanner.next()
                        }
                    } else if (scanner.skipSymbol('.') && time.isExpecting(n)) {
                        time.add(n)
                        if (!scanner.peek().isNumber) return false
                        val ms = readMilliseconds(scanner.next())
                        if (ms < 0) return false
                        time.addFinal(ms)
                    } else if (tz.isExpecting(n)) {
                        tz.setAbsoluteMinute(n)
                    } else if (time.isExpecting(n)) {
                        time.addFinal(n)
                        val peek = scanner.peek()
                        if (!peek.isEndOfInput && !peek.isWhiteSpace && !peek.isKeywordZ && !peek.isAsciiSign) return false
                    } else {
                        if (!day.add(n)) return false
                        scanner.skipSymbol('-')
                    }
                } else if (token.isKeyword) {
                    if (token.keywordType == KeywordType.AmPm && !time.isEmpty) {
                        time.setHourOffset(token.value)
                    } else if (token.keywordType == KeywordType.MonthName) {
                        day.setNamedMonth(token.value)
                        scanner.skipSymbol('-')
                    } else if (token.keywordType == KeywordType.TimeZoneName && hasReadNumber) {
                        tz.set(token.value)
                    } else {
                        if (hasReadNumber) return false
                        if (scanner.peek().isNumber) return false
                    }
                } else if (token.isAsciiSign && (tz.isUtc || !time.isEmpty)) {
                    tz.setSign(token.asciiSign)
                    var n = 0
                    var length = 0
                    if (scanner.peek().isNumber) {
                        val numberToken = scanner.next()
                        length = numberToken.length
                        n = numberToken.value
                    }
                    hasReadNumber = true
                    if (scanner.peek().isSymbol(':')) {
                        tz.setAbsoluteHour(n)
                        tz.setAbsoluteMinute(NONE)
                    } else if (length == 2 || length == 1) {
                        tz.setAbsoluteHour(n)
                        tz.setAbsoluteMinute(0)
                    } else if (length == 4 || length == 3) {
                        tz.setAbsoluteHour(n / 100)
                        tz.setAbsoluteMinute(n % 100)
                    } else {
                        return false
                    }
                } else if ((token.isAsciiSign || token.isSymbol(')')) && hasReadNumber) {
                    return false
                }
                token = scanner.next()
            }
            return day.write(out) && time.write(out) && tz.write(out)
        }

        private fun parseEs5DateTime(): Token {
            if (scanner.peek().isAsciiSign) {
                val signToken = scanner.next()
                if (!scanner.peek().isFixedLengthNumber(6)) return signToken
                val sign = signToken.asciiSign
                val year = scanner.next().value
                if (sign < 0 && year == 0) return signToken
                day.add(sign * year)
            } else if (scanner.peek().isFixedLengthNumber(4)) {
                day.add(scanner.next().value)
            } else {
                return scanner.next()
            }
            if (scanner.skipSymbol('-')) {
                if (!scanner.peek().isFixedLengthNumber(2) || !DayComposer.isMonth(scanner.peek().value)) return scanner.next()
                day.add(scanner.next().value)
                if (scanner.skipSymbol('-')) {
                    if (!scanner.peek().isFixedLengthNumber(2) || !DayComposer.isDay(scanner.peek().value)) return scanner.next()
                    day.add(scanner.next().value)
                }
            }
            if (!(scanner.peek().isKeyword && scanner.peek().keywordType == KeywordType.TimeSeparator)) {
                if (!scanner.peek().isEndOfInput) return scanner.next()
            } else {
                scanner.next()
                if (!scanner.peek().isFixedLengthNumber(2) || scanner.peek().value !in 0..24) return invalid
                val hourIs24 = scanner.peek().value == 24
                time.add(scanner.next().value)
                if (!scanner.skipSymbol(':')) return invalid
                if (!scanner.peek().isFixedLengthNumber(2) || !TimeComposer.isMinute(scanner.peek().value) ||
                    (hourIs24 && scanner.peek().value > 0)
                ) {
                    return invalid
                }
                time.add(scanner.next().value)
                if (scanner.skipSymbol(':')) {
                    if (!scanner.peek().isFixedLengthNumber(2) || !TimeComposer.isSecond(scanner.peek().value) ||
                        (hourIs24 && scanner.peek().value > 0)
                    ) {
                        return invalid
                    }
                    time.add(scanner.next().value)
                    if (scanner.skipSymbol('.')) {
                        if (!scanner.peek().isNumber || (hourIs24 && scanner.peek().value > 0)) return invalid
                        time.add(readMilliseconds(scanner.next()))
                    }
                }
                if (scanner.peek().isKeywordZ) {
                    scanner.next()
                    tz.set(0)
                } else if (scanner.peek().isSymbol('+') || scanner.peek().isSymbol('-')) {
                    tz.setSign(if (scanner.next().value == '+'.code) 1 else -1)
                    if (scanner.peek().isFixedLengthNumber(4)) {
                        val hourMin = scanner.next().value
                        val hour = hourMin / 100
                        val min = hourMin % 100
                        if (!TimeComposer.isHour(hour) || !TimeComposer.isMinute(min)) return invalid
                        tz.setAbsoluteHour(hour)
                        tz.setAbsoluteMinute(min)
                    } else {
                        if (!scanner.peek().isFixedLengthNumber(2) || !TimeComposer.isHour(scanner.peek().value)) return invalid
                        tz.setAbsoluteHour(scanner.next().value)
                        if (!scanner.skipSymbol(':')) return invalid
                        if (!scanner.peek().isFixedLengthNumber(2) || !TimeComposer.isMinute(scanner.peek().value)) return invalid
                        tz.setAbsoluteMinute(scanner.next().value)
                    }
                }
                if (!scanner.peek().isEndOfInput) return invalid
            }
            if (tz.isEmpty && time.isEmpty) tz.set(0)
            day.isIsoDate = true
            return endOfInput
        }
    }
}
