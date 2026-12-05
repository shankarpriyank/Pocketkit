package app.pocketkit.engines.data.formatters

import app.pocketkit.engine.ToolEngine

/** Code formatters: JSON Studio (and its presets), YAML, XML and SQL. */
val formatterEngines: List<ToolEngine> = listOf(
    JsonStudioEngine(),
    YamlFormatterEngine(),
    XmlFormatterEngine(),
    SqlFormatterEngine(),
)
