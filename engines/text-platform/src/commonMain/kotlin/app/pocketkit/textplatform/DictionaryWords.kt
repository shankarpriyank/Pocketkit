package app.pocketkit.textplatform

import app.pocketkit.engines.text.WordSegmenter

/**
 * This platform's word segmenter with ICU-style dictionaries for Chinese, Japanese, Thai and the other
 * scripts written without spaces, or null when it has none. Use it through
 * `WordSegmenter.withDictionaries(dictionaryWordSegmenter())`.
 */
expect fun dictionaryWordSegmenter(): WordSegmenter?
