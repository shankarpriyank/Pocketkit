package app.pocketkit.engines.utilities.qr

import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.Keyboard
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolException
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.Tone
import app.pocketkit.engine.isVisible
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class QrGeneratorEngineTest {
    private val engine = QrGeneratorEngine()

    private fun run(user: Map<String, Any?>, preset: Preset = Preset.Empty): ToolResult.Image {
        val options = Options.merge(engine.spec(preset), preset, user)
        return assertIs<ToolResult.Image>(runBlocking { engine.run(ToolInput.None, options) })
    }

    private fun runError(user: Map<String, Any?>): ToolError {
        val options = Options.merge(engine.spec(), Preset.Empty, user)
        return assertFailsWith<ToolException> { runBlocking { engine.run(ToolInput.None, options) } }.error
    }

    @Test
    fun specFollowsTheDesign() {
        val spec = engine.spec()
        assertEquals("qr-generator", spec.implId)
        assertEquals(ToolLayout.Image, spec.layout)
        assertEquals(RunMode.Live, spec.runMode)
        assertEquals(InputSpec.None, spec.input)
        val kind = spec.options.first { it.key == "kind" } as OptionSpec.Choice
        assertEquals(listOf("Text or link", "Wi-Fi", "Contact"), kind.choices.take(3).map { it.label })
        assertEquals("text", kind.default)
        val keys = spec.options.map { it.key }
        assertEquals(keys.toSet().size, keys.size, "option keys are unique")
        assertEquals(Keyboard.Password, (spec.options.first { it.key == "password" } as OptionSpec.TextField).keyboard)
        assertEquals(Keyboard.Url, (spec.options.first { it.key == "text" } as OptionSpec.TextField).keyboard)
        assertEquals(Keyboard.Url, (spec.options.first { it.key == "url" } as OptionSpec.TextField).keyboard)
        assertEquals("#111111", (spec.options.first { it.key == "fg" } as OptionSpec.ColorOption).default)
        assertEquals("#ffffff", (spec.options.first { it.key == "bg" } as OptionSpec.ColorOption).default)
        assertEquals("M", (spec.options.first { it.key == "errorCorrection" } as OptionSpec.Choice).default)
        val margin = spec.options.first { it.key == "margin" } as OptionSpec.Slider
        assertEquals(listOf(0.0, 10.0, 4.0), listOf(margin.min, margin.max, margin.default))
        val scale = spec.options.first { it.key == "scale" } as OptionSpec.Slider
        assertEquals(listOf(4.0, 40.0, 16.0), listOf(scale.min, scale.max, scale.default))
    }

    @Test
    fun fieldsShowForTheirType() {
        val spec = engine.spec()
        fun visible(kind: String) = spec.options.filter { Options(mapOf("kind" to kind)).isVisible(it) }.map { it.key }
        val style = listOf("errorCorrection", "fg", "bg", "margin", "scale", "rounded")
        assertEquals(listOf("kind", "text") + style, visible("text"))
        assertEquals(listOf("kind", "ssid", "password", "security", "hidden") + style, visible("wifi"))
        assertEquals(listOf("kind", "first", "last", "org", "title", "phone", "email", "url") + style, visible("vcard"))
        assertEquals(listOf("kind", "to", "subject", "body") + style, visible("email"))
        assertEquals(listOf("kind", "phone", "message") + style, visible("sms"))
        assertEquals(listOf("kind", "lat", "lng") + style, visible("geo"))
    }

    @Test
    fun presetsSelectTheType() {
        for (case in QrFixtures.load("presets.json")["cases"]!!.jsonArray.map { it.jsonObject }) {
            val presetObject = case["preset"]!!.jsonObject
            val preset = Preset(presetObject.mapValues { (_, v) -> v.jsonPrimitive.let { p -> if (p.isString) p.content else p.content.toLong() } })
            val siteKind = case["kind"].str!!
            val options = Options.merge(engine.spec(preset), preset, emptyMap())
            // The site's separate Link and Text types are one "Text or link" type here, so its fallback "url" is "text".
            val expected = if (siteKind == "url") "text" else siteKind
            assertEquals(expected, QrGeneratorEngine.kindOf(options), "preset $presetObject")
        }
        assertTrue(run(emptyMap(), Preset(mapOf("kind" to "wifi"))).summary!!.headline!!.startsWith("Wi-Fi network"))
        assertEquals("Contact card", run(emptyMap(), Preset(mapOf("kind" to "vcard"))).summary!!.headline)
    }

    /** The tool's derived state from the site's component, through the engine: payload, errors, status, pixels. */
    @Test
    fun componentStatesMatch() {
        val fieldKeys = listOf("url", "text", "ssid", "password", "security", "first", "last", "org", "title", "phone", "email", "to", "subject", "body", "message", "lat", "lng")
        for ((i, case) in QrFixtures.cases("component.json").withIndex()) {
            val kind = case["kind"].str!!
            val fields = case["fields"]!!.fieldMap()
            val level = case["level"].str!!
            val expect = case["expect"]!!.jsonObject
            val context = "component #$i ${case["label"].str}"
            val user = buildMap<String, Any?> {
                put("kind", kind)
                put("errorCorrection", level)
                for (key in fieldKeys) put(key, fields[key] ?: "")
                put("hidden", fields["hidden"] == "true")
            }
            val options = Options.merge(engine.spec(), Preset.Empty, user)
            assertEquals(expect["payload"].str, QrGeneratorEngine.payloadOf(options), "$context: payload")
            val error = expect["error"].str
            if (error != null) {
                val e = assertIs<ToolError.InvalidInput>(runError(user), context)
                assertEquals(error, e.message, context)
                continue
            }
            val result = run(user)
            val summary = assertNotNull(result.summary)
            assertEquals(expect["status"].str, summary.chips.take(3).joinToString(" · ") { it.label }, "$context: status")
            val size = expect["size"].int!!
            assertModulePixels(expect["rows"].strings, result, margin = 4, scale = 16, context = context)
            assertEquals("qr-code.png", result.fileName)
            assertEquals("${(size + 8) * 16} × ${(size + 8) * 16} px", summary.chips[3].label, context)
        }
    }

    @Test
    fun rasterHasTheExportSizeAndModulePixelsMatchTheMatrix() {
        for ((margin, scale) in listOf(0 to 4, 4 to 16, 10 to 7, 2 to 40)) {
            val result = run(mapOf("text" to "https://pocketkit.app/qr", "margin" to margin, "scale" to scale, "fg" to "#003366", "bg" to "#fafafa"))
            val matrix = QrEncoder.encodeText("https://pocketkit.app/qr", QrErrorCorrection.M)
            assertModulePixels(matrix.rows(), result, margin, scale, "margin $margin scale $scale", fg = 0xff003366.toInt(), bg = 0xfffafafa.toInt())
        }
    }

    @Test
    fun largeCodesAreCappedAt4096Pixels() {
        val text = "x".repeat(2900)
        val result = run(mapOf("text" to text, "errorCorrection" to "L", "margin" to 10, "scale" to 40))
        val modules = 177 + 20
        assertEquals(modules * (4096 / modules), result.image.width)
        assertEquals(result.image.width, result.image.height)
        val matrix = QrEncoder.encodeText(text, QrErrorCorrection.L)
        assertModulePixels(matrix.rows(), result, 10, 4096 / modules, "capped")
    }

    @Test
    fun summaryDescribesTheCode() {
        val result = run(emptyMap())
        val summary = result.summary!!
        assertEquals("Link", summary.headline)
        assertEquals("Scans from up to about 1 m away when the code is printed 10 cm wide", summary.detail)
        assertEquals(listOf("Version 2", "25×25 modules", "19 bytes", "528 × 528 px"), summary.chips.map { it.label })
        assertNull(summary.notice)
        val wifi = run(mapOf("kind" to "wifi")).summary!!
        assertEquals("Wi-Fi network “Home Wi-Fi”", wifi.headline)
    }

    @Test
    fun lowContrastShowsTheSiteWarning() {
        val summary = run(mapOf("fg" to "#aaaaaa", "bg" to "#ffffff")).summary!!
        val notice = assertNotNull(summary.notice)
        assertEquals("Low contrast: many scanners need a dark code on a light background.", notice.text)
        assertEquals(Tone.Warning, notice.tone)
    }

    @Test
    fun emptyAndOversizedInputAreFriendlyErrors() {
        assertEquals(ToolError.InvalidInput("Enter some content."), runError(mapOf("text" to "  ")))
        // "tel:" is not blank, so the site makes a code for it; only blank payloads are refused.
        assertEquals("Phone number", run(mapOf("kind" to "phone", "phone" to "")).summary!!.headline)
        assertEquals(
            ToolError.InvalidInput("Too much content for a QR code at this error-correction level. Shorten it or lower the level."),
            runError(mapOf("text" to "y".repeat(1300), "errorCorrection" to "H")),
        )
        assertEquals(ToolError.InvalidInput("Couldn’t create the QR code."), runError(mapOf("text" to "a\ud800b")))
    }

    @Test
    fun roundDotsStayInsideTheirModules() {
        val result = run(mapOf("text" to "dots", "rounded" to true, "margin" to 0, "scale" to 20))
        val matrix = QrEncoder.encodeText("dots", QrErrorCorrection.M)
        val fg = 0xff111111.toInt()
        val bg = 0xffffffff.toInt()
        for (r in 0 until matrix.size) for (c in 0 until matrix.size) {
            val centre = result.image.argb[(r * 20 + 10) * result.image.width + c * 20 + 10]
            val corner = result.image.argb[(r * 20) * result.image.width + c * 20]
            assertEquals(if (matrix.isDark(r, c)) fg else bg, centre, "centre $r,$c")
            assertEquals(bg, corner, "corner $r,$c")
        }
    }

    @Test
    fun scanHintFollowsModuleCount() {
        assertEquals("Scans from up to about 1 m away when the code is printed 10 cm wide", QrScanHint.forModules(21))
        assertEquals("Scans from up to about 1 m away when the code is printed 10 cm wide", QrScanHint.forModules(25))
        assertEquals("Scans from up to about 90 cm away when the code is printed 10 cm wide", QrScanHint.forModules(29))
        assertEquals("Scans from up to about 40 cm away when the code is printed 10 cm wide", QrScanHint.forModules(57))
        assertEquals("Scans from up to about 10 cm away when the code is printed 10 cm wide", QrScanHint.forModules(177))
    }

    private fun assertModulePixels(
        rows: List<String>,
        result: ToolResult.Image,
        margin: Int,
        scale: Int,
        context: String,
        fg: Int = 0xff111111.toInt(),
        bg: Int = 0xffffffff.toInt(),
    ) {
        val size = rows.size
        val side = (size + 2 * margin) * scale
        val image = result.image
        assertEquals(side, image.width, "$context: width")
        assertEquals(side, image.height, "$context: height")
        val cells = size + 2 * margin
        for (cy in 0 until cells) for (cx in 0 until cells) {
            val r = cy - margin
            val c = cx - margin
            val dark = r in 0 until size && c in 0 until size && rows[r][c] == '1'
            val want = if (dark) fg else bg
            // Every pixel of the cell, so edges are crisp and nothing bleeds into neighbours.
            for (py in cy * scale until (cy + 1) * scale) for (px in cx * scale until (cx + 1) * scale) {
                val got = image.argb[py * side + px]
                if (got != want) throw AssertionError("$context: cell ($cx, $cy) pixel ($px, $py) expected ${want.toUInt().toString(16)} got ${got.toUInt().toString(16)}")
            }
        }
    }
}
