package app.pocketkit.engines.utilities.qr

import app.pocketkit.engine.Chip
import app.pocketkit.engine.ChoiceItem
import app.pocketkit.engine.Condition
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.Keyboard
import app.pocketkit.engine.Notice
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.Summary
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolSpec
import app.pocketkit.engine.Tone
import app.pocketkit.engine.fail
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * QR Code Generator, and its presets Wi-Fi QR Code (`kind: wifi`) and Contact QR Code
 * (`kind: vcard`). The site's Link and Text types are one "Text or link" type here, which builds
 * the payload with the site's Text rule (the text exactly as typed).
 */
class QrGeneratorEngine : ToolEngine {
    override val implId: String = "qr-generator"

    override fun spec(preset: Preset): ToolSpec = SPEC

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val payload = payloadOf(options) ?: ""
        if (JsText.trim(payload).isEmpty()) fail(ToolError.InvalidInput("Enter some content."))
        val level = levelOf(options)
        val matrix = try {
            QrEncoder.encodeText(payload, level)
        } catch (e: QrTooLongException) {
            fail(ToolError.InvalidInput(e.message ?: QrEncoder.TOO_LONG_MESSAGE))
        } catch (_: QrMalformedTextException) {
            fail(ToolError.InvalidInput("Couldn’t create the QR code."))
        }
        currentCoroutineContext().ensureActive()

        val margin = options.int("margin", DEFAULT_MARGIN).coerceIn(0, 10)
        val cells = matrix.size + 2 * margin
        // The site lets a version 40 code reach 7,880 px; on a phone the picture stops at 4,096 px.
        val scale = options.int("scale", DEFAULT_SCALE).coerceIn(4, 40).coerceAtMost(MAX_SIDE / cells).coerceAtLeast(1)
        val fg = options.string("fg", DEFAULT_FG)
        val bg = options.string("bg", DEFAULT_BG)
        val image = QrRaster.draw(matrix, QrStyle(fg, bg, margin, options.bool("rounded")), scale)

        val side = cells * scale
        val summary = Summary(
            headline = QrPayload.describe(payload).label,
            detail = QrScanHint.forModules(matrix.size),
            chips = listOf(
                // The site's status line: "Version 2 · 25×25 modules · 19 bytes".
                Chip("Version ${matrix.version}"),
                Chip("${matrix.size}×${matrix.size} modules"),
                Chip("${Utf8.byteLength(payload)} bytes"),
                Chip("$side × $side px"),
            ),
            notice = if (QrColors.lowContrast(fg, bg)) Notice("Low contrast: many scanners need a dark code on a light background.", Tone.Warning) else null,
        )
        return ToolResult.Image(image, fileName = "qr-code.png", summary = summary)
    }

    companion object {
        private const val DEFAULT_MARGIN = 4
        private const val DEFAULT_SCALE = 16
        private const val DEFAULT_FG = "#111111"
        private const val DEFAULT_BG = "#ffffff"
        private const val MAX_SIDE = 4096

        /** Every field key the site keeps, all in one shared state (so Contact's phone is SMS's phone). */
        private val FIELD_KEYS = listOf(
            "url", "text", "ssid", "password", "security", "first", "last", "org", "title",
            "phone", "email", "to", "subject", "body", "message", "lat", "lng",
        )

        /** The type being made. Unknown values fall back to "Text or link" (the site falls back to Link). */
        fun kindOf(options: Options): String = options.string("kind").takeIf { it in QrPayload.KINDS } ?: "text"

        fun levelOf(options: Options): QrErrorCorrection =
            QrErrorCorrection.entries.firstOrNull { it.name == options.string("errorCorrection") } ?: QrErrorCorrection.M

        /** The text that goes in the code, built by the site's rules for the current type. */
        fun payloadOf(options: Options): String? {
            val fields = buildMap<String, String?> {
                for (key in FIELD_KEYS) put(key, options[key]?.toString())
                put("hidden", if (options.bool("hidden")) "true" else "false")
            }
            return QrPayload.build(kindOf(options), fields)
        }

        private fun showFor(vararg kinds: String) = Condition("kind", kinds.toSet())

        private val SPEC = ToolSpec(
            implId = "qr-generator",
            input = InputSpec.None,
            layout = ToolLayout.Image,
            runMode = RunMode.Live,
            options = listOf(
                OptionSpec.Choice(
                    key = "kind",
                    label = "Type",
                    choices = listOf(
                        ChoiceItem("text", "Text or link"),
                        ChoiceItem("wifi", "Wi-Fi"),
                        ChoiceItem("vcard", "Contact"),
                        ChoiceItem("email", "Email"),
                        ChoiceItem("phone", "Phone"),
                        ChoiceItem("sms", "SMS"),
                        ChoiceItem("geo", "Location"),
                    ),
                    default = "text",
                ),
                OptionSpec.TextField(
                    key = "text",
                    label = "Text or link",
                    default = "https://example.com",
                    placeholder = "Paste a link or type any text",
                    keyboard = Keyboard.Url,
                    multiline = true,
                    visibleWhen = showFor("text"),
                ),
                OptionSpec.TextField("ssid", "Network name (SSID)", default = "Home Wi-Fi", visibleWhen = showFor("wifi")),
                OptionSpec.TextField("password", "Password", keyboard = Keyboard.Password, visibleWhen = showFor("wifi")),
                OptionSpec.Choice(
                    key = "security",
                    label = "Security",
                    choices = listOf(ChoiceItem("WPA", "WPA"), ChoiceItem("WEP", "WEP"), ChoiceItem("nopass", "Open")),
                    default = "WPA",
                    visibleWhen = showFor("wifi"),
                ),
                OptionSpec.Toggle("hidden", "Hidden network", default = false, visibleWhen = showFor("wifi")),
                OptionSpec.TextField("first", "First name", default = "Ada", visibleWhen = showFor("vcard")),
                OptionSpec.TextField("last", "Last name", default = "Lovelace", visibleWhen = showFor("vcard")),
                OptionSpec.TextField("org", "Organization", visibleWhen = showFor("vcard")),
                OptionSpec.TextField("title", "Job title", visibleWhen = showFor("vcard")),
                OptionSpec.TextField("phone", "Phone number", default = "+1 415 555 0100", keyboard = Keyboard.Phone, visibleWhen = showFor("vcard", "phone", "sms")),
                OptionSpec.TextField("email", "Email", keyboard = Keyboard.Email, visibleWhen = showFor("vcard")),
                OptionSpec.TextField("url", "Website", default = "https://example.com", keyboard = Keyboard.Url, visibleWhen = showFor("vcard", "url")),
                OptionSpec.TextField("to", "To", placeholder = "name@example.com", keyboard = Keyboard.Email, visibleWhen = showFor("email")),
                OptionSpec.TextField("subject", "Subject", visibleWhen = showFor("email")),
                OptionSpec.TextField("body", "Message", multiline = true, visibleWhen = showFor("email")),
                OptionSpec.TextField("message", "Message", multiline = true, visibleWhen = showFor("sms")),
                // Text keyboards: number pads often have no minus sign, and longitudes west of Greenwich need one.
                OptionSpec.TextField("lat", "Latitude", default = "51.5007", visibleWhen = showFor("geo")),
                OptionSpec.TextField("lng", "Longitude", default = "-0.1246", visibleWhen = showFor("geo")),
                OptionSpec.Choice(
                    key = "errorCorrection",
                    label = "Error correction",
                    choices = listOf(
                        ChoiceItem("L", "L · 7%"),
                        ChoiceItem("M", "M · 15%"),
                        ChoiceItem("Q", "Q · 25%"),
                        ChoiceItem("H", "H · 30%"),
                    ),
                    default = "M",
                ),
                OptionSpec.ColorOption("fg", "Colour", default = DEFAULT_FG),
                OptionSpec.ColorOption("bg", "Background", default = DEFAULT_BG),
                OptionSpec.Slider("margin", "Quiet zone", min = 0.0, max = 10.0, step = 1.0, default = DEFAULT_MARGIN.toDouble(), unit = " modules"),
                OptionSpec.Slider(
                    key = "scale",
                    label = "Export size",
                    min = 4.0,
                    max = 40.0,
                    step = 1.0,
                    default = DEFAULT_SCALE.toDouble(),
                    unit = " px per module",
                    subtitle = "The saved picture is the code and its quiet zone at this size, up to 4096 px",
                ),
                OptionSpec.Toggle("rounded", "Round dots", default = false),
            ),
            note = "Higher error correction survives damage and logos, but makes a denser code",
        )
    }
}
