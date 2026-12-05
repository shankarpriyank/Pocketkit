package app.pocketkit.engine

import app.pocketkit.engine.JsNumbers.jsToFixed
import app.pocketkit.engine.JsNumbers.jsToLocaleString
import app.pocketkit.engine.JsNumbers.jsToPrecision
import app.pocketkit.engine.JsNumbers.jsToString
import kotlin.test.Test
import kotlin.test.assertEquals

/** Expected values are what V8 (Node 26) prints. */
class JsNumbersTest {
    @Test fun toStringMatchesJs() {
        assertEquals("1", jsToString(1.0))
        assertEquals("0.1", jsToString(0.1))
        assertEquals("0.30000000000000004", jsToString(0.1 + 0.2))
        assertEquals("123456789", jsToString(123456789.0))
        assertEquals("1e+21", jsToString(1e21))
        assertEquals("100000000000000000000", jsToString(1e20))
        assertEquals("0.000001", jsToString(1e-6))
        assertEquals("1e-7", jsToString(1e-7))
        assertEquals("1.5e-7", jsToString(1.5e-7))
        assertEquals("-2.5", jsToString(-2.5))
        assertEquals("0", jsToString(-0.0))
        assertEquals("NaN", jsToString(Double.NaN))
        assertEquals("1.7976931348623157e+308", jsToString(Double.MAX_VALUE))
        assertEquals("5e-324", jsToString(Double.MIN_VALUE))
        assertEquals("3.107", jsToString(3.107))
        assertEquals("12345.678", jsToString(12345.678))
    }

    /** Android's Double.toString isn't always shortest; these caught it on the emulator. */
    @Test fun toStringIsShortestOnEveryPlatform() {
        assertEquals("1e+23", jsToString(1e23))
        assertEquals("9.999999999999997e+22", jsToString(9.999999999999998e22))
        assertEquals("1e+22", jsToString(1e22))
        assertEquals("2e-7", jsToString(2e-7))
        assertEquals("123456789012345680", jsToString(123456789012345678.0))
        assertEquals("0.30000000000000004", jsToString(0.30000000000000004))
        assertEquals("4.35", jsToString(4.35))
        assertEquals("100000000000000000000", jsToString(1e20))
    }

    @Test fun toFixedRoundsTheExactValue() {
        assertEquals("1.00", jsToFixed(1.005, 2))
        assertEquals("1.01", jsToFixed(1.0051, 2))
        assertEquals("3", jsToFixed(2.5, 0))
        assertEquals("-3", jsToFixed(-2.5, 0))
        assertEquals("0.13", jsToFixed(0.125, 2))
        assertEquals("1.46", jsToFixed(1.455, 2))
        assertEquals("9.9", jsToFixed(9.95, 1))
        assertEquals("3.107", jsToFixed(3.10686, 3))
        assertEquals("-0.00", jsToFixed(-0.0001, 2))
        assertEquals("1e+21", jsToFixed(1e21, 2))
        assertEquals("0.000", jsToFixed(0.0, 3))
        assertEquals("123.4560", jsToFixed(123.456, 4))
    }

    @Test fun toLocaleStringGroupsAndRounds() {
        assertEquals("1,412", jsToLocaleString(1412.0))
        assertEquals("16,404.2", jsToLocaleString(16404.2))
        assertEquals("1.01", jsToLocaleString(1.005, maxFractionDigits = 2))
        assertEquals("1,000,000", jsToLocaleString(1e6))
        assertEquals("0.333", jsToLocaleString(1.0 / 3))
        assertEquals("2.70", jsToLocaleString(2.6998, minFractionDigits = 2, maxFractionDigits = 2))
        assertEquals("-5", jsToLocaleString(-5.0))
        assertEquals("-0", jsToLocaleString(-0.0001))
        assertEquals("1,234,567", jsToLocaleString(1234567L))
    }

    @Test fun toPrecisionMatchesJs() {
        assertEquals("3.11", jsToPrecision(3.10686, 3))
        assertEquals("1.2e+5", jsToPrecision(123456.0, 2))
        assertEquals("0.00123", jsToPrecision(0.00123, 3))
        assertEquals("1.00", jsToPrecision(0.9999, 3))
        assertEquals("1.0e-7", jsToPrecision(1e-7, 2))
        assertEquals("100", jsToPrecision(99.99, 3))
    }
}
