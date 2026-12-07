package app.pocketkit.engines.text

import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.Summary
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.fail
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolSpec
import app.pocketkit.engines.text.markdown.HtmlSanitizer
import app.pocketkit.engines.text.markdown.Marked

/** The site's Markdown pipeline: marked (GFM) and then its sanitizer. */
object MarkdownRendering {
    /** marked's HTML, before sanitising. */
    fun markedHtml(markdown: String): String = Marked.parse(markdown)

    /** What the site's preview shows (and what "Copy HTML" copies). */
    fun render(markdown: String, allowRemoteImages: Boolean = false): String =
        HtmlSanitizer.sanitize(Marked.parse(markdown), allowRemoteImages)
}

/**
 * Markdown Editor and Markdown Preview (`markdown-editor`; the preview preset `{ layout: "preview" }`
 * only changes how the site lays out its panes). Markdown in, sanitised HTML out for the native preview.
 */
class MarkdownEditorEngine(private val segmenter: WordSegmenter = RuleWordSegmenter) : ToolEngine {
    override val implId: String = "markdown-editor"

    override fun spec(preset: Preset): ToolSpec = ToolSpec(
        implId = implId,
        input = InputSpec.Text(
            placeholder = "# Start writing…",
            acceptsFiles = listOf("text/markdown", "text/plain", ".md", ".markdown", ".txt"),
            mono = true,
        ),
        options = listOf(
            OptionSpec.Toggle(
                key = "allowRemoteImages",
                label = "Load remote images",
                default = false,
                subtitle = "Off keeps the preview from contacting other servers",
            ),
        ),
        layout = ToolLayout.Code,
        runMode = RunMode.Live,
        note = if (preset.string("layout") == "preview") "Shows your Markdown as a formatted page" else "GitHub-flavoured Markdown: tables, task lists, strikethrough",
    )

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val markdown = (input as? ToolInput.Text)?.value ?: ""
        val html = try {
            MarkdownRendering.render(markdown, options.bool("allowRemoteImages"))
        } catch (e: Throwable) {
            // Lists or quotes nested a hundred levels deep can exhaust the thread's stack.
            if (e::class.simpleName == "StackOverflowError") fail(ToolError.Unsupported("This document is nested too deeply to preview")) else throw e
        }
        val stats = TextAnalysis.analyze(markdown, segmenter = segmenter)
        val words = TextAnalysis.formatNumber(stats.words.toDouble())
        val lines = TextAnalysis.formatNumber(stats.lines.toDouble())
        return ToolResult.Text(
            value = html,
            format = TextFormat.Html,
            summary = Summary(detail = "$words ${if (stats.words == 1) "word" else "words"} · $lines ${if (stats.lines == 1) "line" else "lines"}"),
            fileName = "document.html",
            mimeType = "text/html",
        )
    }
}
