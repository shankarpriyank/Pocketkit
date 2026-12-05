package app.pocketkit.engines.utilities.qr

import app.pocketkit.engine.RasterImage
import kotlin.math.roundToInt

/** How the code is drawn: colours as `#rgb`, `#rgba`, `#rrggbb` or `#rrggbbaa`, quiet zone in modules. */
data class QrStyle(val fg: String, val bg: String, val margin: Int, val rounded: Boolean)

object QrColors {
    /** The site's `safeColor`: `/^#[0-9a-f]{3,8}$/i`, otherwise [fallback]. */
    fun safeColor(value: String, fallback: String): String {
        val ok = value.length in 4..9 && value[0] == '#' && value.substring(1).all(::isHex)
        return if (ok) value else fallback
    }

    /** ARGB for a CSS hex colour; anything else (named colours, 5 or 7 digits) gives [fallback]. */
    fun parse(value: String, fallback: String): Int = parseHex(safeColor(value, fallback)) ?: parseHex(fallback) ?: OPAQUE_BLACK

    private fun parseHex(value: String): Int? {
        if (value.isEmpty() || value[0] != '#' || !value.substring(1).all(::isHex)) return null
        val h = value.substring(1)
        fun nibble(i: Int) = h[i].digitToInt(16)
        fun pair(i: Int) = h.substring(i, i + 2).toInt(16)
        val (r, g, b, a) = when (h.length) {
            3 -> listOf(nibble(0) * 17, nibble(1) * 17, nibble(2) * 17, 255)
            4 -> listOf(nibble(0) * 17, nibble(1) * 17, nibble(2) * 17, nibble(3) * 17)
            6 -> listOf(pair(0), pair(2), pair(4), 255)
            8 -> listOf(pair(0), pair(2), pair(4), pair(6))
            else -> return null
        }
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /**
     * The site's warning: both colours are `#rrggbb` and the background is less than 0.4 brighter
     * than the foreground (brightness = 0.299 R + 0.587 G + 0.114 B, over 255).
     */
    fun lowContrast(fg: String, bg: String): Boolean {
        if (!isSixDigitHex(fg) || !isSixDigitHex(bg)) return false
        return brightness(bg) - brightness(fg) < 0.4
    }

    private fun brightness(hex: String): Double {
        val t = hex.substring(1).toInt(16)
        return ((t shr 16) * 0.299 + ((t shr 8) and 255) * 0.587 + (t and 255) * 0.114) / 255
    }

    private fun isSixDigitHex(s: String) = s.length == 7 && s[0] == '#' && s.substring(1).all(::isHex)
    private fun isHex(c: Char) = c in '0'..'9' || c in 'a'..'f' || c in 'A'..'F'
    private const val OPAQUE_BLACK = 0xFF000000.toInt()
}

object QrRaster {
    /**
     * The site's `drawQr` on a canvas of (size + 2 × margin) × scale pixels: the background, then
     * each dark module as a [scale]-pixel square (or a dot of diameter [scale] when rounded).
     * Squares land on whole pixels, so the result equals the site's PNG for opaque colours.
     */
    fun draw(matrix: QrMatrix, style: QrStyle, scale: Int): RasterImage {
        require(scale >= 1 && style.margin >= 0)
        val bg = QrColors.parse(style.bg, "#ffffff")
        val fg = QrColors.parse(style.fg, "#000000")
        val margin = style.margin
        val cells = matrix.size + 2 * margin
        val side = cells * scale
        val pixels = IntArray(side * side)
        pixels.fill(bg)
        if (!style.rounded) {
            val dark = sourceOver(fg, bg)
            val row = IntArray(side)
            for (r in 0 until matrix.size) {
                row.fill(bg)
                for (c in 0 until matrix.size) {
                    if (matrix.isDark(r, c)) {
                        val x = (c + margin) * scale
                        row.fill(dark, x, x + scale)
                    }
                }
                val y0 = (r + margin) * scale
                for (y in y0 until y0 + scale) row.copyInto(pixels, y * side)
            }
        } else {
            val coverage = dotCoverage(scale)
            val shades = IntArray(SAMPLES * SAMPLES + 1) { n -> sourceOver(withAlphaScaled(fg, n, SAMPLES * SAMPLES), bg) }
            for (r in 0 until matrix.size) for (c in 0 until matrix.size) {
                if (!matrix.isDark(r, c)) continue
                val x0 = (c + margin) * scale
                val y0 = (r + margin) * scale
                for (dy in 0 until scale) for (dx in 0 until scale) {
                    val n = coverage[dy * scale + dx]
                    if (n > 0) pixels[(y0 + dy) * side + x0 + dx] = shades[n]
                }
            }
        }
        return RasterImage(side, side, pixels)
    }

    private const val SAMPLES = 4

    /** For each pixel of a cell, how many of its 4 × 4 sample points fall inside the dot (the canvas anti-aliases its arcs). */
    private fun dotCoverage(scale: Int): IntArray {
        val radius = scale / 2.0
        val out = IntArray(scale * scale)
        for (py in 0 until scale) for (px in 0 until scale) {
            var n = 0
            for (sy in 0 until SAMPLES) for (sx in 0 until SAMPLES) {
                val x = px + (sx + 0.5) / SAMPLES - radius
                val y = py + (sy + 0.5) / SAMPLES - radius
                if (x * x + y * y <= radius * radius) n++
            }
            out[py * scale + px] = n
        }
        return out
    }

    private fun withAlphaScaled(argb: Int, numerator: Int, denominator: Int): Int {
        val a = (argb ushr 24) * numerator / denominator
        return (a shl 24) or (argb and 0xFFFFFF)
    }

    /** Straight-alpha "source-over", the canvas default compositing. */
    internal fun sourceOver(src: Int, dst: Int): Int {
        val sa = src ushr 24
        if (sa == 255) return src
        if (sa == 0) return dst
        val da = dst ushr 24
        val outA = sa + da * (255 - sa) / 255.0
        if (outA <= 0.0) return 0
        fun channel(shift: Int): Int {
            val s = (src shr shift) and 0xFF
            val d = (dst shr shift) and 0xFF
            return ((s * sa + d * da * (255 - sa) / 255.0) / outA).roundToInt().coerceIn(0, 255)
        }
        return (outA.roundToInt().coerceIn(0, 255) shl 24) or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }
}

/**
 * The site shows no scanning-distance hint, so this one is Pocketkit's own: the common rule that a
 * phone reads a code from about ten times its width, tuned for a typical 25-module code
 * (a phone camera resolves a module from about 250 times its size). Denser codes need you closer.
 */
object QrScanHint {
    private const val PRINT_WIDTH_MM = 100.0
    private const val MODULE_DISTANCE_FACTOR = 250.0

    fun forModules(moduleCount: Int): String {
        val distanceMm = PRINT_WIDTH_MM / moduleCount * MODULE_DISTANCE_FACTOR
        val distance = if (distanceMm >= 1000) {
            val halfMetres = (distanceMm / 500).roundToInt()
            if (halfMetres % 2 == 0) "${halfMetres / 2} m" else "${halfMetres / 2}.5 m"
        } else {
            "${maxOf(1, (distanceMm / 100).roundToInt()) * 10} cm"
        }
        return "Scans from up to about $distance away when the code is printed 10 cm wide"
    }
}
