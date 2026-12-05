package app.pocketkit.engines.utilities.qr

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.fail

/** Loads fixtures written by parity/harness/qr-generator/harness.mjs. */
internal object QrFixtures {
    private val root: File by lazy {
        val dir = System.getProperty("pocketkit.fixtures") ?: error("pocketkit.fixtures is not set")
        File(dir, "qr-generator")
    }

    fun load(name: String): JsonObject =
        kotlinx.serialization.json.Json.parseToJsonElement(File(root, name).readText()).jsonObject

    fun cases(name: String): List<JsonObject> = load(name)["cases"]!!.jsonArray.map { it.jsonObject }
}

internal val JsonElement?.str: String? get() = if (this == null || this is JsonNull) null else jsonPrimitive.content
internal val JsonElement?.int: Int? get() = if (this == null || this is JsonNull) null else jsonPrimitive.intOrNull
internal val JsonElement?.bool: Boolean? get() = if (this == null || this is JsonNull) null else jsonPrimitive.booleanOrNull
internal val JsonElement?.strings: List<String> get() = (this as? JsonArray)?.map { it.jsonPrimitive.content } ?: emptyList()

/** Fields as the site sees them: a missing key is `undefined` (null here). */
internal fun JsonElement.fieldMap(): Map<String, String?> =
    jsonObject.mapValues { (_, v) -> if (v is JsonPrimitive && !v.isString && v.content == "null") null else v.jsonPrimitive.content }

internal fun QrMatrix.rows(): List<String> = (0 until size).map { r ->
    buildString { for (c in 0 until size) append(if (isDark(r, c)) '1' else '0') }
}

internal fun assertRows(expected: List<String>, actual: QrMatrix, context: String) {
    assertEquals(expected.size, actual.size, "$context: size")
    val rows = actual.rows()
    for (r in expected.indices) {
        if (expected[r] != rows[r]) fail("$context: row $r differs\nexpected ${expected[r]}\nactual   ${rows[r]}")
    }
}

internal fun describeText(s: String): String =
    s.take(40).map { if (it.code < 32 || it.code in 0xd800..0xdfff) "\\u%04x".format(it.code) else it.toString() }.joinToString("")
