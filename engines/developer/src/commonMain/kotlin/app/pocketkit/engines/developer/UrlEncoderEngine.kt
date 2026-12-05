package app.pocketkit.engines.developer

import app.pocketkit.engine.ChoiceItem
import app.pocketkit.engine.Condition
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.ReportItem
import app.pocketkit.engine.ReportSection
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.SectionStyle
import app.pocketkit.engine.Summary
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolSpec
import app.pocketkit.engine.fail

/**
 * Percent-encoding and decoding: tools `url-encoder` (`dir: encode`) and `url-decoder` (`dir: decode`).
 *
 * Encoding follows `encodeURIComponent`, `encodeURI` or form encoding (`+` for spaces); decoding is
 * `decodeURIComponent`, optionally treating `+` as a space. Like the site, when the decoder's input
 * (or the encoder's output) is a URL or a query string, its parts and parameters are listed below.
 */
class UrlEncoderEngine : ToolEngine {
    override val implId: String = "url-encoder"

    override fun spec(preset: Preset): ToolSpec {
        val decoding = preset.string(DIR) == DECODE
        return ToolSpec(
            implId = implId,
            input = InputSpec.Text(
                placeholder = if (decoding) "Paste a link or encoded text" else "Type or paste text or a link",
                acceptsFiles = listOf("text/plain", ".txt"),
                mono = true,
            ),
            options = listOf(
                OptionSpec.Choice(
                    key = DIR,
                    label = "Direction",
                    choices = listOf(ChoiceItem(ENCODE, "Encode"), ChoiceItem(DECODE, "Decode")),
                    default = ENCODE,
                ),
                OptionSpec.Choice(
                    key = ENCODE_AS,
                    label = "Encode as",
                    choices = listOf(
                        ChoiceItem(UrlEncodeMode.Component.key, "Part of a link"),
                        ChoiceItem(UrlEncodeMode.Uri.key, "Whole link"),
                        ChoiceItem(UrlEncodeMode.Form.key, "Form (+ for spaces)"),
                    ),
                    default = UrlEncodeMode.Component.key,
                    visibleWhen = Condition(DIR, setOf(ENCODE)),
                ),
                OptionSpec.Toggle(
                    key = PLUS_AS_SPACE,
                    label = "Treat + as a space",
                    default = true,
                    visibleWhen = Condition(DIR, setOf(DECODE)),
                ),
            ),
            layout = ToolLayout.Text,
            runMode = RunMode.Live,
            note = "Whole link keeps : / ? # & = as they are",
        )
    }

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val text = (input as? ToolInput.Text)?.value ?: ""
        val decoding = options.string(DIR, ENCODE) == DECODE
        val out = try {
            if (decoding) {
                urlDecode(text, options.bool(PLUS_AS_SPACE, true))
            } else {
                urlEncode(text, UrlEncodeMode.of(options.string(ENCODE_AS, UrlEncodeMode.Component.key)))
            }
        } catch (e: UriMalformedException) {
            fail(ToolError.InvalidInput(MALFORMED))
        }
        val tables = parseUrlTables(if (decoding) text else out)
        val sections = if (tables.valid && (tables.params.isNotEmpty() || tables.parts.isNotEmpty())) {
            listOfNotNull(
                tables.parts.takeIf { it.isNotEmpty() }?.let { rows ->
                    ReportSection(PARTS_TITLE, rows.map { (k, v) -> ReportItem(k, v) }, SectionStyle.Rows)
                },
                tables.params.takeIf { it.isNotEmpty() }?.let { rows ->
                    ReportSection(PARAMS_TITLE, rows.map { (k, v) -> ReportItem(k, v) }, SectionStyle.Rows)
                },
            )
        } else {
            emptyList()
        }
        return ToolResult.Text(
            value = out,
            format = if (decoding) TextFormat.Plain else TextFormat.Mono,
            summary = Summary(detail = "${if (decoding) "Decoded" else "Encoded"} ${text.length} characters"),
            sections = sections,
            fileName = if (decoding) "decoded.txt" else "encoded.txt",
        )
    }

    companion object {
        const val DIR = "dir"
        const val ENCODE_AS = "encodeAs"
        const val PLUS_AS_SPACE = "plusAsSpace"
        const val ENCODE = "encode"
        const val DECODE = "decode"
        const val PARTS_TITLE = "URL parts"
        const val PARAMS_TITLE = "Query parameters"

        /** The site's wording, shown for bad escapes and also when encoding text with a broken emoji. */
        const val MALFORMED = "This text contains a malformed percent-escape (like %E0%A4%A)."
    }
}
