package app.pocketkit.engines.text.unicode

/**
 * Extended grapheme clusters (UAX #29, as `Intl.Segmenter(…, { granularity: "grapheme" })` in ICU 78):
 * Hangul syllables, combining marks, emoji ZWJ sequences, flag pairs and Indic conjuncts (GB9c).
 */
internal object Graphemes {
    private const val CR = 1
    private const val LF = 2
    private const val CONTROL = 3
    private const val EXTEND = 4
    private const val ZWJ = 5
    private const val RI = 6
    private const val PREPEND = 7
    private const val SPACING_MARK = 8
    private const val L = 9
    private const val V = 10
    private const val T = 11
    private const val LV = 12
    private const val LVT = 13
    private const val EXT_PICT = 16
    private const val INCB_CONSONANT = 32
    private const val INCB_LINKER = 64
    private const val INCB_EXTEND = 128

    /** UTF-16 start offsets of every cluster (empty for empty text). */
    fun boundaries(text: String): IntArray {
        val out = IntArray(text.length)
        var n = 0
        forEachStart(text) { out[n++] = it }
        return out.copyOf(n)
    }

    /** Number of clusters, like counting `segmenter.segment(text)`. */
    fun count(text: String): Int {
        var n = 0
        forEachStart(text) { n++ }
        return n
    }

    private inline fun forEachStart(text: String, action: (Int) -> Unit) {
        if (text.isEmpty()) return
        val table = Unicode.grapheme
        var i = 0
        var prev = -1
        var riRun = 0 // regional indicators immediately before
        var emoji = 0 // 1: ExtPict Extend*, 2: ExtPict Extend* ZWJ
        var conjunct = 0 // 1: Consonant [Extend|Linker]*, 2: … with a Linker
        while (i < text.length) {
            val cp = text.cpAt(i)
            val props = table[cp]
            val cls = props and 15
            val breakHere = prev < 0 || isBreak(prev and 15, cls, props, riRun, emoji, conjunct)
            if (breakHere) action(i)
            // Update the look-behind state with this code point.
            riRun = if (cls == RI) riRun + 1 else 0
            emoji = when {
                props and EXT_PICT != 0 -> 1
                cls == EXTEND && emoji == 1 -> 1
                cls == ZWJ && emoji == 1 -> 2
                else -> 0
            }
            conjunct = when {
                props and INCB_CONSONANT != 0 -> 1
                props and INCB_LINKER != 0 && conjunct >= 1 -> 2
                props and INCB_EXTEND != 0 && conjunct >= 1 -> conjunct
                else -> 0
            }
            prev = props
            i += charCount(cp)
        }
    }

    private fun isBreak(prev: Int, cur: Int, curProps: Int, riRun: Int, emoji: Int, conjunct: Int): Boolean {
        if (prev == CR && cur == LF) return false // GB3
        if (prev == CR || prev == LF || prev == CONTROL) return true // GB4
        if (cur == CR || cur == LF || cur == CONTROL) return true // GB5
        if (prev == L && (cur == L || cur == V || cur == LV || cur == LVT)) return false // GB6
        if ((prev == LV || prev == V) && (cur == V || cur == T)) return false // GB7
        if ((prev == LVT || prev == T) && cur == T) return false // GB8
        if (cur == EXTEND || cur == ZWJ) return false // GB9
        if (cur == SPACING_MARK) return false // GB9a
        if (prev == PREPEND) return false // GB9b
        if (curProps and INCB_CONSONANT != 0 && conjunct == 2) return false // GB9c
        if (curProps and EXT_PICT != 0 && emoji == 2) return false // GB11
        if (prev == RI && cur == RI && riRun % 2 == 1) return false // GB12, GB13
        return true // GB999
    }
}
