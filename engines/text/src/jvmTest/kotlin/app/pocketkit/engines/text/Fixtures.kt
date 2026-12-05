package app.pocketkit.engines.text

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File

/** Reads fixtures written by the Node harnesses under parity/fixtures (system property `pocketkit.fixtures`). */
object Fixtures {
    private val root: File by lazy {
        File(System.getProperty("pocketkit.fixtures") ?: error("pocketkit.fixtures is not set"))
    }

    fun load(path: String): JsonObject = Json.parseToJsonElement(File(root, path).readText()).jsonObject
}

val JsonElement.str: String get() = jsonPrimitive.content
val JsonElement.int: Int get() = jsonPrimitive.int
val JsonElement.arr: JsonArray get() = jsonArray
val JsonElement.obj: JsonObject get() = jsonObject

/** A JSON value as String, Boolean, Long, Double or null, the way presets and options arrive. */
fun JsonElement.toValue(): Any? = when (this) {
    is JsonNull -> null
    is JsonPrimitive -> when {
        isString -> content
        booleanOrNull != null -> booleanOrNull
        longOrNull != null -> longOrNull
        else -> doubleOrNull
    }
    is JsonArray -> map { it.toValue() }
    is JsonObject -> mapValues { it.value.toValue() }
}
