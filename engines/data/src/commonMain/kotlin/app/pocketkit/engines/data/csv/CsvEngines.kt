package app.pocketkit.engines.data.csv

import app.pocketkit.engine.ToolEngine

/** The CSV engines: `csv-studio` backs CSV Studio, Analyzer, Charts, Cleaner and the other CSV presets. */
val csvEngines: List<ToolEngine> = listOf(CsvStudioEngine())
