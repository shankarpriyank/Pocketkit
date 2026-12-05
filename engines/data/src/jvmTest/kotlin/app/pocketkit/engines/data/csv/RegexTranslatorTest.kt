package app.pocketkit.engines.data.csv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** JavaScript's \w and \d are ASCII-only; Android's regex engine would otherwise match Unicode. */
class RegexTranslatorTest {
    private fun js(pattern: String) = Regex(RegexTranslator.translate(pattern))

    @Test fun wordAndDigitAreAscii() {
        assertFalse(js("^\\w+$").matches("Zürich"))
        assertTrue(js("^\\w+$").matches("Zurich_1"))
        assertFalse(js("^\\d+$").matches("١٢٣")) // Arabic-Indic digits
        assertTrue(js("^\\d+$").matches("123"))
        assertTrue(js("^[\\w-]+$").matches("a-b_c"))
        assertFalse(js("^[\\w-]+$").matches("ä-b"))
        assertTrue(js("^\\W$").matches("ü"))
        assertTrue(js("^[\\D]+$").matches("abc"))
    }

    @Test fun swapsTwoWordsLikeTheSite() {
        assertEquals("Product 18", js("^(\\w+)\\s+(\\w+)$").replace("18 Product", "$2 $1"))
    }
}
