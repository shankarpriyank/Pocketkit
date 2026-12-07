package app.pocketkit.ui.data

import app.pocketkit.engine.ToolEngine
import app.pocketkit.engines.data.csv.csvEngines
import app.pocketkit.engines.data.formatters.formatterEngines
import app.pocketkit.engines.developer.developerEngines
import app.pocketkit.engines.security.securityEngines
import app.pocketkit.engines.text.WordSegmenter
import app.pocketkit.engines.text.textEngines
import app.pocketkit.engines.utilities.qr.qrEngines
import app.pocketkit.engines.utilities.units.unitEngines
import app.pocketkit.textplatform.dictionaryWordSegmenter

/**
 * Every engine that has passed its parity tests. A registry tool appears in the app only when its
 * implementation is listed here.
 */
fun allEngines(): List<ToolEngine> =
    securityEngines + developerEngines + unitEngines + qrEngines + formatterEngines + csvEngines +
        textEngines(WordSegmenter.withDictionaries(dictionaryWordSegmenter()))
