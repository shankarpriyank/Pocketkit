package app.pocketkit.textplatform

import app.pocketkit.engines.text.WordSegment
import app.pocketkit.engines.text.WordSegmenter
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.useContents
import platform.Foundation.NSMakeRange
import platform.Foundation.NSString
import platform.Foundation.NSStringEnumerationByWords
import platform.Foundation.create
import platform.Foundation.enumerateSubstringsInRange

actual fun dictionaryWordSegmenter(): WordSegmenter? = AppleWordSegmenter

/**
 * Foundation's word enumeration, the closest iOS has to `Intl.Segmenter`: it also segments Chinese,
 * Japanese and Thai with dictionaries, though its rules and dictionaries are Apple's, not ICU's, so
 * counts can differ from the site's in places. The words are the word-like segments; what lies between
 * them (spaces, punctuation) becomes segments that aren't.
 */
@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
object AppleWordSegmenter : WordSegmenter {
    override fun segments(text: String): List<WordSegment> {
        val out = ArrayList<WordSegment>()
        if (text.isEmpty()) return out
        val ns = NSString.create(string = text)
        var last = 0
        ns.enumerateSubstringsInRange(NSMakeRange(0u, ns.length), NSStringEnumerationByWords) { _, range, _, _ ->
            range.useContents {
                val start = location.toInt()
                val end = (location + length).toInt()
                if (start > last) out.add(WordSegment(last, start, false))
                out.add(WordSegment(start, end, true))
                last = end
            }
        }
        if (last < text.length) out.add(WordSegment(last, text.length, false))
        return out
    }
}
