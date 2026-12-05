package app.pocketkit.engines.data.formatters

import app.pocketkit.engines.data.formatters.sql.SqlFormatException
import app.pocketkit.engines.data.formatters.sql.SqlFormatOptions
import app.pocketkit.engines.data.formatters.sql.SqlFormatter
import kotlin.test.Test
import kotlin.test.assertTrue

class SqlParityTest {
    @Test
    fun formatMatchesTheLibrary() {
        val m = Mismatches("sql format")
        for (case in Fixtures.load("sql-formatter", "format.json").arr) {
            val c = case.obj
            val text = c["text"]!!.str
            val opts = SqlFormatOptions(
                language = c["language"]!!.str,
                keywordCase = c["keywordCase"]!!.str,
                tabWidth = c["tabWidth"]!!.int,
                useTabs = c["useTabs"]!!.bool,
                denseOperators = c["denseOperators"]!!.bool,
            )
            val r = c["result"]!!.obj
            val tag = "${text.take(60).replace("\n", "\\n")} [${opts.language} ${opts.keywordCase} ${opts.tabWidth} tabs=${opts.useTabs} dense=${opts.denseOperators}]"
            if (text.isBlank()) continue
            val actual = try {
                SqlFormatter.format(text, opts)
            } catch (e: SqlFormatException) {
                "ERROR: ${e.message}"
            } catch (e: Exception) {
                "CRASH: $e"
            }
            val expected = r.opt("error")?.let { "ERROR: ${it.str}" } ?: r["out"]!!.str
            m.check(tag, expected, actual)
        }
        m.assertNone()
        assertTrue(m.checked > 700)
    }

    @Test
    fun minifyMatchesTheSite() {
        val m = Mismatches("sql minify")
        for (case in Fixtures.load("sql-formatter", "minify.json").arr) {
            val text = case.obj["text"]!!.str
            if (text.isBlank()) continue
            m.check(text.take(60), case.obj["out"]!!.str, SqlFormatter.minify(text))
        }
        m.assertNone()
    }
}
