package app.pocketkit.engines.security

import app.pocketkit.engine.ChoiceItem
import app.pocketkit.engine.Condition
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.JsNumbers
import app.pocketkit.engine.Meter
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.OutputSpec
import app.pocketkit.engine.Preset
import app.pocketkit.engine.RandomSource
import app.pocketkit.engine.ReportItem
import app.pocketkit.engine.ReportSection
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.SectionStyle
import app.pocketkit.engine.Summary
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.Tone
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolSpec
import app.pocketkit.engine.fail
import app.pocketkit.engine.secureRandomSource

/**
 * Passwords, passphrases, random strings and secret keys: Jellykit's `password-generator`.
 *
 * Seven registry tools share it through their preset's `mode` (and `alphabet` for random strings):
 * password-generator, passphrase-generator, random-string, random-hex, pin-generator,
 * secret-generator and random-base64. Each tool shows only its own mode's options.
 *
 * Option keys are the site's state keys. Two have no key on the site and are named here:
 * `bytes` (the secret key size) and `count` ("How many").
 */
class PasswordGeneratorEngine(
    private val random: RandomSource = secureRandomSource(),
) : ToolEngine {

    override val implId: String = "password-generator"

    private enum class Mode(val key: String) {
        Password("password"), Passphrase("passphrase"), Random("random"), Secret("secret");

        companion object {
            /** Like the site's `presetString(preset, "mode", modes) ?? "password"`. */
            fun from(value: Any?): Mode = entries.firstOrNull { value is String && it.key == value } ?: Password
        }
    }

    override fun spec(preset: Preset): ToolSpec {
        val mode = Mode.from(preset["mode"])
        val options = when (mode) {
            Mode.Password -> passwordOptions
            Mode.Passphrase -> passphraseOptions
            Mode.Random -> randomOptions(presetAlphabet(preset))
            Mode.Secret -> secretOptions
        } + countOption
        return ToolSpec(
            implId = implId,
            input = InputSpec.None,
            options = options,
            layout = ToolLayout.Generator,
            runMode = RunMode.Live,
            output = OutputSpec(canCopy = true, canSave = false, canShare = false),
            note = when (mode) {
                Mode.Passphrase -> "Word list: ${PasswordGenerator.WORDS.size} words " +
                    "(${JsNumbers.jsToFixed(JsMath.log2(PasswordGenerator.WORDS.size.toDouble()), 1)} bits per word)."
                Mode.Secret -> "256-bit (32 bytes) is the usual choice for HMAC and JWT secrets, session keys and API tokens."
                else -> "Made on this device with a secure random generator. Nothing is stored or sent."
            },
        )
    }

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val mode = Mode.from(options["mode"])
        val count = options.number("count", 1.0).toInt().coerceIn(1, MAX_COUNT)
        val values: List<String>
        val bits: Double
        var secretKey: ByteArray? = null
        when (mode) {
            Mode.Password -> {
                val password = PasswordOptions(
                    length = options.number("length", 20.0),
                    lower = options.bool("lower", true),
                    upper = options.bool("upper", true),
                    digits = options.bool("digits", true),
                    symbols = options.bool("symbols", true),
                    avoidAmbiguous = options.bool("avoidAmbiguous", false),
                )
                if (PasswordGenerator.poolSize(password) == 0) {
                    fail(ToolError.InvalidInput("Turn on at least one kind of character."))
                }
                values = List(count) { PasswordGenerator.generatePassword(random, password) }
                bits = PasswordGenerator.entropyBits(PasswordGenerator.poolSize(password), password.length)
            }
            Mode.Passphrase -> {
                val passphrase = PassphraseOptions(
                    words = options.number("words", 6.0),
                    // The site's field keeps the first three characters.
                    separator = options.string("separator", "-").take(3),
                    capitalize = options.bool("capitalize", true),
                    includeNumber = options.bool("includeNumber", true),
                )
                values = List(count) { PasswordGenerator.generatePassphrase(random, passphrase) }
                bits = PasswordGenerator.passphraseEntropy(passphrase)
            }
            Mode.Random -> {
                val length = options.number("length", 32.0)
                val alphabetKey = options.string("alphabet").takeIf { it in PasswordGenerator.ALPHABETS || it == CUSTOM } ?: "alnum"
                val alphabet = if (alphabetKey == CUSTOM) options.string(CUSTOM) else PasswordGenerator.ALPHABETS.getValue(alphabetKey)
                if (alphabet.isEmpty()) fail(ToolError.InvalidInput("Type the characters to use."))
                values = List(count) { PasswordGenerator.randomString(random, length, alphabet) }
                bits = PasswordGenerator.entropyBits(PasswordGenerator.distinctCount(alphabet), length)
            }
            Mode.Secret -> {
                val size = options.int("bytes", DEFAULT_KEY_BYTES).takeIf { it in 1..MAX_KEY_BYTES } ?: DEFAULT_KEY_BYTES
                val keys = List(count) { PasswordGenerator.randomBytes(random, size) }
                secretKey = keys.first()
                values = keys.map(PasswordGenerator::toHex)
                bits = 8.0 * size
            }
        }

        val sections = buildList {
            secretKey?.let(PasswordGenerator::secretEncodings)?.let { encodings ->
                add(
                    ReportSection(
                        title = "Same key, other encodings",
                        items = encodings.map { (name, value) -> ReportItem(name, value) },
                        style = SectionStyle.Copyable,
                    ),
                )
            }
            if (values.size > 1) {
                add(
                    ReportSection(
                        title = "More",
                        items = values.drop(1).mapIndexed { i, value -> ReportItem("${i + 2}", value) },
                        style = SectionStyle.Copyable,
                    ),
                )
            }
        }
        return ToolResult.Text(
            value = values.first(),
            format = TextFormat.Mono,
            summary = Summary(detail = PasswordGenerator.meterDetail(bits), meter = meter(bits)),
            sections = sections,
        )
    }

    /** The site's five-segment meter: red when weak, yellow when fair, green from strong up. */
    private fun meter(bits: Double): Meter {
        val strength = PasswordGenerator.strength(bits)
        val tone = when {
            strength.level < 1 -> Tone.Danger
            strength.level < 2 -> Tone.Warning
            else -> Tone.Success
        }
        return Meter(fraction = (strength.level + 1) / 5f, label = strength.label, tone = tone)
    }

    /** A number option, falling back to [default] for NaN so clamping behaves. */
    private fun Options.number(key: String, default: Double): Double = double(key, default).takeUnless { it.isNaN() } ?: default

    /** Like the site's `presetString(preset, "alphabet", [alnum, lower, hex, digits, base58])`. */
    private fun presetAlphabet(preset: Preset): String? =
        (preset["alphabet"] as? String)?.takeIf { it in PasswordGenerator.ALPHABETS }

    private val passwordOptions = listOf(
        OptionSpec.Slider("length", "Length", min = 6.0, max = 128.0, step = 1.0, default = 20.0),
        OptionSpec.Toggle("upper", "Capital letters", default = true, subtitle = "A–Z"),
        OptionSpec.Toggle("lower", "Small letters", default = true, subtitle = "a–z"),
        OptionSpec.Toggle("digits", "Numbers", default = true, subtitle = "0–9"),
        OptionSpec.Toggle("symbols", "Symbols", default = true, subtitle = "! @ # $ % &"),
        OptionSpec.Toggle("avoidAmbiguous", "Skip look-alikes", default = false, subtitle = "No l, 1, O or 0"),
    )

    private val passphraseOptions = listOf(
        OptionSpec.Slider("words", "Words", min = 3.0, max = 12.0, step = 1.0, default = 6.0),
        OptionSpec.TextField("separator", "Separator", default = "-", placeholder = "None"),
        OptionSpec.Toggle("capitalize", "Capitalize words", default = true, subtitle = "Each word starts with a capital"),
        OptionSpec.Toggle("includeNumber", "Add a digit", default = true, subtitle = "One 0–9 joined to a random word"),
    )

    private fun randomOptions(presetAlphabet: String?): List<OptionSpec> = when (presetAlphabet) {
        // A tool that fixes the alphabet (Random Hex, PIN) only needs the length.
        "hex" -> listOf(lengthSlider("Length", subtitle = "Hex characters, 4 bits each"))
        "digits" -> listOf(lengthSlider("Digits"))
        null -> listOf(
            lengthSlider("Length"),
            OptionSpec.Choice(
                key = "alphabet",
                label = "Characters",
                choices = listOf(
                    ChoiceItem("alnum", "A–z 0–9"),
                    ChoiceItem("lower", "a–z 0–9"),
                    ChoiceItem("hex", "Hex"),
                    ChoiceItem("digits", "Digits"),
                    ChoiceItem("base58", "Base58"),
                    ChoiceItem(CUSTOM, "Custom"),
                ),
                default = "alnum",
            ),
            OptionSpec.TextField(
                key = CUSTOM,
                label = "Your characters",
                placeholder = "Characters to use",
                visibleWhen = Condition("alphabet", setOf(CUSTOM)),
            ),
        )
        else -> listOf(lengthSlider("Length"))
    }

    private fun lengthSlider(label: String, subtitle: String? = null) =
        OptionSpec.Slider("length", label, min = 1.0, max = 256.0, step = 1.0, default = 32.0, subtitle = subtitle)

    private val secretOptions = listOf(
        OptionSpec.Choice(
            key = "bytes",
            label = "Key size",
            choices = listOf(16, 24, 32, 48, 64).map { ChoiceItem("$it", "${it * 8}-bit") },
            default = "$DEFAULT_KEY_BYTES",
        ),
    )

    private val countOption = OptionSpec.Slider("count", "How many", min = 1.0, max = MAX_COUNT.toDouble(), step = 1.0, default = 1.0)

    private companion object {
        const val CUSTOM = "custom"
        const val MAX_COUNT = 50
        const val DEFAULT_KEY_BYTES = 32
        const val MAX_KEY_BYTES = 1024
    }
}
