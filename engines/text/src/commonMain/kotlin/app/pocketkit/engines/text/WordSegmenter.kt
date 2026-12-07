package app.pocketkit.engines.text

import app.pocketkit.engines.text.unicode.Words
import app.pocketkit.engines.text.unicode.charCount
import app.pocketkit.engines.text.unicode.cpAt

/** One segment from `Intl.Segmenter(…, { granularity: "word" })`: UTF-16 offsets and `isWordLike`. */
class WordSegment(val start: Int, val end: Int, val isWordLike: Boolean)

/**
 * Word segmentation as the site gets it from `Intl.Segmenter`, that is from ICU. The engines' own port
 * of ICU's word-break rules ([RuleWordSegmenter]) matches it for every script except the ones ICU breaks
 * with dictionaries: Chinese, Japanese, Thai, Lao, Khmer and Burmese. A platform supplies a segmenter
 * with those dictionaries (on Android `android.icu.text.BreakIterator`, see engines/text-platform), and
 * [withDictionaries] uses it for text in those scripts.
 */
fun interface WordSegmenter {
    fun segments(text: String): List<WordSegment>

    /** The word-like segments, as strings. */
    fun words(text: String): List<String> = segments(text).filter { it.isWordLike }.map { text.substring(it.start, it.end) }

    companion object {
        /**
         * The built-in rules, with [dictionary] for any text that has a script ICU segments by
         * dictionary. Without one (null), those scripts are only approximated: each Han or Hiragana
         * character is a word, Katakana runs stay together, Thai-like scripts split only at spaces.
         */
        fun withDictionaries(dictionary: WordSegmenter?): WordSegmenter =
            if (dictionary == null) RuleWordSegmenter else WordSegmenter { text ->
                if (needsDictionary(text)) dictionary.segments(text) else RuleWordSegmenter.segments(text)
            }

        /** True when [text] has Han, kana, Thai, Lao, Khmer, Burmese or Tai characters. */
        fun needsDictionary(text: String): Boolean {
            var i = 0
            while (i < text.length) {
                val cp = text.cpAt(i)
                if (cp >= 0x0E00 && isDictionaryScript(cp)) return true
                i += charCount(cp)
            }
            return false
        }

        private fun isDictionaryScript(cp: Int): Boolean = when (cp) {
            in 0x0E00..0x0EFF, // Thai, Lao
            in 0x1000..0x109F, // Myanmar
            in 0x1780..0x17FF, in 0x19E0..0x19FF, // Khmer
            in 0x1950..0x19DF, in 0x1A20..0x1AAF, in 0xAA80..0xAADF, // Tai Le, New Tai Lue, Tai Tham, Tai Viet
            in 0xA9E0..0xA9FF, in 0xAA60..0xAA7F, in 0x116D0..0x116FF, // Myanmar extensions
            in 0x2E80..0x2FDF, in 0x3005..0x3007, in 0x3021..0x3029, in 0x3038..0x303B, // Han radicals and marks
            in 0x3040..0x30FF, in 0x31F0..0x31FF, in 0xFF66..0xFF9F, in 0x1AFF0..0x1B16F, // kana
            in 0x3400..0x4DBF, in 0x4E00..0x9FFF, in 0xF900..0xFAFF, in 0x20000..0x3FFFF, // Han
            -> true
            else -> false
        }
    }
}

/** ICU's word-break rules, ported (see [Words]); exact except for the dictionary scripts. */
object RuleWordSegmenter : WordSegmenter {
    override fun segments(text: String): List<WordSegment> = Words.segments(text).map { WordSegment(it.start, it.end, it.isWordLike) }
}
