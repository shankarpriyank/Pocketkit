package app.pocketkit.engines.developer

import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolResult
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.boolean
import kotlin.test.Test

/** Expected values come from the site's own functions, run by `parity/harness/url-encoder/harness.mjs` in Node 26. */
class UrlEncoderParityTest {
    private val engine = UrlEncoderEngine()

    @Test fun encodeAndDecodeMatchTheSite() {
        val m = Mismatches("url-encoder text")
        for (case in DeveloperFixtures.cases("url-encoder", "text.json")) {
            val name = case.str("name")
            val expect = case.obj("expect")
            val error = expect.strOrNull("error")
            val decoding = (case.obj("options").strOrNull("dir") ?: case.obj("preset").strOrNull("dir")) == "decode"
            when (val outcome = engine.runCase(case)) {
                is Outcome.Failed -> {
                    val e = outcome.error.error
                    m.check("$name error", error, (e as? ToolError.InvalidInput)?.message ?: e.toString())
                }
                is Outcome.Ok -> {
                    if (error != null) {
                        m.note("$name: expected error \"$error\" but got a result")
                        continue
                    }
                    val result = outcome.result
                    if (result !is ToolResult.Text) {
                        m.note("$name: expected ToolResult.Text, got $result")
                        continue
                    }
                    m.check("$name out", expect.str("out"), result.value)
                    m.check("$name format", if (decoding) TextFormat.Plain else TextFormat.Mono, result.format)
                    m.check("$name status", expect.str("status"), result.summary?.detail)
                    val parts = expect["parts"]!!.toPairs()
                    val params = expect["params"]!!.toPairs()
                    val sections = result.sections.associate { s -> s.title to s.items.map { it.label to it.value } }
                    m.check("$name parts", parts, sections[UrlEncoderEngine.PARTS_TITLE] ?: emptyList<Pair<String, String>>())
                    m.check("$name params", params, sections[UrlEncoderEngine.PARAMS_TITLE] ?: emptyList<Pair<String, String>>())
                }
            }
        }
        m.assertNone()
    }

    @Test fun parseUrlMatchesTheSite() {
        val m = Mismatches("parseUrl")
        for (case in DeveloperFixtures.cases("url-encoder", "parse-url.json")) {
            val input = case.str("input")
            val expect = case.obj("expect")
            val actual = parseUrlTables(input)
            val parts = expect["parts"]!!.jsonArray.map {
                it.jsonObject.str("label") to it.jsonObject.str("value")
            }
            m.check("parseUrl(\"$input\").valid", expect["valid"]!!.jsonPrimitive.boolean, actual.valid)
            m.check("parseUrl(\"$input\").parts", parts, actual.parts)
            m.check("parseUrl(\"$input\").params", expect["params"]!!.toPairs(), actual.params)
        }
        m.assertNone()
    }

    @Test fun codecMatchesEcmaScript() {
        val m = Mismatches("encodeURI / encodeURIComponent / decodeURIComponent")
        val fixture = DeveloperFixtures.load("url-encoder", "codec.json")
        for (case in fixture["encode"]!!.jsonArray.map { it.jsonObject }) {
            val input = case.str("input")
            for (mode in UrlEncodeMode.entries) {
                val expected = case[mode.key]!!.let { if (it is JsonNull) null else it.jsonPrimitive.content }
                val actual = try {
                    urlEncode(input, mode)
                } catch (e: UriMalformedException) {
                    null
                }
                m.check("encode(${input.map { it.code }}, ${mode.key})", expected, actual)
            }
        }
        for (case in fixture["decode"]!!.jsonArray.map { it.jsonObject }) {
            val input = case.str("input")
            for ((key, plus) in listOf("plus" to true, "keep" to false)) {
                val expected = case[key]!!.let { if (it is JsonNull) null else it.jsonPrimitive.content }
                val actual = try {
                    urlDecode(input, plus)
                } catch (e: UriMalformedException) {
                    null
                }
                m.check("decode($input, plusAsSpace=$plus)", expected, actual)
            }
        }
        m.assertNone()
    }
}
