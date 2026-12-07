package app.pocketkit.android

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.pocketkit.engine.ReportItem
import app.pocketkit.engine.ReportSection
import app.pocketkit.engine.SectionStyle
import app.pocketkit.engine.TextFormat
import app.pocketkit.ui.theme.Pk
import app.pocketkit.ui.theme.PkTheme
import app.pocketkit.ui.theme.ThemeMode
import app.pocketkit.ui.tool.LocalResultHints
import app.pocketkit.ui.tool.ResultHints
import app.pocketkit.ui.tool.SectionView
import app.pocketkit.ui.tool.TextResultCard
import app.pocketkit.registry.Category
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import kotlin.test.assertEquals

/** The data views the site shows and the app now draws too: JSON tree, CSV table, charts. */
@RunWith(AndroidJUnit4::class)
class ResultViewsTest {
    @get:Rule val rule = createComposeRule()

    private val json = """{
  "order": 10482,
  "paid": true,
  "items": [
    {
      "sku": "SKI-WAX-02",
      "qty": 2
    },
    {
      "sku": "GLOVE-M",
      "qty": 1
    }
  ],
  "note": null
}"""

    private fun show(hints: ResultHints, content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent {
            PkTheme(ThemeMode.Light) {
                CompositionLocalProvider(LocalResultHints provides hints) { content() }
            }
        }
    }

    @Test
    fun jsonViewerShowsACollapsibleTree() {
        show(ResultHints(jsonTree = true)) { TextResultCard(json, TextFormat.Json, Pk.category(Category.Developer)) }
        rule.onNodeWithText("\"order\": 10482").assertExists()
        rule.onNodeWithText("\"items\": [ 2 items ]").assertExists()
        // The objects inside the array start closed; opening one shows its fields.
        rule.onAllNodesWithText("\"sku\": \"SKI-WAX-02\"").assertCountEquals(0)
        rule.onNodeWithText("0: { 2 keys }").performClick()
        rule.onNodeWithText("\"sku\": \"SKI-WAX-02\"").assertExists()
        rule.onNodeWithText("\"note\": null").assertExists()
        // Closing the array hides its items.
        rule.onNodeWithText("\"items\": [ 2 items ]").performClick()
        rule.onAllNodesWithText("0: { 2 keys }").assertCountEquals(0)
        // Text shows the formatted JSON instead.
        rule.onNodeWithText("Text").performClick()
        rule.onAllNodesWithText("\"order\": 10482").assertCountEquals(0)
    }

    @Test
    fun formatterKeepsTheCodeView() {
        show(ResultHints()) { TextResultCard(json, TextFormat.Json, Pk.category(Category.Developer)) }
        rule.onAllNodesWithText("Tree").assertCountEquals(0)
    }

    @Test
    fun csvToolsShowATable() {
        val csv = "name,city,amount\nAiko,Tokyo,120\n\"Ben, Jr.\",\"Osaka\",80\nChie,,95\n"
        show(ResultHints(csvTable = true)) { TextResultCard(csv, TextFormat.Csv, Pk.category(Category.Data)) }
        rule.onNodeWithText("name").assertExists()
        rule.onNodeWithText("Ben, Jr.").assertExists()
        rule.onNodeWithText("Tokyo").assertExists()
        rule.onNodeWithText("3 rows").assertExists()
        rule.onNodeWithText("Text").performClick()
        rule.onAllNodesWithText("Ben, Jr.").assertCountEquals(0)
    }

    @Test
    fun csvParserHandlesQuotesAndDelimiters() {
        val parse = { s: String -> app.pocketkit.ui.tool.DelimitedText.parse(s, app.pocketkit.ui.tool.DelimitedText.sniff(s), 10) }
        assertEquals(listOf(listOf("a", "b"), listOf("1", "x,\"y\"\nz")) to 2, parse("a,b\n1,\"x,\"\"y\"\"\nz\"\n"))
        assertEquals(listOf(listOf("a", "b"), listOf("1", "2")) to 2, parse("a\tb\r\n1\t2"))
        assertEquals(listOf(listOf("a;b", "c")), parse("\"a;b\";c").first)
        assertEquals(3, app.pocketkit.ui.tool.DelimitedText.parse("a\nb\nc\n", ',', 1).second)
    }

    private fun bars(vararg items: Pair<String, Float>) = ReportSection(
        title = "Amount by city",
        style = SectionStyle.Bars,
        items = items.map { (label, f) -> ReportItem(label, (f * 100).toInt().toString(), f) },
    )

    @Test
    fun chartsAreDrawnForEachKind() {
        val chosen = androidx.compose.runtime.mutableStateOf("line")
        rule.setContent {
            PkTheme(ThemeMode.Light) {
                val kind = chosen.value
                val section = if (kind == "scatter") {
                    ReportSection("Amount against day", listOf(ReportItem("1", "120"), ReportItem("2", "80"), ReportItem("3", "1,095")), SectionStyle.Rows)
                } else {
                    bars("Tokyo" to 1f, "Osaka" to 0.5f, "Kyoto" to 0.25f)
                }
                CompositionLocalProvider(LocalResultHints provides ResultHints(chart = kind)) { SectionView(section, Pk.category(Category.Data)) }
            }
        }
        rule.onNode(hasContentDescription("Line chart, 3 points", substring = true)).assertExists()
        // The values stay listed under the chart.
        assertEquals(true, rule.onAllNodesWithText("Tokyo").fetchSemanticsNodes().isNotEmpty())
        chosen.value = "area"
        rule.onNode(hasContentDescription("Area chart, 3 points", substring = true)).assertExists()
        chosen.value = "pie"
        rule.onNode(hasContentDescription("Pie chart, 3 slices")).assertExists()
        chosen.value = "scatter"
        rule.onNode(hasContentDescription("Scatter chart, 3 points")).assertExists()
        rule.onNodeWithText("y 80 to 1095").assertExists()
        chosen.value = "bar"
        rule.onAllNodes(hasContentDescription("chart", substring = true)).assertCountEquals(0)
        rule.onNodeWithText("Osaka").assertExists()
    }
}
