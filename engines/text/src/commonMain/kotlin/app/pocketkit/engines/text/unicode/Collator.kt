package app.pocketkit.engines.text.unicode

/**
 * A collator that orders strings like the site's `localeCompare` and `Intl.Collator` (ICU root
 * order for the default en-US locale), from a collation-element table derived from that ICU.
 *
 * Sensitivity: [Strength.Base] compares letters only (`sensitivity: "base"`), [Strength.Accent]
 * adds accents, [Strength.Tertiary] (the default) adds case and width. With [numeric], runs of
 * decimal digits compare by value and leading zeros are ignored, like `{ numeric: true }`.
 *
 * Simplifications: no canonical reordering of stacked combining marks, and Han characters
 * compare in code point order (ICU uses radical-stroke order, which differs for about 480 of the
 * 21,000 common ideographs; 0.3% of random Han word pairs in the fixtures compare differently).
 */
internal class Collator(private val strength: Strength = Strength.Tertiary, private val numeric: Boolean = false) :
    Comparator<String> {

    enum class Strength { Base, Accent, Tertiary }

    override fun compare(a: String, b: String): Int {
        if (a == b) return 0
        val ka = Keys.of(a, numeric)
        val kb = Keys.of(b, numeric)
        val levels = when (strength) {
            Strength.Base -> 1
            Strength.Accent -> 2
            Strength.Tertiary -> 3
        }
        for (level in 0 until levels) {
            val c = compareSeq(ka.level(level), kb.level(level))
            if (c != 0) return c
        }
        return 0
    }

    private fun compareSeq(a: IntList, b: IntList): Int {
        val n = minOf(a.size, b.size)
        for (i in 0 until n) {
            val x = a[i]
            val y = b[i]
            if (x != y) return if (x < y) -1 else 1
        }
        return a.size.compareTo(b.size)
    }

    /**
     * Thai, Lao, New Tai Lue and Tai Viet write some vowels before the consonant they follow in
     * speech; ICU's root collation (DUCET contractions) sorts such a vowel after that consonant.
     */
    private companion object {
        fun swapLeadingVowels(cps: IntArray) {
            var i = 0
            while (i + 1 < cps.size) {
                if (isLeadingVowel(cps[i]) && followsAsConsonant(cps[i], cps[i + 1])) {
                    val v = cps[i]
                    cps[i] = cps[i + 1]
                    cps[i + 1] = v
                    i += 2
                } else {
                    i++
                }
            }
        }

        private fun isLeadingVowel(cp: Int): Boolean =
            cp in 0x0E40..0x0E44 || cp in 0x0EC0..0x0EC4 || cp in 0x19B5..0x19B7 || cp == 0x19BA ||
                cp == 0xAAB5 || cp == 0xAAB6 || cp == 0xAAB9 || cp == 0xAABB || cp == 0xAABC

        private fun followsAsConsonant(vowel: Int, cp: Int): Boolean = when {
            vowel <= 0x0E44 -> cp in 0x0E01..0x0E2E
            vowel <= 0x0EC4 -> cp in 0x0E81..0x0EAE || cp in 0x0EDC..0x0EDF
            vowel <= 0x19BA -> cp in 0x1980..0x19AB
            else -> cp in 0xAA80..0xAAAF
        }
    }

    /** Sort keys of one string: primary, secondary and tertiary weight sequences (zeros skipped). */
    private class Keys(val primary: IntList, val secondary: IntList, val tertiary: IntList) {
        fun level(i: Int) = when (i) {
            0 -> primary
            1 -> secondary
            else -> tertiary
        }

        companion object {
            fun of(s: String, numeric: Boolean): Keys {
                val p = IntList()
                val sec = IntList()
                val ter = IntList()
                val cps = s.toCodePointArray()
                swapLeadingVowels(cps)
                var i = 0
                while (i < cps.size) {
                    if (numeric && Table.digitValue(cps[i]) >= 0) {
                        // A run of digits becomes one number: digit-group lead, count, digits.
                        var k = i
                        val digits = IntList()
                        while (k < cps.size) {
                            val d = Table.digitValue(cps[k])
                            if (d < 0) break
                            digits.add(d)
                            k++
                        }
                        var lead = 0
                        while (lead < digits.size - 1 && digits[lead] == 0) lead++
                        p.add(UnicodeData.COLLATION_ZERO_PRIMARY)
                        p.add(digits.size - lead)
                        for (j in lead until digits.size) p.add(digits[j] + 1)
                        sec.add(UnicodeData.COLLATION_COMMON)
                        ter.add(UnicodeData.COLLATION_COMMON)
                        i = k
                        continue
                    }
                    Table.elements(cps[i]) { a, b, c ->
                        if (a != 0) p.add(a)
                        if (b != 0) sec.add(b)
                        if (c != 0) ter.add(c)
                    }
                    i++
                }
                return Keys(p, sec, ter)
            }
        }
    }

    /** The decoded collation table. */
    private object Table {
        private const val COMMON = UnicodeData.COLLATION_COMMON
        private val cps: IntArray
        private val firstElement: IntArray // index into the element arrays
        private val elementCount: IntArray
        private val primaries: IntArray
        private val secondaries: IntArray
        private val tertiaries: IntArray
        private val digitZeros: IntArray
        private val hanStarts: IntArray
        private val hanEnds: IntArray

        init {
            val n = UnicodeData.COLLATION_COUNT
            cps = IntArray(n)
            firstElement = IntArray(n)
            elementCount = IntArray(n)
            val p = IntList()
            val s = IntList()
            val t = IntList()
            val r = Base32Reader(UnicodeData.collation())
            var cp = 0
            var prevP = 0
            for (i in 0 until n) {
                cp += r.next()
                cps[i] = cp
                val count = r.next()
                firstElement[i] = p.size
                elementCount[i] = count
                repeat(count) {
                    val v = r.next()
                    val flags = v and 7
                    val zig = v ushr 3
                    val delta = if (zig and 1 == 0) zig ushr 1 else -((zig + 1) ushr 1)
                    val primary = if (flags and 4 != 0) 0 else prevP + delta
                    if (primary != 0) prevP = primary
                    p.add(primary)
                    s.add(if (flags and 1 != 0) r.next() else COMMON)
                    t.add(if (flags and 2 != 0) r.next() else COMMON)
                }
            }
            primaries = p.toIntArray()
            secondaries = s.toIntArray()
            tertiaries = t.toIntArray()

            val dz = Base32Reader(UnicodeData.DIGIT_ZEROS)
            var z = 0
            digitZeros = IntArray(UnicodeData.DIGIT_ZERO_COUNT) { z += dz.next(); z }

            val hr = Base32Reader(UnicodeData.HAN_RANGES)
            hanStarts = IntArray(UnicodeData.HAN_COUNT)
            hanEnds = IntArray(UnicodeData.HAN_COUNT)
            var prev = 0
            for (i in 0 until UnicodeData.HAN_COUNT) {
                val start = prev + hr.next()
                val end = start + hr.next()
                hanStarts[i] = start
                hanEnds[i] = end
                prev = end
            }
        }

        /** 0–9 for a decimal digit of any script, else -1. */
        fun digitValue(cp: Int): Int {
            var lo = 0
            var hi = digitZeros.size - 1
            var found = -1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                if (digitZeros[mid] <= cp) {
                    found = mid
                    lo = mid + 1
                } else {
                    hi = mid - 1
                }
            }
            if (found < 0) return -1
            val d = cp - digitZeros[found]
            return if (d in 0..9) d else -1
        }

        /** Index of [cp] in the sorted code point list, or -1. */
        private fun indexOf(cp: Int): Int {
            var lo = 0
            var hi = cps.size - 1
            while (lo <= hi) {
                val mid = (lo + hi) ushr 1
                val v = cps[mid]
                when {
                    v < cp -> lo = mid + 1
                    v > cp -> hi = mid - 1
                    else -> return mid
                }
            }
            return -1
        }

        private fun isHan(cp: Int): Boolean {
            for (i in hanStarts.indices) if (cp >= hanStarts[i] && cp <= hanEnds[i]) return true
            return false
        }

        fun elements(cp: Int, emit: (Int, Int, Int) -> Unit) {
            if (cp in 0xAC00..0xD7A3) {
                // Hangul syllables collate as their jamo.
                val sIndex = cp - 0xAC00
                elements(0x1100 + sIndex / 588, emit)
                elements(0x1161 + (sIndex % 588) / 28, emit)
                val t = 0x11A7 + sIndex % 28
                if (t != 0x11A7) elements(t, emit)
                return
            }
            val i = indexOf(cp)
            if (i >= 0) {
                val first = firstElement[i]
                for (k in first until first + elementCount[i]) emit(primaries[k], secondaries[k], tertiaries[k])
                return
            }
            val base = if (isHan(cp)) UnicodeData.COLLATION_HAN_BASE else UnicodeData.COLLATION_UNASSIGNED_BASE
            emit(base + cp, COMMON, COMMON)
        }
    }
}

/** A growable int list without boxing. */
internal class IntList {
    private var data = IntArray(16)
    var size = 0
        private set

    fun add(v: Int) {
        if (size == data.size) data = data.copyOf(size * 2)
        data[size++] = v
    }

    operator fun get(i: Int): Int = data[i]

    fun toIntArray(): IntArray = data.copyOf(size)
}
