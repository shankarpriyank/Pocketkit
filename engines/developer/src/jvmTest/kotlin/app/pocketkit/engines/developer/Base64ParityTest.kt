package app.pocketkit.engines.developer

import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.InputSpec
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/** Expected values come from the site's own functions, run by `parity/harness/base64/harness.mjs` in Node 26. */
class Base64ParityTest {
    private val engine = Base64Engine()

    @Test fun textTabMatchesTheSite() {
        val m = Mismatches("base64 text")
        for (case in DeveloperFixtures.cases("base64", "text.json")) {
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
                    m.check("$name text", expect.str("text"), result.value)
                    m.check("$name format", if (decoding) TextFormat.Plain else TextFormat.Mono, result.format)
                    val input = case.str("input")
                    // The site's status line; nothing to say for empty input.
                    m.check("$name status", if (input.isEmpty()) null else expect.str("status"), result.summary?.detail)
                    m.check("$name binary notice", expect.strOrNull("binaryNotice"), result.summary?.notice?.text)
                }
            }
        }
        m.assertNone()
    }

    @Test fun formatBytesMatchesTheSite() {
        val m = Mismatches("formatBytes")
        for (case in DeveloperFixtures.cases("base64", "format-bytes.json")) {
            val bytes = case.str("bytes").toLong()
            m.check("formatBytes($bytes)", case.str("expect"), formatBytes(bytes))
        }
        m.assertNone()
    }

    @Test fun signatureSniffingMatchesTheSite() {
        val m = Mismatches("sniffSignature")
        for (case in DeveloperFixtures.cases("base64", "sniff.json")) {
            val hex = case.str("hex")
            m.check("sniff($hex)", case.strOrNull("expect"), sniffMime(DeveloperFixtures.hexToBytes(hex)))
        }
        m.assertNone()
    }

    @Test fun defaultOptionsEncode() {
        // The text-selection menu's "Base64 encode" runs with no preset and no choices.
        val spec = engine.spec()
        val options = Options.merge(spec, Preset.Empty, emptyMap())
        val result = runBlocking { engine.run(ToolInput.Text("Hello, World!"), options) }
        assertIs<ToolResult.Text>(result)
        assertEquals("SGVsbG8sIFdvcmxkIQ==", result.value)
    }

    @Test fun specIsALiveTextTool() {
        for (preset in listOf(Preset.Empty, Preset(mapOf("dir" to "decode")), Preset(mapOf("tab" to "file")))) {
            val spec = engine.spec(preset)
            assertEquals("base64", spec.implId)
            assertEquals(ToolLayout.Text, spec.layout)
            assertEquals(RunMode.Live, spec.runMode)
            assertIs<InputSpec.Text>(spec.input)
            assertEquals(setOf("dir", "urlSafe"), spec.options.map { it.key }.toSet())
        }
    }
}
