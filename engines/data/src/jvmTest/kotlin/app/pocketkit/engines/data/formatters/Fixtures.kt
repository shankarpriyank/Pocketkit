package app.pocketkit.engines.data.formatters

import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

object Fixtures {
    private val root: File by lazy {
        val dir = System.getProperty("pocketkit.fixtures") ?: error("pocketkit.fixtures is not set")
        File(dir)
    }

    fun load(impl: String, name: String): JsonElement = Json.parseToJsonElement(File(root, "$impl/$name").readText())
}

val JsonElement.obj: JsonObject get() = this as JsonObject
val JsonElement.arr: JsonArray get() = this as JsonArray
val JsonElement.str: String get() = jsonPrimitive.content
val JsonElement.int: Int get() = jsonPrimitive.intOrNull ?: jsonPrimitive.doubleOrNull!!.toInt()
val JsonElement.bool: Boolean get() = jsonPrimitive.booleanOrNull!!
fun JsonObject.opt(key: String): JsonElement? = this[key]?.takeUnless { it is JsonNull }

/** Turns a fixture's JSON value into the engine's value model (for direct dump tests). */
fun JsonElement.toJsValue(): JsValue = when (this) {
    JsonNull -> JsNull
    is JsonPrimitive -> when {
        isString -> JsString(content)
        booleanOrNull != null -> JsBool(booleanOrNull!!)
        else -> JsNumber(content.toDouble())
    }
    is JsonArray -> JsArray(map { it.toJsValue() }.toMutableList())
    is JsonObject -> JsObject().also { o -> forEach { (k, v) -> o[k] = v.toJsValue() } }
}

/** Collects mismatches so one run reports every failing case, then fails once. */
class Mismatches(private val name: String) {
    private val problems = ArrayList<String>()
    var checked = 0
        private set

    fun check(label: String, expected: Any?, actual: Any?) {
        checked++
        if (expected != actual) problems.add("$label\n  expected: ${show(expected)}\n  actual:   ${show(actual)}")
    }

    fun fail(label: String, message: String) {
        checked++
        problems.add("$label\n  $message")
    }

    private fun show(x: Any?): String = if (x is String) Json.encodeToString(JsonPrimitive.serializer(), JsonPrimitive(x)).take(600) else x.toString().take(600)

    fun assertNone() {
        if (problems.isNotEmpty()) {
            throw AssertionError("$name: ${problems.size} of $checked checks failed\n\n" + problems.take(25).joinToString("\n\n"))
        }
    }
}
