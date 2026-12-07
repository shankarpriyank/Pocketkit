package app.pocketkit.android

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.intent.IntentCallback
import androidx.test.runner.intent.IntentMonitorRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.pocketkit.engine.Options
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolResult
import app.pocketkit.ui.data.OpenRequest
import app.pocketkit.ui.data.PendingInput
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.regex.Pattern
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Files in and out on a real device: Save to the default folder (MediaStore), Save to a folder chosen in
 * the system picker (Storage Access Framework), Share through FileProvider, and files or text arriving
 * through the share sheet and "Open with". Screenshots go to Android/data/app.pocketkit/files/file-paths/.
 */
@RunWith(AndroidJUnit4::class)
class FilePathsTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app get() = rule.activity.application as PocketkitApplication
    private val graph get() = app.graph
    private val shots by lazy { File(app.getExternalFilesDir(null), "file-paths").apply { mkdirs() } }
    private val sent = CopyOnWriteArrayList<Intent>()
    private val monitor = IntentCallback { sent.add(Intent(it)) }

    private val json = """{"order":10482,"customer":"Aiko Tanaka","paid":true}"""

    @Before
    fun setUp() {
        runBlocking { graph.store.updateSettings { it.copy(welcomeDone = true, askWhereToSave = false, saveFolders = emptyMap()) } }
        IntentMonitorRegistry.getInstance().addIntentCallback(monitor)
        rule.waitForIdle()
    }

    @After
    fun tearDown() {
        IntentMonitorRegistry.getInstance().removeIntentCallback(monitor)
    }

    private fun shot(name: String) {
        val bitmap: Bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        File(shots, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 80, it) }
    }

    private fun openTool(toolId: String, text: String) {
        val inputId = graph.park(PendingInput.Text(text))
        rule.runOnUiThread { graph.requestOpen(OpenRequest.Tool(toolId, inputId)) }
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("tool:$toolId", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("status:done", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        rule.waitForIdle()
    }

    /** The text the engine gives for [toolId] on [text]: what the saved or shared file must hold. */
    private fun expectedText(toolId: String, text: String): String = runBlocking {
        val tool = graph.directory[toolId]!!
        val engine = graph.engineFor(tool)!!
        val spec = engine.spec(tool.preset)
        (engine.run(ToolInput.Text(text), Options.merge(spec, tool.preset, emptyMap())) {} as ToolResult.Text).value
    }

    private fun waitFor(text: String, timeout: Long = 10_000) {
        try {
            rule.waitUntil(timeout) { rule.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
        } catch (e: Throwable) {
            shot("timeout-" + text.filter { it.isLetterOrDigit() }.take(30))
            throw AssertionError("\"$text\" never appeared", e)
        }
    }

    private fun systemClick(regex: String, timeout: Long = 8_000) {
        val selector = By.text(Pattern.compile(regex, Pattern.CASE_INSENSITIVE))
        assertTrue(device.wait(Until.hasObject(selector), timeout), "No \"$regex\" on screen")
        device.findObject(selector).click()
    }

    /**
     * What happens when another app sends [intent]: Android must resolve it to MainActivity (its intent
     * filters), which routes it in onNewIntent exactly as here. (Starting it for real leaves the test's
     * own activity paused behind the singleTask one, which the test rule can't close.)
     */
    private fun deliver(intent: Intent) {
        val resolved = app.packageManager.queryIntentActivities(Intent(intent).setComponent(null).setPackage(app.packageName), 0)
        assertTrue(resolved.any { it.activityInfo.name == MainActivity::class.java.name }, "MainActivity doesn't accept $intent")
        rule.runOnUiThread { IntentRouter.route(graph, intent) }
        rule.waitForIdle()
    }

    /** Back out of whatever another app (viewer, share sheet) put on top, until Pocketkit is in front again. */
    private fun returnToApp() {
        repeat(4) {
            if (device.currentPackageName == app.packageName && device.wait(Until.hasObject(By.pkg(app.packageName)), 500)) return@repeat
            device.pressBack()
            device.waitForIdle()
        }
        assertTrue(device.wait(Until.hasObject(By.pkg(app.packageName)), 5_000), "Pocketkit didn't come back to the front")
        rule.waitForIdle()
    }

    private fun readUri(uri: Uri): String = app.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }

    /** Save as file with no questions: MediaStore, Documents/Pocketkit, holding exactly the result. */
    @Test
    fun saveGoesToDocumentsPocketkit() {
        // Leftovers of earlier runs out of the way, then a file of the same name already there: the
        // new one gets another name instead of failing or replacing it.
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        app.contentResolver.delete(files, "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.DISPLAY_NAME} LIKE 'data%'", arrayOf("Documents/Pocketkit/"))
        val existing = app.contentResolver.insert(
            files,
            android.content.ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "data.json")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Documents/Pocketkit")
            },
        )!!
        app.contentResolver.openOutputStream(existing)!!.use { it.write("{}".toByteArray()) }
        val existingName = app.contentResolver.query(existing, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)!!.use { it.moveToFirst(); it.getString(0) }
        openTool("json-formatter", json)
        rule.onNodeWithContentDescription("Save as file").performClick()
        waitFor("Saved to Documents / Pocketkit")
        shot("saved-default")
        val saved = graph.state.value.savedFiles.first()
        val uri = Uri.parse(saved.uri)
        assertEquals(expectedText("json-formatter", json), readUri(uri))
        // It's a real public file: MediaStore lists it under Documents/Pocketkit/.
        app.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)!!.use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Documents/Pocketkit/", c.getString(0))
            assertEquals(saved.name, c.getString(1), "the saved-files list shows the name the file really has")
        }
        // "Open" offers the other apps that view it, with read access, leaving Pocketkit out.
        rule.onNodeWithText("Open").performScrollTo().performClick()
        rule.waitForIdle()
        val chooser = sent.lastOrNull { it.action == Intent.ACTION_CHOOSER }
        assertNotNull(chooser, "Open sent no intent")
        val view = assertNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals(Intent.ACTION_VIEW, view.action)
        assertEquals(uri, view.data)
        assertTrue(view.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        @Suppress("DEPRECATION")
        val excluded = chooser.getParcelableArrayExtra(Intent.EXTRA_EXCLUDE_COMPONENTS)!!.map { it as android.content.ComponentName }
        assertTrue(excluded.any { it.className == MainActivity::class.java.name })
        device.wait(Until.hasObject(By.pkg(Pattern.compile(".*(intentresolver|android)$"))), 5_000)
        shot("saved-open")
        returnToApp()
        assertTrue(saved.name != existingName && saved.name.startsWith("data"), "saved as ${saved.name} next to $existingName")
        assertEquals("{}", readUri(existing), "the file already there is untouched")
        app.contentResolver.delete(uri, null, null)
        app.contentResolver.delete(existing, null, null)
    }

    /** Ask where to save: the sheet, the system folder picker, and the file lands in the chosen folder. */
    @Test
    fun saveSheetSavesToAChosenFolder() {
        runBlocking { graph.store.updateSettings { it.copy(askWhereToSave = true) } }
        openTool("json-formatter", json)
        rule.onNodeWithContentDescription("Save as file").performClick()
        waitFor("Save file")
        shot("sheet")
        rule.onNodeWithText("Choose a folder…").performClick()
        // The system folder picker: go to the device's storage, open Documents, use it, allow access.
        assertTrue(device.wait(Until.hasObject(By.pkg(Pattern.compile(".*documentsui.*"))), 8_000), "No folder picker")
        shot("picker")
        if (!device.wait(Until.hasObject(By.text("Documents")), 3_000)) {
            device.findObject(By.desc(Pattern.compile("Show roots|Open navigation drawer", Pattern.CASE_INSENSITIVE)))?.click()
            val storage = By.text(Pattern.compile("sdk_gphone.*|Internal storage|.*phone.*", Pattern.CASE_INSENSITIVE))
            assertTrue(device.wait(Until.hasObject(storage), 5_000), "No device storage in the picker")
            device.findObject(storage).click()
        }
        systemClick("^Documents$")
        systemClick("^Use this folder$")
        systemClick("^Allow$")
        // Back in the sheet with the folder chosen.
        waitFor("Remembered for next time")
        shot("sheet-folder")
        rule.onNode(hasText("Save") and androidx.compose.ui.test.hasClickAction()).performClick()
        waitFor("Saved to Documents")
        shot("saved-folder")
        val folder = graph.state.value.settings.saveFolders.values.single()
        val tree = Uri.parse(folder.uri)
        assertTrue(app.contentResolver.persistedUriPermissions.any { it.uri == tree && it.isWritePermission }, "Folder access wasn't kept")
        val saved = graph.state.value.savedFiles.first()
        val file = Uri.parse(saved.uri)
        assertTrue(DocumentsContract.isDocumentUri(app, file))
        assertEquals(expectedText("json-formatter", json), readUri(file))
        DocumentsContract.deleteDocument(app.contentResolver, file)
    }

    /** Share a file result: the chooser gets a FileProvider URI it may read, with the file's contents. */
    @Test
    fun shareSendsTheFileThroughFileProvider() {
        val markdown = "# Trip plan\n\nLand in **Sapporo**.\n"
        openTool("markdown-preview", markdown)
        rule.onNodeWithContentDescription("Share").performClick()
        assertTrue(device.wait(Until.hasObject(By.pkg(Pattern.compile(".*(intentresolver|android)$"))), 8_000), "No share sheet")
        shot("share-sheet")
        returnToApp()
        val chooser = sent.last { it.action == Intent.ACTION_CHOOSER }
        val send = assertNotNull(IntentCompat.getParcelableExtra(chooser, Intent.EXTRA_INTENT, Intent::class.java))
        assertEquals(Intent.ACTION_SEND, send.action)
        val stream = assertNotNull(IntentCompat.getParcelableExtra(send, Intent.EXTRA_STREAM, Uri::class.java))
        assertEquals("${app.packageName}.files", stream.authority)
        assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(stream, send.clipData?.getItemAt(0)?.uri)
        assertEquals("text/html", send.type)
        assertEquals(expectedText("markdown-preview", markdown), readUri(stream))
    }

    /** Share a report (Word Counter): the stats go out as text. */
    @Test
    fun shareSendsTextResultsAsText() {
        openTool("word-counter", "Land in Sapporo, then Niseko.")
        rule.onNodeWithContentDescription("Share").performClick()
        assertTrue(device.wait(Until.hasObject(By.pkg(Pattern.compile(".*(intentresolver|android)$"))), 8_000), "No share sheet")
        returnToApp()
        val send = IntentCompat.getParcelableExtra(sent.last { it.action == Intent.ACTION_CHOOSER }, Intent.EXTRA_INTENT, Intent::class.java)!!
        assertEquals("text/plain", send.type)
        assertTrue(send.getStringExtra(Intent.EXTRA_TEXT)!!.contains("5"), "The shared stats: ${send.getStringExtra(Intent.EXTRA_TEXT)}")
    }

    /** Text shared from another app opens the tool chooser; picking a tool runs it on that text. */
    @Test
    fun sharedTextOpensInTheChosenTool() {
        val intent = Intent(Intent.ACTION_SEND).setClass(app, MainActivity::class.java).setType("text/plain")
            .putExtra(Intent.EXTRA_TEXT, "Land in Sapporo, then Niseko. Book the onsen early.")
        deliver(intent)
        waitFor("Open with Pocketkit")
        shot("share-in-text")
        rule.onNodeWithText("Word Counter").performScrollTo().performClick()
        rule.waitUntil(10_000) { rule.onAllNodesWithTag("status:done", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        waitFor("Words")
        shot("share-in-text-result")
    }

    /** A JSON file shared in (as another app would, with a content URI) opens in a JSON tool. */
    @Test
    fun sharedFileOpensInTheChosenTool() {
        val file = File(app.cacheDir, "jobs/share-in/order.json").apply { parentFile!!.mkdirs(); writeText(json) }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)
        val intent = Intent(Intent.ACTION_SEND).setClass(app, MainActivity::class.java).setType("application/json")
            .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        deliver(intent)
        waitFor("Open with Pocketkit")
        waitFor("order.json")
        shot("share-in-file")
        rule.onNodeWithText("JSON Formatter").performScrollTo().performClick()
        waitFor("Valid JSON", 15_000)
        shot("share-in-file-result")
    }

    /** "Open with" (VIEW) on a Markdown file lists the Markdown tools and opens one. */
    @Test
    fun openWithAMarkdownFile() {
        val file = File(app.cacheDir, "jobs/open-with/notes.md").apply { parentFile!!.mkdirs(); writeText("# Notes\n\n- one\n- two\n") }
        val uri = FileProvider.getUriForFile(app, "${app.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW).setClass(app, MainActivity::class.java).setDataAndType(uri, "text/markdown")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        deliver(intent)
        waitFor("notes.md")
        shot("open-with-md")
        rule.onNode(hasText("Markdown Preview")).performScrollTo().performClick()
        rule.waitUntil(15_000) { rule.onAllNodesWithTag("status:done", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty() }
        waitFor("Notes")
        shot("open-with-md-result")
    }

    /** The long-job service starts only for long-running tools; no wave-1 tool is one. */
    @Test
    fun noLiveToolNeedsTheLongJobService() {
        val long = graph.directory.available.filter { graph.engineFor(it)!!.spec(it.preset).longRunning }
        assertEquals(emptyList(), long.map { it.id })
    }
}
