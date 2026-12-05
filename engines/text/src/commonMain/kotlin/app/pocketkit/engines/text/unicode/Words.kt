package app.pocketkit.engines.text.unicode

/**
 * Word segmentation like `Intl.Segmenter(…, { granularity: "word" })`, including `isWordLike`.
 *
 * ICU builds word boundaries from chained rules (`word.txt`): from each boundary it takes the longest
 * match, where one rule's match may continue into another rule that starts with its last character.
 * A segment's status is the largest status of the rules accepting at its end; word-like means a
 * status of 100 or more (numbers 100, letters 200, kana and ideographs 400). This is a small
 * interpreter for those rules.
 *
 * Not reproduced: ICU's dictionaries for Chinese, Japanese, Thai, Lao, Khmer and Burmese. Here each
 * Han or Hiragana character is its own word, Katakana runs stay together, and Thai-like scripts
 * are split only where the rules split them.
 */
internal object Words {
    data class Segment(val start: Int, val end: Int, val isWordLike: Boolean)

    // Word_Break classes, as generated (low 5 bits of the table value).
    private const val CR = 1
    private const val LF = 2
    private const val NEWLINE = 3
    private const val EXTEND_FORMAT = 4
    private const val ZWJ = 5
    private const val RI = 6
    private const val KATAKANA = 7
    private const val HEBREW = 8
    private const val ALETTER = 9
    private const val SINGLE_QUOTE = 10
    private const val DOUBLE_QUOTE = 11
    private const val MID_NUM_LET = 12
    private const val MID_LETTER = 13
    private const val MID_NUM = 14
    private const val NUMERIC = 15
    private const val EXTEND_NUM_LET = 16
    private const val WSEG_SPACE = 17
    private const val HANGUL = 18
    private const val IDEOGRAPHIC = 19
    private const val FLAG_EXT_PICT = 32
    private const val FLAG_IDEOGRAPHIC = 64

    // Character sets used by the rules, as bit masks. Bits 0..19 are the classes above; bit 20 is
    // "Extended_Pictographic", bit 21 is "ideographic" (class 19 or the ideographic-mark flag).
    private const val PICT_BIT = 1 shl 20
    private const val IDEO_BIT = 1 shl 21
    private fun set(vararg classes: Int): Int = classes.fold(0) { acc, c -> acc or (1 shl c) }

    private val EX_FM = set(EXTEND_FORMAT, ZWJ)
    private val AH_LETTER = set(ALETTER, HEBREW)
    private val ANY = -1
    private val CLASS_BITS = (1 shl 20) - 1
    private val NOT_BREAK_OR_EXFM = CLASS_BITS and set(CR, LF, NEWLINE, EXTEND_FORMAT, ZWJ).inv()

    private class Element(val set: Int, val star: Boolean)
    private class Rule(val anchored: Boolean, val elements: Array<Element>, val status: Int)

    private fun one(set: Int) = Element(set, false)
    private fun star(set: Int) = Element(set, true)
    private fun rule(status: Int, vararg e: Element) = Rule(false, arrayOf(*e), status)
    private fun anchored(status: Int, vararg e: Element) = Rule(true, arrayOf(*e), status)

    private val rules: Array<Rule> = arrayOf(
        rule(0, one(set(CR)), one(set(LF))), // 3
        rule(0, one(set(ZWJ)), one(PICT_BIT)), // 3c
        rule(0, one(set(WSEG_SPACE)), one(set(WSEG_SPACE))), // 3d
        anchored(0, one(EX_FM), star(EX_FM)), // 4: format/extend at the start
        rule(0, one(NOT_BREAK_OR_EXFM), star(EX_FM)), // 4: attach format/extend
        rule(100, one(set(NUMERIC)), star(EX_FM)),
        rule(200, one(set(ALETTER)), star(EX_FM)),
        rule(200, one(set(HANGUL))),
        rule(200, one(set(HEBREW)), star(EX_FM)),
        rule(400, one(set(KATAKANA)), star(EX_FM)),
        rule(400, one(IDEO_BIT), star(EX_FM)),
        rule(200, one(AH_LETTER), star(EX_FM), one(AH_LETTER)), // 5
        rule(200, one(AH_LETTER), star(EX_FM), one(set(MID_LETTER, MID_NUM_LET, SINGLE_QUOTE)), star(EX_FM), one(AH_LETTER)), // 6, 7
        rule(200, one(set(HEBREW)), star(EX_FM), one(set(SINGLE_QUOTE))), // 7a
        rule(200, one(set(HEBREW)), star(EX_FM), one(set(DOUBLE_QUOTE)), star(EX_FM), one(set(HEBREW))), // 7b, 7c
        rule(100, one(set(NUMERIC)), star(EX_FM), one(set(NUMERIC))), // 8
        rule(200, one(AH_LETTER), star(EX_FM), one(set(NUMERIC))), // 9
        rule(200, one(set(NUMERIC)), star(EX_FM), one(AH_LETTER)), // 10
        rule(100, one(set(NUMERIC)), star(EX_FM), one(set(MID_NUM, MID_NUM_LET, SINGLE_QUOTE)), star(EX_FM), one(set(NUMERIC))), // 11, 12
        rule(400, one(set(KATAKANA)), star(EX_FM), one(set(KATAKANA))), // 13
        rule(200, one(set(ALETTER)), star(EX_FM), one(set(EXTEND_NUM_LET))), // 13a
        rule(200, one(set(HEBREW)), star(EX_FM), one(set(EXTEND_NUM_LET))),
        rule(100, one(set(NUMERIC)), star(EX_FM), one(set(EXTEND_NUM_LET))),
        rule(400, one(set(KATAKANA)), star(EX_FM), one(set(EXTEND_NUM_LET))),
        rule(200, one(set(EXTEND_NUM_LET)), star(EX_FM), one(set(EXTEND_NUM_LET))),
        rule(200, one(set(EXTEND_NUM_LET)), star(EX_FM), one(set(ALETTER))), // 13b
        rule(200, one(set(EXTEND_NUM_LET)), star(EX_FM), one(set(HEBREW))),
        rule(100, one(set(EXTEND_NUM_LET)), star(EX_FM), one(set(NUMERIC))),
        rule(400, one(set(EXTEND_NUM_LET)), star(EX_FM), one(set(KATAKANA))),
        anchored(0, one(set(RI)), star(EX_FM), one(set(RI))), // 15-17
        rule(200, one(set(HANGUL)), one(set(HANGUL))),
        rule(0, one(ANY)), // 999
    )

    /** The rule-set bits of one code point. */
    private fun bits(cp: Int): Int {
        val v = Unicode.word[cp]
        var b = 1 shl (v and 31)
        if (v and FLAG_EXT_PICT != 0) b = b or PICT_BIT
        if ((v and 31) == IDEOGRAPHIC || v and FLAG_IDEOGRAPHIC != 0) b = b or IDEO_BIT
        return b
    }

    fun segments(text: String): List<Segment> {
        val out = ArrayList<Segment>()
        if (text.isEmpty()) return out
        // Code points and their bits, once.
        val cps = text.toCodePointArray()
        val b = IntArray(cps.size) { bits(cps[it]) }
        val offsets = IntArray(cps.size + 1)
        for (i in cps.indices) offsets[i + 1] = offsets[i] + charCount(cps[i])
        var start = 0
        val matcher = Matcher(b)
        while (start < cps.size) {
            val (end, status) = matcher.longestMatch(start)
            out.add(Segment(offsets[start], offsets[end], status >= 100))
            start = end
        }
        return out
    }

    /** Word-like segments only, as strings. */
    fun words(text: String): List<String> = segments(text).filter { it.isWordLike }.map { text.substring(it.start, it.end) }

    /**
     * NFA simulation of the chained rules. A state is (rule, next element), encoded as
     * rule * stride + element; states are deduplicated per position with a generation stamp.
     */
    private class Matcher(private val b: IntArray) {
        private val stride = rules.maxOf { it.elements.size } + 1
        private val capacity = rules.size * stride
        private var current = IntArray(capacity)
        private var next = IntArray(capacity)
        private val stamp = IntArray(capacity)
        private var generation = 0

        fun longestMatch(start: Int): Pair<Int, Int> {
            generation++
            var curSize = 0
            // Every rule may start at a segment boundary, anchored or not.
            for (r in rules.indices) curSize = add(current, curSize, r * stride)
            var lastEnd = start + 1
            var lastStatus = 0
            var pos = start
            while (curSize > 0 && pos < b.size) {
                val bit = b[pos]
                generation++
                var nextSize = 0
                var acceptStatus = -1
                for (k in 0 until curSize) {
                    val state = current[k]
                    val r = state / stride
                    val rule = rules[r]
                    // Try the next element, and the ones after it while the skipped ones are optional.
                    var e = state % stride
                    while (e < rule.elements.size) {
                        val el = rule.elements[e]
                        if (el.set and bit != 0) {
                            val target = if (el.star) e else e + 1
                            nextSize = add(next, nextSize, r * stride + target)
                            if (accepts(rule, target) && rule.status > acceptStatus) acceptStatus = rule.status
                        }
                        if (!el.star) break
                        e++
                    }
                }
                if (acceptStatus >= 0) {
                    // Chain: rules (not anchored) that start with this code point continue from here.
                    for (r in rules.indices) {
                        val rule = rules[r]
                        if (rule.anchored) continue
                        val first = rule.elements[0]
                        if (first.set and bit == 0) continue
                        val target = if (first.star) 0 else 1
                        nextSize = add(next, nextSize, r * stride + target)
                        if (accepts(rule, target) && rule.status > acceptStatus) acceptStatus = rule.status
                    }
                    lastEnd = pos + 1
                    lastStatus = acceptStatus
                }
                val t = current
                current = next
                next = t
                curSize = nextSize
                pos++
            }
            return lastEnd to lastStatus
        }

        /** True when every element from [from] on may match nothing. */
        private fun accepts(rule: Rule, from: Int): Boolean {
            for (i in from until rule.elements.size) if (!rule.elements[i].star) return false
            return true
        }

        private fun add(list: IntArray, size: Int, state: Int): Int {
            if (stamp[state] == generation) return size
            stamp[state] = generation
            list[size] = state
            return size + 1
        }
    }

}
