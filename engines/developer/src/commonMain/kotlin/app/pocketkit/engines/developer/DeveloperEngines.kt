package app.pocketkit.engines.developer

import app.pocketkit.engine.ToolEngine

/** Developer-tool engines in this module. */
val developerEngines: List<ToolEngine> = listOf(
    Base64Engine(),
    UrlEncoderEngine(),
    HtmlEntitiesEngine(),
)
