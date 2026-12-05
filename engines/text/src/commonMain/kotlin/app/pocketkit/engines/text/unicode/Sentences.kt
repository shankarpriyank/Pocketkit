package app.pocketkit.engines.text.unicode

/** Sentence boundaries (UAX #29 rules SB1–SB998), like `Intl.Segmenter(…, { granularity: "sentence" })`. */
internal object Sentences {
    private const val CR = 1
    private const val LF = 2
    private const val SEP = 3
    private const val EXTEND = 4 // Extend and Format
    private const val SP = 6
    private const val LOWER = 7
    private const val UPPER = 8
    private const val OLETTER = 9
    private const val NUMERIC = 10
    private const val ATERM = 11
    private const val SCONTINUE = 12
    private const val STERM = 13
    private const val CLOSE = 14

    private fun isParaSep(c: Int) = c == SEP || c == CR || c == LF
    private fun isSATerm(c: Int) = c == STERM || c == ATERM

    /** UTF-16 start offsets of every sentence (empty for empty text). */
    fun boundaries(text: String): IntArray {
        if (text.isEmpty()) return IntArray(0)
        val cps = text.toCodePointArray()
        val n = cps.size
        val cls = IntArray(n) { Unicode.sentence[cps[it]] }
        val offsets = IntArray(n + 1)
        for (i in 0 until n) offsets[i + 1] = offsets[i] + charCount(cps[i])
        val out = ArrayList<Int>()
        out.add(0)
        for (i in 1 until n) if (isBreak(cls, i)) out.add(offsets[i])
        return out.toIntArray()
    }

    /** The sentences as strings. */
    fun split(text: String): List<String> {
        val b = boundaries(text)
        return b.indices.map { k -> text.substring(b[k], if (k + 1 < b.size) b[k + 1] else text.length) }
    }

    /** Index of the previous code point, skipping Extend/Format (SB5), or -1. */
    private fun prevIndex(cls: IntArray, i: Int): Int {
        var k = i - 1
        while (k >= 0 && cls[k] == EXTEND) {
            // A leading run of Extend after a paragraph separator stands for itself (SB4 before SB5).
            if (k - 1 >= 0 && isParaSep(cls[k - 1])) return k
            k--
        }
        return k
    }

    /** Is there a boundary between code point i-1 and i? */
    private fun isBreak(cls: IntArray, i: Int): Boolean {
        val before = cls[i - 1]
        val cur = cls[i]
        if (before == CR && cur == LF) return false // SB3
        if (isParaSep(before)) return true // SB4
        if (cur == EXTEND) return false // SB5
        // Previous "real" code point (Extend/Format attach to what precedes them).
        val p = prevIndex(cls, i)
        if (p < 0) return false
        val pc = cls[p]
        if (pc == ATERM && cur == NUMERIC) return false // SB6
        if (pc == ATERM && cur == UPPER) {
            val pp = prevIndex(cls, p)
            if (pp >= 0 && (cls[pp] == UPPER || cls[pp] == LOWER)) return false // SB7
        }
        // Look back over Sp* Close* to find an SATerm.
        var k = p
        var sawSp = false
        while (k >= 0 && cls[k] == SP) {
            sawSp = true
            k = prevIndex(cls, k)
        }
        while (k >= 0 && cls[k] == CLOSE) k = prevIndex(cls, k)
        if (k < 0 || !isSATerm(cls[k])) return false // SB998: no terminator before
        val term = cls[k]
        val closeOnly = !sawSp
        // SB8: ATerm Close* Sp* × ( ¬(OLetter | Upper | Lower | ParaSep | SATerm) )* Lower
        if (term == ATERM) {
            var j = i
            while (j < cls.size) {
                val c = cls[j]
                if (c == OLETTER || c == UPPER || c == LOWER || isParaSep(c) || isSATerm(c)) break
                j++
            }
            if (j < cls.size && cls[j] == LOWER) return false
        }
        if (cur == SCONTINUE || isSATerm(cur)) return false // SB8a
        if (closeOnly && (cur == CLOSE || cur == SP || isParaSep(cur))) return false // SB9
        if (cur == SP || isParaSep(cur)) return false // SB10
        return true // SB11
    }
}
