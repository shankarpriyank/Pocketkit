package app.pocketkit.engines.text

import app.pocketkit.engine.ToolEngine

/**
 * Every text engine, one per site implementation. [segmenter] finds words for the counters; pass the
 * platform's (`WordSegmenter.withDictionaries(…)`) so Chinese, Japanese and Thai count like the site.
 */
fun textEngines(segmenter: WordSegmenter = RuleWordSegmenter): List<ToolEngine> = listOf(
    TextAnalyzerEngine(segmenter),
    CaseConverterEngine(),
    TextCleanerEngine(),
    MarkdownEditorEngine(segmenter),
)
