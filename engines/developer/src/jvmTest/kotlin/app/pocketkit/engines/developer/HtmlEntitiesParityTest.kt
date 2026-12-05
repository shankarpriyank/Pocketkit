package app.pocketkit.engines.developer

import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.ToolResult
import kotlin.test.Test
import kotlin.test.assertEquals

/** Expected values come from the site's own functions, run by `parity/harness/html-entities/harness.mjs` in Node 26. */
class HtmlEntitiesParityTest {
    private val engine = HtmlEntitiesEngine()

    @Test fun encodeAndDecodeMatchTheSite() {
        val m = Mismatches("html-entities text")
        for (case in DeveloperFixtures.cases("html-entities", "text.json")) {
            val name = case.str("name")
            val expect = case.obj("expect")
            val decoding = (case.obj("options").strOrNull("dir") ?: case.obj("preset").strOrNull("dir")) == "decode"
            when (val outcome = engine.runCase(case)) {
                is Outcome.Failed -> m.note("$name: unexpected error ${outcome.error.error}")
                is Outcome.Ok -> {
                    val result = outcome.result
                    if (result !is ToolResult.Text) {
                        m.note("$name: expected ToolResult.Text, got $result")
                        continue
                    }
                    m.check("$name out", expect.str("out"), result.value)
                    m.check("$name format", if (decoding) TextFormat.Plain else TextFormat.Mono, result.format)
                    m.check("$name status", expect.str("status"), result.summary?.detail)
                }
            }
        }
        m.assertNone()
    }

    @Test fun objectPrototypeNamesAreLeftAlone() {
        // On the site `&constructor;` and friends hit Object.prototype and print browser-specific
        // function source. The port leaves them unchanged, like any unknown entity.
        assertEquals("&constructor; &toString; &hasOwnProperty;", htmlDecode("&constructor; &toString; &hasOwnProperty;"))
    }
}

class DeveloperEnginesTest {
    @Test fun listsEachImplementationOnce() {
        assertEquals(listOf("base64", "url-encoder", "html-entities"), developerEngines.map { it.implId })
        app.pocketkit.engine.EngineCatalog(developerEngines)
    }
}
