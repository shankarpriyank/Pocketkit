package app.pocketkit.engines.utilities.units

import app.pocketkit.engine.ToolEngine

/**
 * The unit converters: `unit-converter` itself, plus one engine per tool the site builds from it
 * with a category preset (length-converter, weight-converter, temperature-converter, speed-converter,
 * area-converter, volume-converter, bytes-converter), each keyed by its tool id with the category fixed.
 */
val unitEngines: List<ToolEngine> =
    listOf<ToolEngine>(UnitConverterEngine()) +
        UnitConverterEngine.presetTools.map { (toolId, category) -> UnitConverterEngine.forTool(toolId, category) }
