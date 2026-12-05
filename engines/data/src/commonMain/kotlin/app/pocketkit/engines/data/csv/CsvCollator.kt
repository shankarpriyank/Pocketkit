package app.pocketkit.engines.data.csv

/**
 * `new Intl.Collator(undefined, { numeric: true, sensitivity: "base" }).compare` for en-US, which the
 * site uses to sort text columns and order line-chart labels.
 *
 * Case and accents are ignored, digit runs compare as numbers, and spaces and punctuation count
 * (ICU's non-ignorable default). Ranks come from [CollationTable], generated from ICU for
 * ASCII, Latin, Greek, Cyrillic, common punctuation and symbols. Other letters sort after Latin by
 * code point and other symbols just before currency signs, which only approximates ICU.
 */
internal object CsvCollator : Comparator<String> {
    private const val SUB = 0x110000L

    private val ranks: Map<Int, Int> by lazy {
        val map = HashMap<Int, Int>(4096)
        for (run in CollationTable.RANKS.split(',')) {
            val parts = run.split('.')
            val cp = parts[0].toInt(36)
            val rank = parts[1].toInt(36)
            val length = parts[2].toInt(36)
            val step = parts[3].toInt()
            for (i in 0 until length) map[cp + i] = rank + i * step
        }
        map
    }

    private val expansions: Map<Int, String> by lazy {
        CollationTable.EXPANSIONS.split(',').associate { entry ->
            val dot = entry.indexOf('.')
            entry.substring(0, dot).toInt(36) to entry.substring(dot + 1)
        }
    }

    private val ignorable: List<IntRange> by lazy {
        CollationTable.IGNORABLE.split(',').map { entry ->
            val (from, to) = entry.split('.')
            from.toInt(36)..to.toInt(36)
        }
    }

    private fun isIgnorable(cp: Int): Boolean {
        if (cp < 0x20 && cp !in 0x09..0x0D) return true
        if (cp in 0x7F..0x9F && cp != 0x85) return true
        if (cp in 0x300..0x36F || cp in 0x1AB0..0x1AFF || cp in 0x1DC0..0x1DFF || cp in 0x20D0..0x20FF ||
            cp in 0xFE20..0xFE2F || cp in 0xFE00..0xFE0F || cp in 0xE0100..0xE01EF || cp == 0xFEFF || cp in 0xE0000..0xE007F
        ) {
            return true
        }
        return ignorable.any { cp in it }
    }

    /** A primary key: a weight, or a number given as its digits without leading zeros. */
    internal class Key(val weight: Long, val digits: String?)

    private fun keys(s: String): List<Key> {
        val out = ArrayList<Key>(s.length)
        var digits: StringBuilder? = null
        fun flush() {
            val d = digits ?: return
            var start = 0
            while (start < d.length - 1 && d[start] == '0') start++
            out.add(Key(0, d.substring(start)))
            digits = null
        }
        fun push(cp: Int) {
            if (cp <= 0xFFFF && cp.toChar().isDigit()) {
                (digits ?: StringBuilder().also { digits = it }).append(cp.toChar().digitToInt())
                return
            }
            val expansion = expansions[cp]
            if (expansion != null) {
                for (c in expansion) push(c.code)
                return
            }
            val rank = ranks[cp]
            if (rank != null) {
                flush()
                out.add(Key(rank * SUB, null))
                return
            }
            if (isIgnorable(cp)) return
            flush()
            val weight = when {
                cp <= 0xFFFF && cp.toChar().isLetter() -> (CollationTable.MAX_RANK + 1) * SUB + cp
                cp <= 0xFFFF && cp.toChar().isWhitespace() -> CollationTable.SPACE_RANK * SUB
                else -> (CollationTable.DOLLAR_RANK - 1) * SUB + cp + 1
            }
            out.add(Key(weight, null))
        }
        JsText.forEachCodePoint(s) { _, _, cp -> push(cp) }
        flush()
        return out
    }

    /** A precomputed key, so sorting many rows builds each string's key once. */
    class SortKey internal constructor(private val keys: List<Key>) : Comparable<SortKey> {
        override fun compareTo(other: SortKey): Int = compareKeys(keys, other.keys)
    }

    fun sortKey(s: String): SortKey = SortKey(keys(s))

    override fun compare(a: String, b: String): Int = if (a == b) 0 else compareKeys(keys(a), keys(b))

    private fun compareKeys(ka: List<Key>, kb: List<Key>): Int {
        val n = minOf(ka.size, kb.size)
        for (i in 0 until n) {
            val x = ka[i]
            val y = kb[i]
            if (x.digits != null && y.digits != null) {
                val c = compareNumbers(x.digits, y.digits)
                if (c != 0) return c
                continue
            }
            val wx = if (x.digits != null) CollationTable.NUMBER_RANK * SUB - 1 else x.weight
            val wy = if (y.digits != null) CollationTable.NUMBER_RANK * SUB - 1 else y.weight
            if (wx != wy) return if (wx < wy) -1 else 1
        }
        return ka.size.compareTo(kb.size).coerceIn(-1, 1)
    }

    private fun compareNumbers(a: String, b: String): Int {
        if (a.length != b.length) return if (a.length < b.length) -1 else 1
        val c = a.compareTo(b)
        return if (c < 0) -1 else if (c > 0) 1 else 0
    }
}
