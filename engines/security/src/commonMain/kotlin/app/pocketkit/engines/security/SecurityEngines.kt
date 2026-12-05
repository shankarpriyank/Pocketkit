package app.pocketkit.engines.security

import app.pocketkit.engine.ToolEngine

/** Every engine in the security family. */
val securityEngines: List<ToolEngine> = listOf(PasswordGeneratorEngine())
