package app.pocketkit.engines.security

import kotlin.math.floor

/**
 * `Math.log2` and `Math.round` exactly as V8 computes them.
 *
 * Kotlin's `log2` is `ln(x) / ln(2)` on the JVM and the platform libm on iOS, so it can land one
 * ulp away from V8. Entropy often sits exactly on a strength threshold (hex is 4 bits a character,
 * so 10 characters is 40 bits, "Fair"), where one ulp below would read "Weak". V8 uses the FreeBSD
 * msun `e_log2.c` algorithm, ported here. Checked against V8 on 5 million inputs, and in the parity
 * fixtures (math.json).
 *
 * `2 ** x` needs no port: V8 calls the platform libm for it, which is what `kotlin.math.pow` calls
 * on iOS (Apple libm) and Android (bionic) too.
 *
 * log2 is derived from FreeBSD msun e_log2.c / k_log.h, which carry this notice:
 * ====================================================
 * Copyright (C) 1993 by Sun Microsystems, Inc. All rights reserved.
 *
 * Developed at SunSoft, a Sun Microsystems, Inc. business.
 * Permission to use, copy, modify, and distribute this
 * software is freely granted, provided that this notice
 * is preserved.
 * ====================================================
 */
internal object JsMath {

    /** `Math.round`: nearest integer, halves toward +∞, keeping -0 for values in [-0.5, 0). */
    fun round(x: Double): Double {
        if (x.isNaN() || x.isInfinite()) return x
        val down = floor(x)
        val rounded = if (x - down >= 0.5) down + 1.0 else down
        return if (rounded == 0.0 && (x < 0.0 || 1.0 / x < 0.0)) -0.0 else rounded
    }

    fun log2(value: Double): Double {
        var x = value
        var hx = highWord(x)
        val lx = lowWord(x)
        var k = 0
        if (hx < 0x00100000) { // x < 2^-1022: zero, negative or subnormal
            if (((hx and 0x7fffffff) or lx) == 0) return Double.NEGATIVE_INFINITY
            if (hx < 0) return Double.NaN
            k -= 54
            x *= TWO54
            hx = highWord(x)
        }
        if (hx >= 0x7ff00000) return x + x
        if (hx == 0x3ff00000 && lowWord(x) == 0) return 0.0
        k += (hx shr 20) - 0x3ff
        hx = hx and 0x000fffff
        val i = (hx + 0x95f64) and 0x100000
        x = fromWords(hx or (i xor 0x3ff00000), lowWord(x)) // normalize x or x/2
        k += i shr 20
        val y = k.toDouble()
        val f = x - 1.0
        val hfsq = 0.5 * f * f
        val r = kLog1p(f)
        val hi = fromWords(highWord(f - hfsq), 0)
        val lo = (f - hi) - hfsq + r
        var valHi = hi * IVLN2HI
        var valLo = (lo + hi) * IVLN2LO + lo * IVLN2HI
        val w = y + valHi
        valLo += (y - w) + valHi
        valHi = w
        return valLo + valHi
    }

    private fun kLog1p(f: Double): Double {
        val s = f / (2.0 + f)
        val z = s * s
        val w = z * z
        val t1 = w * (LG2 + w * (LG4 + w * LG6))
        val t2 = z * (LG1 + w * (LG3 + w * (LG5 + w * LG7)))
        val r = t2 + t1
        val hfsq = 0.5 * f * f
        return s * (hfsq + r)
    }

    private fun highWord(x: Double): Int = (x.toRawBits() ushr 32).toInt()
    private fun lowWord(x: Double): Int = x.toRawBits().toInt()
    private fun fromWords(high: Int, low: Int): Double =
        Double.fromBits((high.toLong() shl 32) or (low.toLong() and 0xffffffffL))

    private const val TWO54 = 1.80143985094819840000e+16
    private const val IVLN2HI = 1.44269504072144627571e+00
    private const val IVLN2LO = 1.67517131648865118353e-10
    private const val LG1 = 6.666666666666735130e-01
    private const val LG2 = 3.999999999940941908e-01
    private const val LG3 = 2.857142874366239149e-01
    private const val LG4 = 2.222219843214978396e-01
    private const val LG5 = 1.818357216161805012e-01
    private const val LG6 = 1.531383769920937332e-01
    private const val LG7 = 1.479819860511658591e-01
}
