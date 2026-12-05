package app.pocketkit.engines.data.formatters

import app.pocketkit.engine.ChoiceItem
import app.pocketkit.engine.ChoiceStyle
import app.pocketkit.engine.Chip
import app.pocketkit.engine.Condition
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.JsNumbers
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.Summary
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.Tone
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolSpec
import app.pocketkit.engine.fail
import app.pocketkit.engines.data.formatters.sql.SqlFormatException
import app.pocketkit.engines.data.formatters.sql.SqlFormatOptions
import app.pocketkit.engines.data.formatters.sql.SqlFormatter

/** SQL Formatter (`mode: format`, the sql-formatter library) and SQL Minifier (`mode: minify`, the site's own minifier). */
class SqlFormatterEngine : ToolEngine {
    override val implId: String = "sql-formatter"

    override fun spec(preset: Preset): ToolSpec {
        val formatOnly = Condition("mode", setOf("format"))
        return ToolSpec(
            implId = implId,
            input = InputSpec.Text(
                placeholder = "Paste SQL here, or open a .sql file",
                acceptsFiles = listOf("application/sql", "text/x-sql", ".sql", "text/plain"),
                mono = true,
            ),
            options = listOf(
                OptionSpec.Choice("mode", "Mode", listOf(ChoiceItem("format", "Format"), ChoiceItem("minify", "Minify")), default = "format"),
                OptionSpec.Choice("language", "Dialect", DIALECTS.map { (v, l) -> ChoiceItem(v, l) }, default = "sql", style = ChoiceStyle.Dropdown, visibleWhen = formatOnly),
                OptionSpec.Choice(
                    "keywordCase",
                    "Keyword case",
                    listOf(ChoiceItem("upper", "UPPER"), ChoiceItem("lower", "lower"), ChoiceItem("preserve", "Preserve")),
                    default = "upper",
                    visibleWhen = formatOnly,
                ),
                OptionSpec.Slider("tabWidth", "Indent width", min = 1.0, max = 8.0, step = 1.0, default = 2.0, visibleWhen = Condition("useTabs", setOf("false"))),
                OptionSpec.Toggle("useTabs", "Indent with tabs", default = false, visibleWhen = formatOnly),
                OptionSpec.Toggle("denseOperators", "Dense operators (a=b)", default = false, visibleWhen = formatOnly),
            ),
            layout = ToolLayout.Code,
            runMode = RunMode.Live,
        )
    }

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val text = (input as? ToolInput.Text)?.value ?: ""
        if (text.jsTrim().isEmpty()) return ToolResult.Text("", TextFormat.Sql, summary = Summary(detail = "Paste SQL to format"))
        val minify = options.string("mode", "format") == "minify"
        val out = if (minify) {
            SqlFormatter.minify(text)
        } else {
            val language = options.string("language", "sql").takeIf { it in SqlFormatter.languages } ?: "sql"
            try {
                SqlFormatter.format(
                    text,
                    SqlFormatOptions(
                        language = language,
                        keywordCase = options.string("keywordCase", "upper"),
                        tabWidth = options.int("tabWidth", 2).coerceIn(1, 8),
                        useTabs = options.bool("useTabs"),
                        denseOperators = options.bool("denseOperators"),
                    ),
                )
            } catch (e: SqlFormatException) {
                val message = e.message ?: "Could not parse SQL"
                val position = Regex("at line (\\d+) column (\\d+)").find(message)
                fail(ToolError.InvalidInput(message, position?.groupValues?.get(1)?.toInt(), position?.groupValues?.get(2)?.toInt()))
            }
        }
        val chip = "${if (minify) "Minified" else "Formatted"} · ${JsNumbers.jsToLocaleString(out.length.toLong())} chars"
        return ToolResult.Text(
            value = out,
            format = TextFormat.Sql,
            summary = Summary(chips = listOf(Chip(chip, Tone.Success))),
            fileName = if (minify) "query.min.sql" else "query.sql",
            mimeType = "application/sql",
        )
    }

    companion object {
        val DIALECTS = listOf(
            "sql" to "Standard SQL",
            "postgresql" to "PostgreSQL",
            "mysql" to "MySQL",
            "mariadb" to "MariaDB",
            "sqlite" to "SQLite",
            "transactsql" to "SQL Server (T-SQL)",
            "plsql" to "Oracle PL/SQL",
            "bigquery" to "BigQuery",
            "snowflake" to "Snowflake",
            "redshift" to "Redshift",
            "spark" to "Spark SQL",
            "duckdb" to "DuckDB",
            "trino" to "Trino / Presto",
        )
    }
}
