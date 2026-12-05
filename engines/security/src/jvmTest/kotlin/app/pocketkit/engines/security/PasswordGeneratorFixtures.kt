package app.pocketkit.engines.security

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/** Reads `parity/fixtures/password-generator/<name>`, written by `parity/harness/password-generator/harness.mjs`. */
internal object PasswordGeneratorFixtures {
    private val root: File by lazy {
        val base = System.getProperty("pocketkit.fixtures")
            ?: error("Set the pocketkit.fixtures system property to the parity/fixtures folder")
        File(base, "password-generator")
    }

    fun load(name: String): JsonObject = Json.parseToJsonElement(File(root, name).readText()).jsonObject

    fun cases(name: String): List<JsonObject> {
        val cases = load(name)["cases"]!!.jsonArray.map { it.jsonObject }
        check(cases.isNotEmpty()) { "$name has no cases" }
        return cases
    }

    fun hexToBytes(hex: String): ByteArray = ByteArray(hex.length / 2) { i ->
        hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }

    fun JsonObject.str(key: String): String = this[key]!!.jsonPrimitive.content
    fun JsonObject.num(key: String): Double = this[key]!!.jsonPrimitive.number()
    fun JsonObject.int(key: String): Int = num(key).toInt()
    fun JsonObject.bool(key: String): Boolean = this[key]!!.jsonPrimitive.booleanOrNull!!
    fun JsonObject.obj(key: String): JsonObject = this[key]!!.jsonObject
    fun JsonObject.strings(key: String): List<String> = this[key]!!.jsonArray.map { it.jsonPrimitive.content }

    /** JSON numbers, plus the harness's "Infinity" / "-Infinity" / "NaN" strings. */
    fun JsonPrimitive.number(): Double = when (content) {
        "Infinity" -> Double.POSITIVE_INFINITY
        "-Infinity" -> Double.NEGATIVE_INFINITY
        "NaN" -> Double.NaN
        else -> content.toDouble()
    }

    /** A JSON value as the Kotlin value the shell would put into Options. */
    fun JsonElement.toOptionValue(): Any? = when (this) {
        is JsonNull -> null
        is JsonPrimitive -> if (isString) content else booleanOrNull ?: content.toDouble()
        is JsonArray, is JsonObject -> error("Unexpected option value $this")
    }
}
