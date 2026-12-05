package app.pocketkit.engines.data.formatters

import app.pocketkit.engine.ChoiceItem
import app.pocketkit.engine.Chip
import app.pocketkit.engine.Condition
import app.pocketkit.engine.InputSpec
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

/** The outcome of one run of the YAML tool, before it becomes a [ToolResult]. */
data class YamlToolOutput(val text: String, val documents: Int)

/**
 * YAML Formatter (`mode: format`) and YAML ⇄ JSON (`mode: to-json`; `from-json` goes the other way).
 * Loads with the library's JSON schema, dumps with line width 100.
 */
class YamlFormatterEngine : ToolEngine {
    override val implId: String = "yaml-formatter"

    override fun spec(preset: Preset): ToolSpec = ToolSpec(
        implId = implId,
        input = InputSpec.Text(
            placeholder = "Paste YAML here, or open a .yaml file",
            acceptsFiles = listOf("application/yaml", "text/yaml", "application/x-yaml", ".yaml", ".yml", "application/json", ".json", "text/plain"),
            mono = true,
        ),
        options = listOf(
            OptionSpec.Choice(
                key = "mode",
                label = "Mode",
                choices = listOf(
                    ChoiceItem("format", "Format YAML"),
                    ChoiceItem("to-json", "YAML → JSON"),
                    ChoiceItem("from-json", "JSON → YAML"),
                ),
                default = "format",
            ),
            OptionSpec.Choice(
                key = "indent",
                label = "Indent",
                choices = listOf(ChoiceItem("2", "2 spaces"), ChoiceItem("4", "4 spaces")),
                default = "2",
            ),
            OptionSpec.Toggle("sortKeys", "Sort keys A–Z", default = false, visibleWhen = Condition("mode", setOf("format", "from-json"))),
        ),
        layout = ToolLayout.Code,
        runMode = RunMode.Live,
    )

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val text = (input as? ToolInput.Text)?.value ?: ""
        val mode = options.string("mode", "format")
        val output = try {
            convert(text, mode, options.string("indent", "2").toIntOrNull() ?: 2, options.bool("sortKeys"))
        } catch (e: YamlException) {
            fail(ToolError.InvalidInput(e.reason, e.line + 1, e.column + 1))
        } catch (e: YamlPlainError) {
            fail(ToolError.InvalidInput(e.message ?: "Invalid input"))
        } catch (e: JsonInputError) {
            fail(ToolError.InvalidInput(e.error.message, e.error.line, e.error.column))
        } catch (e: CircularYaml) {
            fail(ToolError.InvalidInput(e.message ?: "Invalid input"))
        }
        val toJson = mode == "to-json"
        val summary = if (output.documents > 0) {
            Summary(chips = listOf(Chip("Valid · ${output.documents} document${if (output.documents == 1) "" else "s"}", Tone.Success)))
        } else {
            Summary(detail = "Paste YAML")
        }
        return ToolResult.Text(
            value = output.text,
            format = if (toJson) TextFormat.Json else TextFormat.Yaml,
            summary = summary,
            fileName = if (toJson) "data.json" else "data.yaml",
            mimeType = if (toJson) "application/json" else "application/yaml",
        )
    }

    class JsonInputError(val error: JsonSyntaxError) : Exception(error.message)

    class CircularYaml : Exception("This YAML has an alias inside itself, so it can't be converted.")

    companion object {
        /** The site's conversion for [mode] "format", "to-json" or "from-json". */
        fun convert(text: String, mode: String, indent: Int, sortKeys: Boolean): YamlToolOutput {
            if (text.jsTrim().isEmpty()) return YamlToolOutput("", 0)
            if (mode == "from-json") {
                val value = when (val parsed = SiteJson.parse(text, stripBom = false)) {
                    is JsonParseResult.Ok -> parsed.value
                    is JsonParseResult.Failed -> throw JsonInputError(parsed.error)
                }
                if (JsonStudio.stats(value).depth > 1000) throw YamlPlainError("This JSON is nested more than 1,000 levels deep, which is too deep to convert.")
                return YamlToolOutput(YamlDumper.dump(value, indent, 100, sortKeys), 1)
            }
            val documents = YamlLoader.loadAll(text)
            documents.forEach { if (hasCycle(it)) throw CircularYaml() }
            if (mode == "to-json") {
                val value = if (documents.size == 1) documents[0] else JsArray(documents.toMutableList())
                return YamlToolOutput(JsonPrinter.stringify(value, " ".repeat(indent)), documents.size)
            }
            return YamlToolOutput(documents.joinToString("---\n") { YamlDumper.dump(it, indent, 100, sortKeys) }, documents.size)
        }

        /** True when a value contains itself (a recursive alias such as `&a [*a]`). */
        internal fun hasCycle(root: JsValue): Boolean {
            val onPath = HashSet<JsValue>()
            val done = HashSet<JsValue>()
            val stack = ArrayList<Pair<JsValue, Boolean>>()
            stack.add(root to false)
            while (stack.isNotEmpty()) {
                val (node, exiting) = stack.removeAt(stack.size - 1)
                if (node !is JsArray && node !is JsObject) continue
                if (exiting) {
                    onPath.remove(node)
                    done.add(node)
                    continue
                }
                if (node in onPath) return true
                if (node in done) continue
                onPath.add(node)
                stack.add(node to true)
                val children = if (node is JsArray) node.items else (node as JsObject).entries().map { it.second }
                for (child in children) {
                    if ((child is JsArray || child is JsObject) && child in onPath) return true
                    stack.add(child to false)
                }
            }
            return false
        }
    }
}
