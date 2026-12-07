package app.pocketkit.android

import android.content.ComponentName
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.pocketkit.storage.Theme
import app.pocketkit.ui.data.OpenRequest
import app.pocketkit.ui.data.PendingInput
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The app's own screens and the settings that reach into the system. Screenshots in files/screens/. */
@RunWith(AndroidJUnit4::class)
class ScreensTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app get() = rule.activity.application as PocketkitApplication
    private val graph get() = app.graph
    private val shots by lazy { File(app.getExternalFilesDir(null), "screens").apply { mkdirs() } }

    @Before
    fun setUp() {
        runBlocking {
            graph.store.updateSettings { it.copy(welcomeDone = true, theme = Theme.System) }
            graph.store.setFavourites(listOf("word-counter", "json-formatter", "password-generator", "qr-generator", "unit-converter"))
        }
        rule.waitForIdle()
    }

    private fun shot(name: String) {
        rule.waitForIdle()
        val bitmap: Bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        File(shots, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 80, it) }
    }

    private fun waitFor(text: String, timeout: Long = 8_000) {
        rule.waitUntil(timeout) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Settings: the gear on Home (phones), or the rail's Settings item (tablets). */
    private fun openSettings() {
        val rail = rule.onAllNodes(hasText("Settings") and hasClickAction()).fetchSemanticsNodes()
        if (rail.isNotEmpty()) {
            rule.onNode(hasText("Settings") and hasClickAction()).performClick()
        } else {
            rule.onNode(hasText("Home") and hasClickAction()).performClick()
            rule.onNode(androidx.compose.ui.test.hasContentDescription("Settings") and hasClickAction()).performClick()
        }
        waitFor("Text selection menu")
    }

    private fun shell(command: String): String =
        instrumentation.uiAutomation.executeShellCommand(command).let { fd ->
            android.os.ParcelFileDescriptor.AutoCloseInputStream(fd).use { it.readBytes().decodeToString() }
        }

    /** Wide screens (tablets, phones in landscape): Back closes the tool in the side pane, not the app. */
    @Test
    fun backClosesTheSidePaneToolOnWideScreens() {
        // About 914 dp wide at the emulator's density (a size change, as unfolding or rotating makes).
        shell("wm size 2400x3200")
        try {
            rule.waitUntil(10_000) { rule.onAllNodes(hasText("Settings") and hasClickAction()).fetchSemanticsNodes().isNotEmpty() } // the rail
            rule.runOnUiThread { graph.requestOpen(OpenRequest.Tool("word-counter")) }
            rule.waitUntil(8_000) { rule.onAllNodesWithTag("tool:word-counter", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            shot("wide-tool")
            androidx.test.uiautomator.UiDevice.getInstance(instrumentation).pressBack()
            rule.waitUntil(5_000) { rule.onAllNodesWithTag("tool:word-counter", useUnmergedTree = true).fetchSemanticsNodes().isEmpty() }
            assertTrue(!rule.activity.isFinishing, "Back closed the app")
            shot("wide-after-back")
        } finally {
            shell("wm size reset")
        }
    }

    /** Word Counter counts Chinese and Thai words as the site does (ICU's dictionaries on Android). */
    @Test
    fun wordCounterCountsChineseAndThaiLikeTheSite() {
        for ((text, words) in listOf("我们今天去北京大学参观，然后在天安门广场散步。" to "11", "สวัสดีครับ ยินดีต้อนรับสู่ประเทศไทย" to "6")) {
            val inputId = graph.park(PendingInput.Text(text))
            rule.runOnUiThread { graph.requestOpen(OpenRequest.Tool("word-counter", inputId)) }
            rule.waitUntil(10_000) { rule.onAllNodesWithTag("status:done", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
            // The number in the Words tile (the same number may appear elsewhere on the screen).
            val wordsTile = hasText(words) and androidx.compose.ui.test.hasAnySibling(hasText("Words"))
            rule.waitUntil(5_000) { rule.onAllNodes(wordsTile).fetchSemanticsNodes().isNotEmpty() }
            rule.onNode(wordsTile).assertExists()
            shot("word-counter-$words")
            rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
            rule.waitForIdle()
        }
    }

    @Test
    fun searchFindsToolsAndSaysWhenNothingMatches() {
        rule.runOnUiThread { graph.requestOpen(OpenRequest.Search()) }
        rule.waitUntil(5_000) { rule.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().isNotEmpty() }
        rule.onNode(hasSetTextAction()).performTextInput("json")
        waitFor("JSON Formatter")
        shot("search-results")
        rule.onNode(hasSetTextAction()).performTextInput("zzqx")
        waitFor("No tool called")
        shot("search-none")
    }

    @Test
    fun browseOpensACategory() {
        rule.onNode(hasText("Browse") and hasClickAction()).performClick()
        waitFor("Data")
        shot("browse")
        rule.onAllNodesWithText("Data")[0].performClick()
        waitFor("CSV")
        shot("category-data")
    }

    /** Dragging a favourite reorders the list, and the top four become the launcher shortcuts in order. */
    @Test
    fun favouritesReorderAndBecomeLauncherShortcuts() {
        rule.onNode(hasText("Favourites") and hasClickAction()).performClick()
        waitFor("Word Counter")
        rule.onNodeWithText("Edit").performClick()
        shot("favourites-edit")
        // A real drag: the first one's grip, two rows down.
        rule.onNodeWithContentDescription("Reorder Word Counter").performTouchInput {
            down(center)
            repeat(10) { moveBy(Offset(0f, 30f)); advanceEventTime(50) }
            moveBy(Offset(0f, 200f))
            up()
        }
        rule.waitForIdle()
        val afterDrag = graph.state.value.favourites
        assertTrue(afterDrag.indexOf("word-counter") > 0, "drag didn't move it: $afterDrag")
        val order = graph.state.value.favourites
        shot("favourites-reordered")
        rule.onNodeWithText("Done").performClick()
        rule.waitUntil(5_000) {
            ShortcutManagerCompat.getDynamicShortcuts(app).filter { it.id.startsWith("tool-") }.sortedBy { it.rank }.map { it.id.removePrefix("tool-") } == order.take(4)
        }
    }

    @Test
    fun recentListsToolsYouUsed() {
        rule.runOnUiThread { graph.requestOpen(OpenRequest.Tool("base64")) }
        rule.waitUntil(8_000) { rule.onAllNodesWithTag("tool:base64", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.onNode(hasText("Recent") and hasClickAction()).performClick()
        waitFor("Base64")
        shot("recent")
    }

    /** The text-selection sheet switches the matching menu entries (activity aliases) on and off. */
    @Test
    fun textSelectionToolsSwitchTheMenuEntries() {
        val pm = app.packageManager
        fun enabled(alias: String) = pm.getComponentEnabledSetting(ComponentName(app, "app.pocketkit.android.text.$alias")).let {
            it == PackageManager.COMPONENT_ENABLED_STATE_ENABLED || (it == PackageManager.COMPONENT_ENABLED_STATE_DEFAULT && alias in setOf("ChangeCase", "CountWords", "Base64"))
        }
        val before = graph.state.value.settings.textSelectionTools
        openSettings()
        rule.onNodeWithText("Text selection menu").performClick()
        waitFor("Choose up to three")
        // Three are chosen; take Base64 off, then put URL encode on.
        rule.onNodeWithText("Base64").performClick()
        rule.onNodeWithText("URL encode").performClick()
        shot("text-selection")
        rule.waitUntil(5_000) { enabled("UrlEncode") && !enabled("Base64") }
        assertEquals(setOf("case-converter", "word-counter", "url-encoder"), graph.state.value.settings.textSelectionTools.toSet())
        // Back as it was.
        rule.onNodeWithText("URL encode").performClick()
        rule.onNodeWithText("Base64").performClick()
        rule.waitUntil(5_000) { !enabled("UrlEncode") && enabled("Base64") }
        assertEquals(before.toSet(), graph.state.value.settings.textSelectionTools.toSet())
    }

    @Test
    fun themeSwitchesToDarkAndBack() {
        openSettings()
        rule.onNodeWithText("Theme").performClick()
        rule.onNodeWithText("Dark").performClick()
        rule.waitUntil(5_000) { graph.state.value.settings.theme == Theme.Dark }
        shot("theme-dark")
        rule.onNodeWithText("Light").performClick()
        rule.waitUntil(5_000) { graph.state.value.settings.theme == Theme.Light }
        shot("theme-light")
        rule.onNodeWithText("System").performClick()
        rule.waitUntil(5_000) { graph.state.value.settings.theme == Theme.System }
    }

    @Test
    fun clearCacheEmptiesTemporaryFiles() {
        File(app.cacheDir, "jobs/test-job/big.bin").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(300_000)) }
        openSettings()
        waitFor("cleared every time")
        rule.onNode(hasText("Clear") and hasClickAction()).performScrollTo().performClick()
        waitFor("of temporary files?")
        shot("clear-cache")
        rule.onNode(hasText("Clear") and hasClickAction() and androidx.compose.ui.test.hasAnyAncestor(androidx.compose.ui.test.isDialog())).performClick()
        rule.waitUntil(5_000) { runBlocking { graph.files.cacheSizeBytes() } == 0L }
        waitFor("0 B")
    }

    /** The Quick Settings tile opens the tool chosen for it. */
    @Test
    fun quickSettingsTileOpensItsTool() {
        openSettings()
        rule.onNodeWithText("Quick Settings tile").performScrollTo().performClick()
        waitFor("Choose the tool the tile opens")
        rule.onNodeWithText("Word Counter").performClick()
        rule.waitUntil(5_000) { graph.state.value.settings.tileToolId == "word-counter" }
        shot("tile-chooser")
        // The tile sends this intent when tapped (checked by hand with `cmd statusbar click-tile`: it
        // opens the chosen tool; SystemUI delivers shell clicks only once it has bound the tile, too
        // late to time in a test). Route the same intent here.
        val intent = IntentRouter.openToolIntent(app, graph.state.value.settings.tileToolId)
        assertEquals(MainActivity::class.java.name, intent.component?.className)
        rule.runOnUiThread { IntentRouter.route(graph, intent) }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("tool:word-counter", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        shot("tile-opened")
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        runBlocking { graph.store.updateSettings { it.copy(tileToolId = "qr-generator") } }
    }
}
