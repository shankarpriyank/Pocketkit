package app.pocketkit.android

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Bitmap
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import app.pocketkit.android.widget.ToolsWidgetReceiver
import app.pocketkit.engine.Options
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolResult
import app.pocketkit.ui.data.OpenRequest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.regex.Pattern
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** Drives the Android entry points the way a person would, including the system's own dialogs. */
@RunWith(AndroidJUnit4::class)
class EntryPointsTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app get() = ApplicationProvider.getApplicationContext<PocketkitApplication>()
    private val shots by lazy { File(app.getExternalFilesDir(null), "entry-points").apply { mkdirs() } }

    private fun shot(name: String) {
        val bitmap: Bitmap = instrumentation.uiAutomation.takeScreenshot() ?: return
        File(shots, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 80, it) }
    }

    private fun clickText(regex: String, timeout: Long = 5_000) {
        val selector = By.text(Pattern.compile(regex, Pattern.CASE_INSENSITIVE))
        assertTrue(device.wait(Until.hasObject(selector), timeout), "No \"$regex\" on screen")
        device.findObject(selector).click()
    }

    private fun welcomeDone() = runBlocking { app.graph.store.updateSettings { it.copy(welcomeDone = true) } }

    /** Text selected in another app: change its case and Replace hands the result back to that app. */
    @Test
    fun textSelectionReplaceReturnsTheResult() {
        welcomeDone()
        val intent = Intent(Intent.ACTION_PROCESS_TEXT)
            .setComponent(ComponentName(app, "app.pocketkit.android.text.ChangeCase"))
            .setType("text/plain")
            .putExtra(Intent.EXTRA_PROCESS_TEXT, "remember to book the onsen")
            .putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        // What the ported engine says Title Case is (the site keeps small words lowercase).
        val tool = app.graph.directory["case-converter"]!!
        val engine = app.graph.engineFor(tool)!!
        val expected = runBlocking {
            val spec = engine.spec(tool.preset)
            val result = engine.run(ToolInput.Text("remember to book the onsen"), Options.merge(spec, tool.preset, mapOf("case" to "title")))
            (result as ToolResult.Text).value
        }
        val scenario = ActivityScenario.launchActivityForResult<Activity>(intent)
        clickText("^Title Case$")
        assertTrue(device.wait(Until.hasObject(By.text(expected)), 5_000), "Title case result \"$expected\" missing")
        shot("text-selection")
        clickText("^Replace$")
        val result = scenario.result
        assertEquals(Activity.RESULT_OK, result.resultCode)
        assertEquals(expected, result.resultData?.getStringExtra(Intent.EXTRA_PROCESS_TEXT))
    }

    /** The tool sheet's "Add to home screen" pins a launcher shortcut through the system dialog. */
    @Test
    fun pinnedShortcutIsAdded() {
        welcomeDone()
        ActivityScenario.launch(MainActivity::class.java).use {
            instrumentation.runOnMainSync { app.graph.requestOpen(OpenRequest.Tool("word-counter")) }
            val more = By.desc("More options")
            assertTrue(device.wait(Until.hasObject(more), 8_000), "Tool screen didn't open")
            device.findObject(more).click()
            clickText("^Add to home screen$")
            shot("pin-dialog")
            // The launcher's own confirmation.
            clickText("^(Add|Add automatically|Add to home screen)$", 8_000)
            Thread.sleep(1_500)
            val pinned = ShortcutManagerCompat.getShortcuts(app, ShortcutManagerCompat.FLAG_MATCH_PINNED)
            assertTrue(pinned.any { it.id == "pin-word-counter" }, "Shortcut wasn't pinned: ${pinned.map { it.id }}")
        }
    }

    /** The widget can be placed, set up with our own screen, and shows on the home screen. */
    @Test
    fun widgetIsPlacedAndSetUp() {
        welcomeDone()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                AppWidgetManager.getInstance(activity).requestPinAppWidget(ComponentName(activity, ToolsWidgetReceiver::class.java), null, null)
            }
            shot("widget-dialog")
            // The launcher asks; then our setup screen opens.
            clickText("^(Add|Add to home screen|Add automatically)$", 8_000)
            if (device.wait(Until.hasObject(By.text("Set up widget")), 8_000)) {
                shot("widget-setup")
                clickText("^Add widget$")
            }
            device.pressHome()
            device.waitForIdle()
            Thread.sleep(2_000)
            shot("widget-home")
            val ids = AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, ToolsWidgetReceiver::class.java))
            assertTrue(ids.isNotEmpty(), "No Pocketkit widget on the home screen")
        }
    }

    /** "Open file" uses the system picker; picking a CSV from Downloads loads it into the tool. */
    @Test
    fun openFileFromThePicker() {
        welcomeDone()
        ActivityScenario.launch(MainActivity::class.java).use {
            instrumentation.runOnMainSync { app.graph.requestOpen(OpenRequest.Tool("csv-studio")) }
            clickText("^Open file$", 8_000)
            device.wait(Until.hasObject(By.pkg(Pattern.compile(".*documentsui.*"))), 8_000)
            shot("picker-open")
            // Go to Downloads if the picker didn't open there.
            if (!device.wait(Until.hasObject(By.text("orders.csv")), 3_000)) {
                device.findObject(By.desc(Pattern.compile("Show roots|Open navigation drawer", Pattern.CASE_INSENSITIVE)))?.click()
                clickText("^Downloads?$", 5_000)
            }
            clickText("^orders\\.csv$", 8_000)
            assertTrue(device.wait(Until.hasObject(By.textContains("Duplicates")), 10_000), "CSV wasn't loaded into the tool")
            shot("picker-loaded")
        }
    }
}
