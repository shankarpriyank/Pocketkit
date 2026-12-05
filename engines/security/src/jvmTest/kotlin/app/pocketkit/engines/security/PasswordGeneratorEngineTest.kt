package app.pocketkit.engines.security

import app.pocketkit.engine.FixedRandomSource
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.SectionStyle
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.Tone
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolException
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.isVisible
import app.pocketkit.engines.security.PasswordGeneratorFixtures.cases
import app.pocketkit.engines.security.PasswordGeneratorFixtures.bool
import app.pocketkit.engines.security.PasswordGeneratorFixtures.int
import app.pocketkit.engines.security.PasswordGeneratorFixtures.num
import app.pocketkit.engines.security.PasswordGeneratorFixtures.number
import app.pocketkit.engines.security.PasswordGeneratorFixtures.obj
import app.pocketkit.engines.security.PasswordGeneratorFixtures.str
import app.pocketkit.engines.security.PasswordGeneratorFixtures.strings
import app.pocketkit.engines.security.PasswordGeneratorFixtures.toOptionValue
import app.pocketkit.engines.security.PasswordGeneratorFixtures.hexToBytes
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

class PasswordGeneratorEngineTest {

    /** The registry presets of the seven tools backed by this implementation. */
    private val presets = mapOf(
        "password-generator" to Preset(mapOf("mode" to "password")),
        "passphrase-generator" to Preset(mapOf("mode" to "passphrase")),
        "random-string" to Preset(mapOf("mode" to "random")),
        "secret-generator" to Preset(mapOf("mode" to "secret")),
        "random-hex" to Preset(mapOf("mode" to "random", "alphabet" to "hex")),
        "random-base64" to Preset(mapOf("mode" to "secret")),
        "pin-generator" to Preset(mapOf("mode" to "random", "alphabet" to "digits")),
    )

    private fun run(engine: PasswordGeneratorEngine, preset: Preset, user: Map<String, Any?> = emptyMap()): ToolResult =
        runBlocking { engine.run(ToolInput.None, Options.merge(engine.spec(preset), preset, user)) }

    private fun fixed(hex: String) = PasswordGeneratorEngine(FixedRandomSource(hexToBytes(hex)))

    /** Every registry tool, with the site's defaults plus the options the person changed, gives what the page shows. */
    @Test
    fun wholeFlowMatchesTheSitePerTool() {
        val failures = mutableListOf<String>()
        val all = cases("engine.json")
        for ((index, case) in all.withIndex()) {
            val tool = case.str("tool")
            val preset = Preset(case.obj("preset").mapValues { it.value.toOptionValue() })
            assertEquals(presets.getValue(tool), preset, "fixture preset for $tool")
            val user = case.obj("user").entries.associate { (key, value) ->
                when (key) {
                    // The key size is a Choice, so the shell hands it over as a string.
                    "secretBytes" -> "bytes" to value.jsonPrimitive.content.toDouble().toInt().toString()
                    else -> key to value.toOptionValue()
                }
            } + ("count" to case.obj("state").num("count"))
            val expected = case.strings("values")
            val label = "#$index $tool ${case.obj("user")}"
            val engine = fixed(case.str("stream"))
            if (expected.first().isEmpty()) {
                // The site shows an empty result here; Pocketkit explains what to change instead.
                val error = assertFailsWith<ToolException>(label) { run(engine, preset, user) }.error
                assertIs<ToolError.InvalidInput>(error, label)
                continue
            }
            val result = run(engine, preset, user)
            if (result !is ToolResult.Text) {
                failures += "$label: not text: $result"
                continue
            }
            fun check(what: String, want: Any?, got: Any?) {
                if (want != got) failures += "$label $what: expected <$want> but was <$got>"
            }
            check("value", expected.first(), result.value)
            check("format", TextFormat.Mono, result.format)
            val more = result.sections.firstOrNull { it.title == "More" }
            check("more", expected.drop(1), more?.items?.map { it.value } ?: emptyList<String>())
            if (more != null) check("more style", SectionStyle.Copyable, more.style)
            val meter = result.summary?.meter
            check("meter label", case.str("label"), meter?.label)
            check("meter fraction", (case.int("level") + 1) / 5f, meter?.fraction)
            check("detail", case.str("detail"), result.summary?.detail)
            val encodings = case["encodings"]!!
            val section = result.sections.firstOrNull { it.title == "Same key, other encodings" }
            if (encodings is JsonNull) {
                check("encodings", null, section)
            } else {
                val want = encodings.jsonArray.map { pair -> pair.jsonArray.let { it[0].jsonPrimitive.content to it[1].jsonPrimitive.content } }
                check("encodings", want, section?.items?.map { it.label to it.value })
                check("encodings style", SectionStyle.Copyable, section?.style)
            }
        }
        if (failures.isNotEmpty()) fail("${failures.size} mismatches in ${all.size} cases\n" + failures.take(25).joinToString("\n"))
    }

    @Test
    fun everyToolIsALiveGeneratorWithoutInput() {
        val engine = PasswordGeneratorEngine()
        assertEquals("password-generator", engine.implId)
        for ((tool, preset) in presets + ("(no preset)" to Preset.Empty)) {
            val spec = engine.spec(preset)
            assertEquals("password-generator", spec.implId, tool)
            assertEquals(InputSpec.None, spec.input, tool)
            assertEquals(ToolLayout.Generator, spec.layout, tool)
            assertEquals(RunMode.Live, spec.runMode, tool)
            assertTrue(spec.output.canCopy, tool)
            assertEquals(spec.options.map { it.key }.toSet().size, spec.options.size, "$tool has duplicate keys")
        }
    }

    @Test
    fun eachPresetGetsItsOwnOptions() {
        val engine = PasswordGeneratorEngine()
        fun keys(tool: String) = engine.spec(presets.getValue(tool)).options.map { it.key }
        assertEquals(listOf("length", "upper", "lower", "digits", "symbols", "avoidAmbiguous", "count"), keys("password-generator"))
        assertEquals(keys("password-generator"), engine.spec(Preset.Empty).options.map { it.key })
        assertEquals(listOf("words", "separator", "capitalize", "includeNumber", "count"), keys("passphrase-generator"))
        assertEquals(listOf("length", "alphabet", "custom", "count"), keys("random-string"))
        // A preset that fixes the alphabet hides the alphabet picker.
        assertEquals(listOf("length", "count"), keys("random-hex"))
        assertEquals(listOf("length", "count"), keys("pin-generator"))
        assertEquals(listOf("bytes", "count"), keys("secret-generator"))
        assertEquals(keys("secret-generator"), keys("random-base64"))
    }

    @Test
    fun passwordSpecFollowsTheDesign() {
        val options = PasswordGeneratorEngine().spec(presets.getValue("password-generator")).options
        val length = assertIs<OptionSpec.Slider>(options[0])
        assertEquals(listOf("Length", 6.0, 128.0, 1.0, 20.0), listOf(length.label, length.min, length.max, length.step, length.default))
        val toggles = options.drop(1).take(5).map { assertIs<OptionSpec.Toggle>(it) }
        assertEquals(
            listOf(
                Triple("Capital letters", "A–Z", true),
                Triple("Small letters", "a–z", true),
                Triple("Numbers", "0–9", true),
                Triple("Symbols", "! @ # $ % &", true),
                Triple("Skip look-alikes", "No l, 1, O or 0", false),
            ),
            toggles.map { Triple(it.label, it.subtitle, it.default) },
        )
        val count = assertIs<OptionSpec.Slider>(options.last())
        assertEquals(listOf("How many", 1.0, 50.0, 1.0), listOf(count.label, count.min, count.max, count.default))
    }

    @Test
    fun specDefaultsAreTheSites() {
        val engine = PasswordGeneratorEngine()
        fun defaults(tool: String): Map<String, Any?> {
            val preset = presets.getValue(tool)
            return Options.merge(engine.spec(preset), preset, emptyMap()).values
        }
        assertEquals(
            mapOf("mode" to "password", "length" to 20.0, "upper" to true, "lower" to true, "digits" to true, "symbols" to true, "avoidAmbiguous" to false, "count" to 1.0),
            defaults("password-generator"),
        )
        assertEquals(
            mapOf("mode" to "passphrase", "words" to 6.0, "separator" to "-", "capitalize" to true, "includeNumber" to true, "count" to 1.0),
            defaults("passphrase-generator"),
        )
        assertEquals(mapOf("mode" to "random", "length" to 32.0, "alphabet" to "alnum", "custom" to "", "count" to 1.0), defaults("random-string"))
        assertEquals(mapOf("mode" to "random", "alphabet" to "hex", "length" to 32.0, "count" to 1.0), defaults("random-hex"))
        assertEquals(mapOf("mode" to "random", "alphabet" to "digits", "length" to 32.0, "count" to 1.0), defaults("pin-generator"))
        assertEquals(mapOf("mode" to "secret", "bytes" to "32", "count" to 1.0), defaults("secret-generator"))
    }

    @Test
    fun randomStringOffersEveryAlphabetAndShowsCustomOnlyWhenChosen() {
        val preset = presets.getValue("random-string")
        val options = PasswordGeneratorEngine().spec(preset).options
        val alphabet = assertIs<OptionSpec.Choice>(options.first { it.key == "alphabet" })
        assertEquals(listOf("alnum", "lower", "hex", "digits", "base58", "custom"), alphabet.choices.map { it.value })
        val custom = options.first { it.key == "custom" }
        assertTrue(!Options(mapOf("alphabet" to "alnum")).isVisible(custom))
        assertTrue(Options(mapOf("alphabet" to "custom")).isVisible(custom))
        val pin = PasswordGeneratorEngine().spec(presets.getValue("pin-generator")).options
        assertEquals("Digits", pin.first().label)
    }

    @Test
    fun secretKeySizesAreTheSites() {
        val bytes = assertIs<OptionSpec.Choice>(PasswordGeneratorEngine().spec(presets.getValue("secret-generator")).options.first())
        assertEquals(listOf("16", "24", "32", "48", "64"), bytes.choices.map { it.value })
        assertEquals(listOf("128-bit", "192-bit", "256-bit", "384-bit", "512-bit"), bytes.choices.map { it.label })
        assertEquals("32", bytes.default)
    }

    @Test
    fun noCharacterSetsIsSomethingThePersonCanFix() {
        val preset = presets.getValue("password-generator")
        val error = assertFailsWith<ToolException> {
            run(PasswordGeneratorEngine(), preset, mapOf("upper" to false, "lower" to false, "digits" to false, "symbols" to false))
        }.error
        assertIs<ToolError.InvalidInput>(error)
    }

    @Test
    fun emptyCustomAlphabetIsSomethingThePersonCanFix() {
        val error = assertFailsWith<ToolException> {
            run(PasswordGeneratorEngine(), presets.getValue("random-string"), mapOf("alphabet" to "custom", "custom" to ""))
        }.error
        assertIs<ToolError.InvalidInput>(error)
    }

    @Test
    fun separatorIsCutToThreeCharactersLikeTheSitesField() {
        val stream = "0123456789abcdeffedcba9876543210a1b2c3d4e5f60718293a4b5c6d7e8f90"
        val preset = presets.getValue("passphrase-generator")
        val long = run(fixed(stream), preset, mapOf("separator" to "+=+=+")) as ToolResult.Text
        val short = run(fixed(stream), preset, mapOf("separator" to "+=+")) as ToolResult.Text
        assertEquals(short.value, long.value)
        assertTrue(long.value.contains("+=+"))
    }

    @Test
    fun meterToneFollowsTheSitesColours() {
        val preset = presets.getValue("password-generator")
        fun meter(user: Map<String, Any?>) = (run(PasswordGeneratorEngine(), preset, user) as ToolResult.Text).summary!!.meter!!
        val weak = meter(mapOf("length" to 6.0, "upper" to false, "lower" to false, "symbols" to false))
        assertEquals(Triple("Weak", 0.2f, Tone.Danger), Triple(weak.label, weak.fraction, weak.tone))
        val fair = meter(mapOf("length" to 8.0, "symbols" to false))
        assertEquals(Triple("Fair", 0.4f, Tone.Warning), Triple(fair.label, fair.fraction, fair.tone))
        val strong = meter(mapOf("length" to 12.0, "symbols" to false))
        assertEquals(Triple("Strong", 0.6f, Tone.Success), Triple(strong.label, strong.fraction, strong.tone))
        val excellent = meter(emptyMap())
        assertEquals(Triple("Excellent", 1f, Tone.Success), Triple(excellent.label, excellent.fraction, excellent.tone))
    }

    @Test
    fun unknownModeFallsBackToPasswordLikeTheSite() {
        val bogus = Preset(mapOf("mode" to "bogus", "alphabet" to "custom"))
        val engine = PasswordGeneratorEngine()
        assertEquals(engine.spec(Preset.Empty), engine.spec(bogus))
        val result = run(engine, bogus) as ToolResult.Text
        assertEquals(20, result.value.length)
    }

    @Test
    fun presetCannotPickTheCustomAlphabet() {
        // presetString only accepts alnum, lower, hex, digits or base58 from a preset.
        val preset = Preset(mapOf("mode" to "random", "alphabet" to "custom"))
        val spec = PasswordGeneratorEngine().spec(preset)
        assertEquals("alnum", assertIs<OptionSpec.Choice>(spec.options.first { it.key == "alphabet" }).default)
    }

    @Test
    fun secureSourceGivesFreshValues() {
        val engine = PasswordGeneratorEngine()
        val preset = presets.getValue("password-generator")
        val a = (run(engine, preset) as ToolResult.Text).value
        val b = (run(engine, preset) as ToolResult.Text).value
        assertEquals(20, a.length)
        assertNotEquals(a, b)
        val secret = run(engine, presets.getValue("secret-generator")) as ToolResult.Text
        assertTrue(Regex("[0-9a-f]{64}").matches(secret.value))
    }

    @Test
    fun oneValueByDefaultAndNoMoreSection() {
        val result = run(PasswordGeneratorEngine(), presets.getValue("password-generator")) as ToolResult.Text
        assertNull(result.sections.firstOrNull { it.title == "More" })
    }

    @Test
    fun exposedInTheSecurityList() {
        assertEquals(listOf("password-generator"), securityEngines.map { it.implId })
    }
}
