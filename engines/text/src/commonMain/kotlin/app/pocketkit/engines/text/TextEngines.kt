package app.pocketkit.engines.text

import app.pocketkit.engine.ToolEngine

/** Every text engine, one per site implementation. */
val textEngines: List<ToolEngine> = listOf(
    TextAnalyzerEngine(),
    CaseConverterEngine(),
    TextCleanerEngine(),
    MarkdownEditorEngine(),
)
