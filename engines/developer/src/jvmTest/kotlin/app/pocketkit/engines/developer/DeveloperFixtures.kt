package app.pocketkit.engines.developer

import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolException
import kotlinx.coroutines.runBlocking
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
import kotlin.test.fail

/** Reads `parity/fixtures/<impl>/<name>`, written by `parity/harness/<impl>/harness.mjs`. */
internal object DeveloperFixtures {
    private val root: File by lazy {
        val base = System.getProperty("pocketkit.fixtures")
            ?: error("Set the pocketkit.fixtures system property to the parity/fixtures folder")
        File(base)
    }

    fun load(impl: String, name: String): JsonObject =
        Json.parseToJsonElement(File(File(root, impl), name).readText()).jsonObject

    fun cases(impl: String, name: String, key: String = "cases"): List<JsonObject> {
        val cases = load(impl, name)[key]!!.jsonArray.map { it.jsonObject }
        check(cases.isNotEmpty()) { "$impl/$name has no $key" }
        return cases
    }

    fun hexToBytes(hex: String): ByteArray = ByteArray(hex.length / 2) { i ->
        hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
    }
}

internal fun JsonObject.str(key: String): String = this[key]!!.jsonPrimitive.content
internal fun JsonObject.strOrNull(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.content
internal fun JsonObject.obj(key: String): JsonObject = this[key]!!.jsonObject

/** A JSON object as option values the shell would pass. */
internal fun JsonObject.toOptionMap(): Map<String, Any?> = mapValues { (_, v) -> v.toOptionValue() }

internal fun JsonElement.toOptionValue(): Any? = when (this) {
    is JsonNull -> null
    is JsonPrimitive -> if (isString) content else booleanOrNull ?: content.toDouble()
    is JsonArray, is JsonObject -> error("Unexpected option value $this")
}

/** `[[a, b], ...]` as pairs. */
internal fun JsonElement.toPairs(): List<Pair<String, String>> =
    jsonArray.map { it.jsonArray.let { p -> p[0].jsonPrimitive.content to p[1].jsonPrimitive.content } }

/** Outcome of running one fixture case through an engine the way the shell would. */
internal sealed interface Outcome {
    data class Ok(val result: ToolResult) : Outcome
    data class Failed(val error: ToolException) : Outcome
}

internal fun ToolEngine.runCase(case: JsonObject): Outcome {
    val preset = Preset(case.obj("preset").toOptionMap())
    val spec = spec(preset)
    val options = Options.merge(spec, preset, case.obj("options").toOptionMap())
    return try {
        Outcome.Ok(runBlocking { run(ToolInput.Text(case.str("input")), options) })
    } catch (e: ToolException) {
        Outcome.Failed(e)
    }
}

/** Collects mismatches so one run reports all of them, not just the first. */
internal class Mismatches(private val what: String) {
    private val lines = mutableListOf<String>()
    var checked = 0
        private set

    fun check(name: String, expected: Any?, actual: Any?) {
        checked++
        if (expected != actual) lines += "$name\n    expected: ${show(expected)}\n    actual:   ${show(actual)}"
    }

    fun note(line: String) {
        lines += line
    }

    fun assertNone() {
        check(checked > 0) { "$what: nothing was checked" }
        println("$what: $checked checks")
        if (lines.isNotEmpty()) {
            fail("$what: ${lines.size} mismatches of $checked checks\n" + lines.take(40).joinToString("\n"))
        }
    }

    private fun show(v: Any?): String {
        val s = v.toString()
        val escaped = buildString {
            for (c in s) if (c.code < 0x20 || c in '\uD800'..'\uDFFF') append("\\u%04x".format(c.code)) else append(c)
        }
        return if (escaped.length > 300) escaped.take(300) + "… (${s.length} chars)" else escaped
    }
}
