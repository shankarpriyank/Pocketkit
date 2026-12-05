package app.pocketkit.engines.utilities.qr

import app.pocketkit.engine.ToolEngine

/** QR engines: `qr-generator` backs the tools qr-generator, wifi-qr and vcard-qr. */
val qrEngines: List<ToolEngine> = listOf(QrGeneratorEngine())
