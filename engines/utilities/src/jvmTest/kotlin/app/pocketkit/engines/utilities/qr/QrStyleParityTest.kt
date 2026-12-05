package app.pocketkit.engines.utilities.qr

import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/** Colours, the low-contrast warning and the canvas drawing, against the site. */
class QrStyleParityTest {
    private val style = QrFixtures.load("style.json")

    @Test
    fun lowContrastMatches() {
        for (case in style["contrast"]!!.jsonArray.map { it.jsonObject }) {
            val fg = case["fg"].str!!
            val bg = case["bg"].str!!
            assertEquals(case["low"].bool, QrColors.lowContrast(fg, bg), "lowContrast($fg, $bg)")
        }
    }

    @Test
    fun safeColorMatches() {
        for (case in style["safeColor"]!!.jsonArray.map { it.jsonObject }) {
            val value = case["value"].str!!
            assertEquals(case["result"].str, QrColors.safeColor(value, "#000000"), "safeColor($value)")
        }
    }

    /** Replays the site's canvas operations (opaque colours, whole-pixel rects) and compares every pixel. */
    @Test
    fun rasterMatchesTheSiteCanvas() {
        for (case in style["draw"]!!.jsonArray.map { it.jsonObject }) {
            val text = case["text"].str!!
            val level = QrErrorCorrection.valueOf(case["level"].str!!)
            val margin = case["margin"].int!!
            val scale = case["scale"].int!!
            val width = case["width"].int!!
            val height = case["height"].int!!
            val expected = IntArray(width * height) // transparent canvas
            var fill = 0xff000000.toInt()
            for (op in case["ops"]!!.jsonArray.map { it.jsonArray }) {
                when (op[0].jsonPrimitive.content) {
                    "style" -> fill = QrColors.parse(op[1].jsonPrimitive.content, "#000000")
                    "rect" -> {
                        val (x, y, w, h) = op.drop(1).map { it.jsonPrimitive.content.toInt() }
                        for (py in y until y + h) for (px in x until x + w) expected[py * width + px] = fill
                    }
                }
            }
            val matrix = QrEncoder.encodeText(text, level)
            val image = QrRaster.draw(matrix, QrStyle(fg = "#123456", bg = "#fedcba", margin = margin, rounded = false), scale)
            assertEquals(width, image.width, "$text width")
            assertEquals(height, image.height, "$text height")
            for (i in expected.indices) {
                if (expected[i] != image.argb[i]) {
                    throw AssertionError("$text: pixel (${i % width}, ${i / width}) expected ${expected[i].toUInt().toString(16)} got ${image.argb[i].toUInt().toString(16)}")
                }
            }
        }
    }

    @Test
    fun colourParsing() {
        assertEquals(0xff112233.toInt(), QrColors.parse("#123", "#000000"))
        assertEquals(0x44112233, QrColors.parse("#1234", "#000000"))
        assertEquals(0xffabcdef.toInt(), QrColors.parse("#ABCDEF", "#000000"))
        assertEquals(0x80abcdef.toInt(), QrColors.parse("#abcdef80", "#000000"))
        // Not a CSS colour, so the fallback is used (the site's SVG export does the same).
        assertEquals(0xffffffff.toInt(), QrColors.parse("red", "#ffffff"))
        assertEquals(0xff000000.toInt(), QrColors.parse("#abcde", "#000000"))
    }
}
