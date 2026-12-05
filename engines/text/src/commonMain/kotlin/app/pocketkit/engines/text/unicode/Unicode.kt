package app.pocketkit.engines.text.unicode

/**
 * Unicode properties from the generated [UnicodeData] tables (the Unicode version of the site's
 * browser ICU), so results are the same on JVM and iOS whatever Unicode version the platform has.
 */
internal object Unicode {
    val general: RangeTable by lazy { RangeTable(UnicodeData.general(), UnicodeData.GENERAL_COUNT) }
    val grapheme: RangeTable by lazy { RangeTable(UnicodeData.grapheme(), UnicodeData.GRAPHEME_COUNT) }
    val word: RangeTable by lazy { RangeTable(UnicodeData.word(), UnicodeData.WORD_COUNT) }
    val sentence: RangeTable by lazy { RangeTable(UnicodeData.sentence(), UnicodeData.SENTENCE_COUNT) }

    fun category(cp: Int): GeneralCategory = GeneralCategory.entries[general[cp]]

    /** `\p{L}` */
    fun isLetter(cp: Int): Boolean = general[cp] in 1..5

    /** `\p{Lu}` */
    fun isUppercaseLetter(cp: Int): Boolean = general[cp] == GeneralCategory.Lu.ordinal

    /** `\p{Ll}` */
    fun isLowercaseLetter(cp: Int): Boolean = general[cp] == GeneralCategory.Ll.ordinal

    /** `\p{N}` */
    fun isNumber(cp: Int): Boolean = general[cp] in 9..11

    /** `[\p{L}\p{N}]` */
    fun isLetterOrNumber(cp: Int): Boolean = general[cp].let { it in 1..5 || it in 9..11 }
}

/** General_Category, in the order of the generated table. */
internal enum class GeneralCategory {
    Cn, Lu, Ll, Lt, Lm, Lo, Mn, Mc, Me, Nd, Nl, No, Pc, Pd, Ps, Pe, Pi, Pf, Po, Sm, Sc, Sk, So, Zs, Zl, Zp, Cc, Cf, Cs, Co
}

/** A code point → small integer map stored as sorted range starts. */
internal class RangeTable(encoded: String, count: Int) {
    private val starts = IntArray(count)
    private val values = IntArray(count)

    init {
        val reader = Base32Reader(encoded)
        var start = 0
        for (i in 0 until count) {
            start += reader.next()
            starts[i] = start
            values[i] = reader.next()
        }
    }

    operator fun get(cp: Int): Int {
        var lo = 0
        var hi = starts.size - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (starts[mid] <= cp) lo = mid else hi = mid - 1
        }
        return values[lo]
    }
}

/** Reads the numbers written by gen-kotlin.mjs: base 32, lowercase-ish digits continue, capitals end. */
internal class Base32Reader(private val text: String) {
    var position = 0
        private set

    fun next(): Int {
        var value = 0
        while (true) {
            val c = text[position++]
            val more = MORE.indexOf(c)
            if (more >= 0) {
                value = value * 32 + more
            } else {
                return value * 32 + FINAL.indexOf(c)
            }
        }
    }

    private companion object {
        const val FINAL = "ABCDEFGHIJKLMNOPQRSTUVWXYZ012345"
        const val MORE = "abcdefghijklmnopqrstuvwxyz6789+/"
    }
}

/** The code point at UTF-16 index [index], combining a surrogate pair like `String.codePointAt`. */
internal fun String.cpAt(index: Int): Int {
    val c = this[index]
    if (c.isHighSurrogate() && index + 1 < length) {
        val d = this[index + 1]
        if (d.isLowSurrogate()) return 0x10000 + ((c.code - 0xD800) shl 10) + (d.code - 0xDC00)
    }
    return c.code
}

internal fun charCount(cp: Int): Int = if (cp >= 0x10000) 2 else 1

/** Appends a code point as UTF-16. */
internal fun StringBuilder.appendCodePoint(cp: Int): StringBuilder {
    if (cp < 0x10000) {
        append(cp.toChar())
    } else {
        val v = cp - 0x10000
        append((0xD800 + (v shr 10)).toChar())
        append((0xDC00 + (v and 0x3FF)).toChar())
    }
    return this
}

/** The code points of a string, like JS `[...s]` (lone surrogates are kept as themselves). */
internal fun String.toCodePointArray(): IntArray {
    val out = IntArray(length)
    var n = 0
    var i = 0
    while (i < length) {
        val cp = cpAt(i)
        out[n++] = cp
        i += charCount(cp)
    }
    return out.copyOf(n)
}

/** JS `[...s]`: the string split into code point strings. */
internal fun String.codePointStrings(): List<String> {
    val out = ArrayList<String>(length)
    var i = 0
    while (i < length) {
        val n = charCount(cpAt(i))
        out.add(substring(i, i + n))
        i += n
    }
    return out
}
