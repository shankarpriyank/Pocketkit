package app.pocketkit.ui

import androidx.compose.ui.window.ComposeUIViewController
import app.pocketkit.files.IosFileGateway
import app.pocketkit.registry.ToolInfo
import app.pocketkit.storage.PocketkitStore
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.data.LongJobHandle
import app.pocketkit.ui.data.PlatformActions
import app.pocketkit.ui.data.allEngines
import app.pocketkit.ui.util.PlatformTime
import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDomainMask
import platform.UIKit.UIViewController

/**
 * The iOS app's root view controller: the same UI and engines as Android. Platform pieces
 * (files, share sheet, shortcuts, widgets) are stubs until the iOS app is built.
 */
fun MainViewController(): UIViewController = ComposeUIViewController { PocketkitApp(iosGraph) }

private val iosGraph: AppGraph by lazy {
    AppGraph(
        store = PocketkitStore.create(documentsPath() + "/pocketkit.preferences_pb") { PlatformTime.now() },
        files = IosFileGateway(),
        platform = IosPlatformActions,
        engines = allEngines(),
    )
}

@OptIn(ExperimentalForeignApi::class)
private fun documentsPath(): String {
    val url = NSFileManager.defaultManager.URLForDirectory(NSDocumentDirectory, NSUserDomainMask, null, true, null)
    return requireNotNull(url?.path) { "No documents directory" }
}

private object IosPlatformActions : PlatformActions {
    override val appVersion: String = "0.1"
    override val canPinShortcuts: Boolean = false
    override val canRequestTile: Boolean = false
    override fun notificationsAllowed(): Boolean = false
    override fun requestNotifications(onResult: (Boolean) -> Unit) = onResult(false)
    override fun pinShortcut(tool: ToolInfo) {}
    override fun updateLauncherShortcuts(tools: List<ToolInfo>) {}
    override fun requestAddTile(tool: ToolInfo) {}
    override fun onTileToolChanged(tool: ToolInfo) {}
    override fun applyTextSelectionTools(toolIds: List<String>) {}
    override fun refreshWidgets() {}
    override fun startLongJob(job: LongJobHandle) {}
}
