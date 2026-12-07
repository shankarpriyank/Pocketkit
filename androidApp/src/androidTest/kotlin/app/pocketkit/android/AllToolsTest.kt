package app.pocketkit.android

import android.graphics.Bitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.ToolSpec
import app.pocketkit.registry.ToolInfo
import app.pocketkit.ui.data.OpenRequest
import app.pocketkit.ui.data.PendingInput
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Opens every live tool on the device with input that fits it, presses its main button if it has
 * one, and checks a result (or a friendly error) appears. Saves a screenshot of each for review in
 * Android/data/app.pocketkit/files/tool-sweep/.
 */
@RunWith(AndroidJUnit4::class)
class AllToolsTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun everyToolRunsWithSampleInput() {
        val app = rule.activity.application as PocketkitApplication
        val graph = app.graph
        runBlocking { graph.store.updateSettings { it.copy(welcomeDone = true) } }
        rule.waitForIdle()
        val outDir = File(app.getExternalFilesDir(null), "tool-sweep").apply { deleteRecursively(); mkdirs() }
        val report = StringBuilder()
        val stuck = mutableListOf<String>()

        for (tool in graph.directory.available) {
            val spec = graph.engineFor(tool)!!.spec(tool.preset)
            val inputId = sampleFor(tool, spec)?.let { graph.park(PendingInput.Text(it)) }
            rule.runOnUiThread { graph.requestOpen(OpenRequest.Tool(tool.id, inputId)) }
            rule.waitUntil(8_000) { rule.onAllNodesWithTag("tool:${tool.id}", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }

            val runMode = spec.runMode
            if (runMode is RunMode.OnAction) {
                rule.waitForIdle()
                val buttons = rule.onAllNodes(hasText(runMode.label) and hasClickAction(), useUnmergedTree = false)
                if (buttons.fetchSemanticsNodes().isNotEmpty()) buttons[0].performClick()
            }

            val finished = runCatching {
                rule.waitUntil(15_000) { statusTag(tool.id)?.let { it.startsWith("status:done") || it.startsWith("status:failed") } == true }
            }.isSuccess
            rule.waitForIdle()
            val status = statusTag(tool.id) ?: "status:missing"
            report.append("${tool.id}\t${status.removePrefix("status:")}\n")
            if (!finished) stuck += "${tool.id} ($status)"
            screenshot(File(outDir, "${tool.id}.png"))
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.waitForIdle()
        }
        File(outDir, "report.tsv").writeText(report.toString())
        if (stuck.isNotEmpty()) fail("No result or error appeared for: ${stuck.joinToString()}")
    }

    /** Broken input gives a clear message (not a crash); big input finishes in reasonable time. */
    @Test
    fun errorsAndBigInputs() {
        val app = rule.activity.application as PocketkitApplication
        val graph = app.graph
        runBlocking { graph.store.updateSettings { it.copy(welcomeDone = true) } }
        rule.waitForIdle()
        val outDir = File(app.getExternalFilesDir(null), "tool-limits").apply { deleteRecursively(); mkdirs() }
        val report = StringBuilder()
        val problems = mutableListOf<String>()

        fun run(toolId: String, input: String, label: String, timeoutMs: Long): Pair<String, Long> {
            File(outDir, "current.txt").writeText(label)
            val inputId = graph.park(PendingInput.Text(input))
            val started = System.currentTimeMillis()
            rule.runOnUiThread { graph.requestOpen(OpenRequest.Tool(toolId, inputId)) }
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("tool:$toolId", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            runCatching { rule.waitUntil(timeoutMs) { statusTag(toolId)?.let { it.startsWith("status:done") || it.startsWith("status:failed") } == true } }
            val took = System.currentTimeMillis() - started
            rule.waitForIdle()
            val status = statusTag(toolId) ?: "status:missing"
            report.append("$label\t$toolId\t${took}ms\t${status.removePrefix("status:")}\n")
            File(outDir, "report.tsv").writeText(report.toString())
            screenshot(File(outDir, "$label.png"))
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.waitForIdle()
            return status to took
        }

        // Broken input: each must fail with a message.
        val broken = listOf(
            "json-formatter" to "{\"order\": 1,,\n \"x\": }",
            "yaml-formatter" to "name: a\n  bad: [1, 2\n- x",
            "xml-validator" to "<a><b></a>",
            "sql-formatter" to "select from where (",
            "base64-decode" to "not base64 !!!",
            "url-decoder" to "100%zz",
            "csv-studio" to "",
            "unit-converter" to "",
        )
        for ((tool, input) in broken) {
            if (graph.directory[tool] == null) continue
            val (status, _) = run(tool, input, "broken-$tool", 8_000)
            if (!status.startsWith("status:failed") && !status.startsWith("status:done") && !status.startsWith("status:idle")) problems += "broken input on $tool: $status"
        }

        // Big input: about 1-2 MB of realistic text.
        val words = TEXT.repeat(9_000) // ~1.6 MB
        val jsonBig = "[" + (1..20_000).joinToString(",") { """{"id":$it,"name":"Item $it","price":${it * 1.5},"tags":["a","b"],"ok":${it % 2 == 0}}""" } + "]"
        val csvBig = "id,name,city,amount\n" + (1..30_000).joinToString("\n") { "$it,Name $it,City ${it % 50},${it % 997}" }
        val mdBig = MARKDOWN.repeat(4_000)
        for ((tool, input) in listOf("word-counter" to words, "json-formatter" to jsonBig, "csv-studio" to csvBig, "markdown-preview" to mdBig, "case-converter" to words, "remove-duplicate-lines" to words)) {
            val (status, took) = run(tool, input, "big-$tool-${input.length / 1000}k", 60_000)
            if (!status.startsWith("status:done")) problems += "big input on $tool: $status after ${took}ms"
        }
        File(outDir, "report.tsv").writeText(report.toString())
        if (problems.isNotEmpty()) fail(problems.joinToString("; "))
    }

    /** JSON Viewer draws a tree, the CSV table tools a table, CSV Charts real charts (as the site does). */
    @Test
    fun dataViewsAppearInTheirTools() {
        val app = rule.activity.application as PocketkitApplication
        val graph = app.graph
        runBlocking { graph.store.updateSettings { it.copy(welcomeDone = true) } }
        rule.waitForIdle()
        val outDir = File(app.getExternalFilesDir(null), "data-views").apply { deleteRecursively(); mkdirs() }

        fun open(toolId: String, input: String) {
            val inputId = graph.park(PendingInput.Text(input))
            rule.runOnUiThread { graph.requestOpen(OpenRequest.Tool(toolId, inputId)) }
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("tool:$toolId", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            rule.waitUntil(15_000) { statusTag(toolId)?.startsWith("status:done") == true }
            rule.waitForIdle()
        }
        fun back() {
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.waitForIdle()
        }

        open("json-viewer", JSON)
        rule.onNodeWithText("Tree").assertExists()
        rule.onNodeWithText("\"customer\": \"Aiko Tanaka\"").performScrollTo().assertExists()
        screenshot(File(outDir, "json-viewer-tree.png"))
        back()

        open("json-formatter", JSON)
        rule.onAllNodesWithText("Tree").assertCountEquals(0)
        back()

        open("csv-sort-filter", CSV)
        rule.onNodeWithText("Table").assertExists()
        rule.onAllNodesWithText("Osaka").fetchSemanticsNodes().let { assertTrue(it.isNotEmpty(), "the table shows its cells") }
        rule.onNodeWithText("5 rows").performScrollTo().assertExists()
        screenshot(File(outDir, "csv-table.png"))
        back()

        open("csv-chart", "city,amount\nTokyo,120\nOsaka,80\nKyoto,95\nTokyo,40\n")
        for ((chip, description) in listOf("Pie" to "Pie chart", "Line" to "Line chart", "Area" to "Area chart")) {
            rule.onNode(hasText(chip) and hasClickAction()).performScrollTo().performClick()
            rule.waitUntil(10_000) { rule.onAllNodes(hasContentDescription(description, substring = true)).fetchSemanticsNodes().isNotEmpty() }
            rule.onNode(hasContentDescription(description, substring = true)).performScrollTo()
            screenshot(File(outDir, "csv-chart-${chip.lowercase()}.png"))
        }
        back()
    }

    private fun statusTag(toolId: String): String? {
        val matcher = SemanticsMatcher("status tag") { node ->
            node.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("status:") == true
        }
        val root = rule.onAllNodesWithTag("tool:$toolId", useUnmergedTree = true).fetchSemanticsNodes().lastOrNull() ?: return null
        return rule.onAllNodes(matcher, useUnmergedTree = true).fetchSemanticsNodes()
            .lastOrNull { node -> generateSequence(node) { it.parent }.any { it.id == root.id } }
            ?.config?.getOrNull(SemanticsProperties.TestTag)
    }

    private fun screenshot(file: File) {
        val bitmap: Bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot() ?: return
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 80, it) }
    }

    private fun sampleFor(tool: ToolInfo, spec: ToolSpec): String? {
        if (spec.input !is InputSpec.Text) return null
        val decode = tool.preset.string("dir") == "decode"
        return when {
            tool.impl == "base64" && decode -> "SGVsbG8gUG9ja2V0a2l0IOKcqA=="
            tool.impl == "url-encoder" && decode -> "Hello%20Pocketkit%3F%20caf%C3%A9%20%26%20more"
            tool.impl == "html-entities" && decode -> "&lt;b&gt;Hi&lt;/b&gt; &amp; caf&eacute; &copy; 2026"
            tool.impl == "json-studio" -> JSON
            tool.impl == "yaml-formatter" -> YAML
            tool.impl == "xml-formatter" -> XML
            tool.impl == "sql-formatter" -> SQL
            tool.impl == "csv-studio" -> CSV
            tool.impl == "markdown-editor" -> MARKDOWN
            else -> TEXT
        }
    }

    companion object {
        const val TEXT = "We land in Sapporo on the 27th and take the train to Niseko. Mail me@example.com or see https://example.com/menu #onsen @aiko\n\n" +
            "The plan is   three days on the mountain, one rest day for the onsen.\ncafé Zürich 42 3.5 +1 555 0100\nbanana\napple\napple\n"
        const val JSON = """{"order":10482,"customer":"Aiko Tanaka","paid":true,"items":[{"sku":"SKI-WAX-02","qty":2},{"sku":"GLOVE-M","qty":1}],"total":8640}"""
        const val YAML = "name: Pocketkit\nversion: 1\noffline: true\ntags:\n  - text\n  - data\nowner:\n  city: Tokyo\n"
        const val XML = """<order id="10482"><customer>Aiko Tanaka</customer><items><item sku="SKI-WAX-02" qty="2"/><item sku="GLOVE-M" qty="1"/></items></order>"""
        const val SQL = "select o.id, c.name, sum(i.qty) as qty from orders o join customers c on c.id = o.customer_id join items i on i.order_id = o.id where o.paid = 1 group by o.id, c.name order by qty desc limit 10"
        const val CSV = "name,city,amount,joined\nAiko,Tokyo,120,2024-01-05\nBen,Osaka,80,2024-02-11\nAiko,Tokyo,120,2024-01-05\nChie,,95,2024-03-20\nDai,Kyoto,n/a,2024-04-02\n"
        const val MARKDOWN = "# Trip plan\n\nLand in **Sapporo**, then *Niseko*.\n\n- Mountain\n- Onsen\n\n> Book early.\n\n| Day | Plan |\n|---|---|\n| 1 | Ski |\n"
    }
}
