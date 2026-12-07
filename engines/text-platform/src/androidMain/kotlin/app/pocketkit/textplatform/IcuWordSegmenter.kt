package app.pocketkit.textplatform

import android.icu.text.BreakIterator
import android.icu.util.ULocale
import app.pocketkit.engines.text.WordSegment
import app.pocketkit.engines.text.WordSegmenter

actual fun dictionaryWordSegmenter(): WordSegmenter? = IcuWordSegmenter

/**
 * Word segments from Android's ICU, the same engine (and dictionaries) behind the browser's
 * `Intl.Segmenter`. The site creates its segmenter with the default locale, en-US in the reference;
 * word breaking is the same for all locales but a few, so the root locale is used. A segment is
 * word-like when its rule status is a number, letter, kana or ideograph (100 to 499), as in V8.
 */
object IcuWordSegmenter : WordSegmenter {
    override fun segments(text: String): List<WordSegment> {
        val out = ArrayList<WordSegment>()
        if (text.isEmpty()) return out
        val breaks = BreakIterator.getWordInstance(ULocale.ROOT)
        breaks.setText(text)
        var start = breaks.first()
        var end = breaks.next()
        while (end != BreakIterator.DONE) {
            val status = breaks.ruleStatus
            out.add(WordSegment(start, end, status >= BreakIterator.WORD_NUMBER && status < BreakIterator.WORD_IDEO_LIMIT))
            start = end
            end = breaks.next()
        }
        return out
    }
}
