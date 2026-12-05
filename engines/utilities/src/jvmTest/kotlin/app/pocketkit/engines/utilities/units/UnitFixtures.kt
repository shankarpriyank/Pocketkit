package app.pocketkit.engines.utilities.units

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/** Reads `parity/fixtures/unit-converter/` (written by `parity/harness/unit-converter/harness.mjs`). */
internal object UnitFixtures {
    private val dir: File by lazy {
        val root = System.getProperty("pocketkit.fixtures") ?: error("System property pocketkit.fixtures is not set")
        File(root, "unit-converter")
    }

    fun load(name: String): JsonObject = Json.parseToJsonElement(File(dir, name).readText()).jsonObject

    /** Fixtures store doubles as the hex of their IEEE-754 bits, so NaN, ±Infinity and -0 survive. */
    fun double(hex: String): Double = Double.fromBits(hex.toULong(16).toLong())

    fun hex(x: Double): String = x.toRawBits().toULong().toString(16).padStart(16, '0')

    /** Same double, including the sign of zero; any NaN equals NaN. */
    fun assertSameDouble(expectedHex: String, actual: Double, message: String) {
        val expected = double(expectedHex)
        if (expected.isNaN()) {
            assertTrue(actual.isNaN(), "$message: expected NaN, got $actual")
        } else {
            assertEquals(expectedHex, hex(actual), "$message: expected $expected, got $actual")
        }
    }

    /** Fails once with the first few mismatches and the total, instead of stopping at the first. */
    class Mismatches(private val what: String) {
        private val lines = mutableListOf<String>()
        var checked = 0
            private set

        fun check(ok: Boolean, line: () -> String) {
            checked++
            if (!ok) lines += line()
        }

        fun assertNone() {
            if (lines.isNotEmpty()) {
                fail("${lines.size} of $checked $what cases differ:\n" + lines.take(25).joinToString("\n"))
            }
            assertTrue(checked > 0, "No $what cases were checked")
        }
    }
}

internal val JsonElement.str: String get() = jsonPrimitive.content
internal val JsonElement.bool: Boolean get() = jsonPrimitive.booleanOrNull ?: error("Not a boolean: $this")
internal val JsonElement.arr: JsonArray get() = jsonArray
internal val JsonElement.obj: JsonObject get() = jsonObject
internal val JsonElement.strOrNull: String? get() = (this as? JsonPrimitive)?.takeIf { it.isString }?.contentOrNull

/** A JSON preset as the registry would hand it over: strings stay strings, numbers become Long or Double. */
internal fun JsonObject.toPresetValues(): Map<String, Any?> = mapValues { (_, v) ->
    val p = v.jsonPrimitive
    when {
        p.isString -> p.content
        p.booleanOrNull != null -> p.booleanOrNull
        p.longOrNull != null -> p.longOrNull
        else -> p.doubleOrNull
    }
}
