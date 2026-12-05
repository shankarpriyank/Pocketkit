package app.pocketkit.engines.utilities.units

import app.pocketkit.engines.utilities.units.UnitFixtures.Mismatches
import app.pocketkit.engines.utilities.units.UnitFixtures.assertSameDouble
import app.pocketkit.engines.utilities.units.UnitFixtures.double
import app.pocketkit.engines.utilities.units.UnitFixtures.hex
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

/** Unit tables, value parsing, number formatting and every unit pair, against the site's own code. */
class UnitMathTest {

    @Test fun categoriesAndUnitsMatchTheSite() {
        val expected = UnitFixtures.load("units.json")["categories"]!!.arr
        assertEquals(expected.map { it.obj["id"]!!.str }, UnitCatalog.categories.map { it.id })
        expected.zip(UnitCatalog.categories).forEach { (e, category) ->
            assertEquals(e.obj["name"]!!.str, category.name)
            val units = e.obj["units"]!!.arr
            assertEquals(units.map { it.obj["id"]!!.str }, category.units.map { it.id }, "unit ids of ${category.id}")
            units.zip(category.units).forEach { (u, unit) ->
                val where = "${category.id}/${unit.id}"
                assertEquals(u.obj["name"]!!.str, unit.name, where)
                assertEquals(u.obj["symbol"]!!.str, unit.symbol, where)
                when (u.obj["kind"]!!.str) {
                    "factor" -> assertSameDouble(u.obj["factor"]!!.str, assertIs<FactorUnit>(unit, where).factor, where)
                    else -> assertIs<FormulaUnit>(unit, where)
                }
            }
        }
        assertEquals(11, UnitCatalog.categories.size)
        assertEquals(92, UnitCatalog.categories.sumOf { it.units.size })
    }

    @Test fun valueFieldIsReadLikeTheSite() {
        val cases = UnitFixtures.load("parse.json")["cases"]!!.arr
        val m = Mismatches("parse")
        for (case in cases) {
            val input = case.obj["input"]!!.str
            val parsedHex = case.obj["parsed"]!!.str
            val valid = case.obj["valid"]!!.bool
            val raw = UnitText.jsNumber(input.replace(",", ""))
            val sameRaw = if (double(parsedHex).isNaN()) raw.isNaN() else hex(raw) == parsedHex
            m.check(sameRaw) { "Number(${quote(input)}): expected ${double(parsedHex)}, got $raw" }
            val read = UnitText.readValue(input)
            m.check((read != null) == valid && (read == null || hex(read) == parsedHex)) {
                "readValue(${quote(input)}): expected valid=$valid ${double(parsedHex)}, got $read"
            }
        }
        m.assertNone()
    }

    @Test fun numbersPrintLikeTheSite() {
        val cases = UnitFixtures.load("format.json")["cases"]!!.arr
        val m = Mismatches("format")
        for (case in cases) {
            val x = double(case.arr[0].str)
            val expected = case.arr[1].str
            val actual = UnitText.format(x)
            m.check(actual == expected) { "x(${case.arr[0].str} = $x): expected $expected, got $actual" }
        }
        m.assertNone()
    }

    @Test fun everyUnitPairConvertsLikeTheSite() {
        val fixture = UnitFixtures.load("pairs.json")
        val values = fixture["values"]!!.arr.map { it.str }
        val m = Mismatches("pair")
        for (c in fixture["categories"]!!.arr) {
            val category = UnitCatalog.category(c.obj["id"]!!.str)!!
            for (pair in c.obj["pairs"]!!.arr) {
                val from = category.units.first { it.id == pair.obj["from"]!!.str }
                val to = category.units.first { it.id == pair.obj["to"]!!.str }
                pair.obj["results"]!!.arr.forEachIndexed { i, r ->
                    val value = UnitText.readValue(values[i])!!
                    val converted = convert(value, from, to)
                    val where = "${category.id} ${values[i]} ${from.id}->${to.id}"
                    m.check(hex(converted) == r.arr[0].str) { "$where: expected ${double(r.arr[0].str)}, got $converted" }
                    val text = UnitText.format(converted)
                    m.check(text == r.arr[1].str) { "$where: expected text ${r.arr[1].str}, got $text" }
                }
            }
        }
        m.assertNone()
    }

    @Test fun temperatureFormulas() {
        val t = UnitCatalog.category("temperature")!!
        fun c(value: Double, from: String, to: String) = convert(value, t.unit(from)!!, t.unit(to)!!)
        assertEquals(212.0, c(100.0, "c", "f"))
        assertEquals(-40.0, c(-40.0, "f", "c"))
        assertEquals(273.15, c(0.0, "c", "k"))
        assertEquals(491.66999999999996, c(0.0, "c", "r"))
        assertEquals("491.67", UnitText.format(c(0.0, "c", "r")))
        assertNull(t.unit("x"))
    }

    private fun quote(s: String) = buildString {
        append('"')
        for (ch in s) if (ch.code in 0x20..0x7e) append(ch) else append("\\u" + ch.code.toString(16).padStart(4, '0'))
        append('"')
    }
}
