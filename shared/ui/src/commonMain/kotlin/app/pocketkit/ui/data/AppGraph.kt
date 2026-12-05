package app.pocketkit.ui.data

import app.pocketkit.engine.EngineCatalog
import app.pocketkit.engine.ToolEngine
import app.pocketkit.files.FileGateway
import app.pocketkit.registry.ToolInfo
import app.pocketkit.registry.ToolRegistry
import app.pocketkit.storage.PocketkitStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import app.pocketkit.storage.StoreState

/** What the platform does that the shared UI can't: permissions, launcher, tile, widgets. */
interface PlatformActions {
    val appVersion: String
    val canPinShortcuts: Boolean
    val canRequestTile: Boolean
    fun notificationsAllowed(): Boolean
    /** Asks for the notification permission (Android 13+). */
    fun requestNotifications(onResult: (Boolean) -> Unit)
    /** "Add to home screen": a pinned launcher shortcut that opens this tool. */
    fun pinShortcut(tool: ToolInfo)
    /** Long-press shortcuts on the app icon: your top four favourites. */
    fun updateLauncherShortcuts(tools: List<ToolInfo>)
    /** Asks the system to add the Quick Settings tile (Android 13+). */
    fun requestAddTile(tool: ToolInfo)
    fun onTileToolChanged(tool: ToolInfo)
    /** Which text tools appear in the text-selection menu. */
    fun applyTextSelectionTools(toolIds: List<String>)
    fun refreshWidgets()
    /** Runs a long job in a foreground service so it keeps going in the background. */
    fun startLongJob(job: LongJobHandle)
}

/** A job the platform keeps alive with a progress notification. */
interface LongJobHandle {
    val title: String
    val subtitle: String
    val progress: StateFlow<Float?>
    val finished: StateFlow<Boolean>
    fun cancel()
}

/** Input that arrived from outside the app (share, Open with, text selection) waiting for a tool. */
sealed interface PendingInput {
    data class Uris(val uris: List<String>) : PendingInput
    data class Text(val text: String) : PendingInput
}

/**
 * The app's object graph, built once per process by the platform and handed to [app.pocketkit.ui.PocketkitApp].
 */
class AppGraph(
    val store: PocketkitStore,
    val files: FileGateway,
    val platform: PlatformActions,
    engines: List<ToolEngine>,
    val tools: List<ToolInfo> = ToolRegistry.all,
) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val catalog = EngineCatalog(engines)
    val directory = ToolDirectory(tools, catalog)

    private val initialState = StoreState()
    val state: StateFlow<StoreState> = store.state.stateIn(scope, SharingStarted.Eagerly, initialState)

    private val _loaded = MutableStateFlow(false)
    /** False until the stored settings have been read once, so the first frame never flashes defaults. */
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    private val pending = mutableMapOf<String, PendingInput>()
    private var nextPending = 0

    /** Parks input from outside the app and returns an id a route can carry. */
    fun park(input: PendingInput): String {
        val id = "in${nextPending++}"
        pending[id] = input
        return id
    }

    fun peek(id: String): PendingInput? = pending[id]
    fun take(id: String): PendingInput? = pending.remove(id)

    private val _openRequests = MutableStateFlow<OpenRequest?>(null)
    /** Requests from entry points (shortcut, tile, widget, share) for the running UI to handle. */
    val openRequests: StateFlow<OpenRequest?> = _openRequests.asStateFlow()

    fun requestOpen(request: OpenRequest) {
        _openRequests.value = request
    }

    fun consumeOpenRequest() {
        _openRequests.value = null
    }

    fun engineFor(tool: ToolInfo): ToolEngine? = catalog[tool.impl]

    init {
        scope.launch { files.cleanUpOnStart() }
        scope.launch {
            // StateFlow drops values equal to the default, so wait on the store itself.
            store.state.first()
            _loaded.value = true
        }
    }
}

/** Where an entry point wants the app to go. */
sealed interface OpenRequest {
    data class Tool(val toolId: String, val inputId: String? = null) : OpenRequest
    data class OpenWith(val inputId: String) : OpenRequest
    data class Search(val query: String = "") : OpenRequest
    data object Home : OpenRequest
}
