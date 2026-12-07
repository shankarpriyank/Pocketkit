package app.pocketkit.ui.tool

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.LocalFile
import app.pocketkit.engine.Options
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolException
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolSpec
import app.pocketkit.files.FileKind
import app.pocketkit.files.SaveTarget
import app.pocketkit.files.SavedLocation
import app.pocketkit.files.StorageFullException
import app.pocketkit.registry.ToolInfo
import app.pocketkit.storage.SaveKind
import app.pocketkit.storage.SavedFile
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.data.LongJobHandle
import app.pocketkit.ui.data.PendingInput
import app.pocketkit.ui.util.PlatformTime
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed interface RunStatus {
    data object Idle : RunStatus
    data class Working(val progress: Float?, val startedAt: Long) : RunStatus
    data class Done(val result: ToolResult, val tookMs: Long) : RunStatus
    data class Failed(val error: ToolError) : RunStatus
}

/** A problem saving, shown with its own sheet. */
sealed interface SaveProblem {
    data class StorageFull(val neededBytes: Long, val freeBytes: Long, val cacheBytes: Long) : SaveProblem
    data class Other(val message: String) : SaveProblem
}

data class ToolUiState(
    val text: String = "",
    val files: List<LocalFile> = emptyList(),
    val userOptions: Map<String, Any?> = emptyMap(),
    val options: Options = Options.Empty,
    val status: RunStatus = RunStatus.Idle,
    /** The last good result: kept on screen while a live tool re-runs, so nothing flickers. */
    val lastResult: ToolResult? = null,
    /** Code layout: showing the input editor instead of the formatted output. */
    val editingInput: Boolean = true,
    val importing: Boolean = false,
    val importProblem: String? = null,
    val saved: SavedLocation? = null,
    val saveProblem: SaveProblem? = null,
    /** Shows a transient confirmation such as "Copied". */
    val toast: String? = null,
    /** A live recalculation is running (shown only if it takes more than a moment). */
    val busy: Boolean = false,
)

/** Runs one tool. Every tool goes through this, which is what makes them all behave alike. */
/** Where a tool keeps its typed text and chosen options so they survive the app being killed. */
interface ToolDrafts {
    fun load(key: String): ToolDraft?
    fun save(key: String, draft: ToolDraft)
}

data class ToolDraft(val text: String, val options: Map<String, String>)

class ToolViewModel(
    private val graph: AppGraph,
    val tool: ToolInfo,
    inputId: String?,
    private val drafts: ToolDrafts? = null,
    private val draftKey: String = tool.id,
) : ViewModel() {
    private val engine = requireNotNull(graph.engineFor(tool)) { "No engine for ${tool.impl}" }
    val spec: ToolSpec = engine.spec(tool.preset)

    private val _state = MutableStateFlow(
        ToolUiState(
            options = Options.merge(spec, tool.preset, emptyMap()),
            editingInput = spec.layout == ToolLayout.Code,
        ),
    )
    val state: StateFlow<ToolUiState> = _state.asStateFlow()

    private var runJob: Job? = null
    /** Engines can't be interrupted mid-run, so runs take turns: a newer request waits, older waiting ones are dropped. */
    private val runLock = Mutex()
    private var output: LocalFile? = null
    private var longJob: ToolLongJob? = null

    val isLive: Boolean get() = spec.runMode == RunMode.Live

    init {
        viewModelScope.launch { graph.store.markUsed(tool.id) }
        val pending = inputId?.let { graph.take(it) }
        when (pending) {
            is PendingInput.Text -> {
                setText(pending.text)
                // Text handed over from another app: show the result first, as the design does.
                setEditingInput(false)
            }
            is PendingInput.Uris -> addFiles(pending.uris)
            null -> {
                val draft = drafts?.load(draftKey)
                if (draft != null) {
                    restoreOptions(draft.options)
                    if (draft.text.isNotEmpty()) setText(draft.text) else if (isLive && spec.input is InputSpec.None) schedule(immediate = true)
                } else if (isLive && (spec.input is InputSpec.None)) {
                    schedule(immediate = true)
                }
            }
        }
    }

    // ---- input ----

    private fun restoreOptions(saved: Map<String, String>) {
        if (saved.isEmpty()) return
        val user: Map<String, Any?> = saved.mapValues { (k, v) ->
            when (spec.options.firstOrNull { it.key == k }) {
                is app.pocketkit.engine.OptionSpec.Toggle -> v.toBoolean()
                is app.pocketkit.engine.OptionSpec.Slider -> v.toDoubleOrNull()
                else -> v
            }
        }
        _state.update { it.copy(userOptions = user, options = Options.merge(spec, tool.preset, user)) }
    }

    private fun persistDraft() {
        val s = _state.value
        drafts?.save(draftKey, ToolDraft(s.text, s.userOptions.mapNotNull { (k, v) -> v?.let { k to it.toString() } }.toMap()))
    }

    fun setText(value: String) {
        _state.update { it.copy(text = value, saved = null) }
        persistDraft()
        output = null
        if (isLive) schedule()
        else _state.update { it.copy(status = RunStatus.Idle) }
    }

    fun setOption(key: String, value: Any?) {
        _state.update {
            val user = it.userOptions + (key to value)
            it.copy(userOptions = user, options = Options.merge(spec, tool.preset, user), saved = null)
        }
        persistDraft()
        output = null
        if (isLive) schedule()
    }

    /** Opens picked, shared or camera items: files for file tools, text for text tools. */
    fun addFiles(uris: List<String>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(importing = true, importProblem = null) }
            val result = runCatching { graph.files.importToJob(uris) }
            val imported = result.getOrNull()
            when {
                imported == null -> _state.update { it.copy(importing = false, importProblem = "Pocketkit couldn't open that file.") }
                spec.input is InputSpec.Text -> {
                    val file = imported.files.firstOrNull()
                    if (file == null) {
                        _state.update { it.copy(importing = false, importProblem = "Pocketkit couldn't open that file.") }
                    } else {
                        try {
                            val text = graph.files.readText(file, (spec.input as InputSpec.Text).maxChars)
                            _state.update { it.copy(importing = false) }
                            setText(text)
                            // A whole file was loaded: show what the tool made of it first.
                            setEditingInput(false)
                        } catch (e: ToolException) {
                            _state.update { it.copy(importing = false, status = RunStatus.Failed(e.error)) }
                        }
                    }
                }
                else -> {
                    val files = spec.input.let { input ->
                        if (input is InputSpec.Files && !input.multiple) imported.files.take(1) else _state.value.files + imported.files
                    }
                    val tooBig = (spec.input as? InputSpec.Files)?.maxBytesEach?.let { limit -> files.firstOrNull { it.sizeBytes > limit }?.let { it to limit } }
                    _state.update {
                        it.copy(
                            importing = false,
                            files = files,
                            saved = null,
                            status = if (tooBig != null) RunStatus.Failed(ToolError.TooLarge(tooBig.first.name, tooBig.second)) else RunStatus.Idle,
                            importProblem = imported.failed.takeIf { f -> f.isNotEmpty() }?.let { f -> "Couldn't open ${f.joinToString()}" },
                        )
                    }
                    if (isLive && tooBig == null) schedule(immediate = true)
                }
            }
        }
    }

    fun removeFile(index: Int) {
        _state.update { s -> s.copy(files = s.files.filterIndexed { i, _ -> i != index }, status = RunStatus.Idle, lastResult = null) }
    }

    fun moveFile(from: Int, to: Int) {
        _state.update { s ->
            val list = s.files.toMutableList()
            if (from !in list.indices || to !in list.indices) return@update s
            list.add(to, list.removeAt(from))
            s.copy(files = list)
        }
    }

    fun setEditingInput(editing: Boolean) = _state.update { it.copy(editingInput = editing) }

    /** Start over: back to the empty state with the same options. */
    fun startOver() {
        runJob?.cancel()
        output = null
        _state.update { it.copy(text = "", files = emptyList(), status = RunStatus.Idle, lastResult = null, saved = null, editingInput = spec.layout == ToolLayout.Code) }
        if (isLive && spec.input is InputSpec.None) schedule(immediate = true)
    }

    // ---- running ----

    private fun hasInput(s: ToolUiState): Boolean = when (spec.input) {
        InputSpec.None -> true
        is InputSpec.Text -> s.text.isNotEmpty()
        is InputSpec.Files -> s.files.isNotEmpty()
    }

    private fun schedule(immediate: Boolean = false) {
        runJob?.cancel()
        val snapshot = _state.value
        if (!hasInput(snapshot)) {
            _state.update { it.copy(status = RunStatus.Idle, lastResult = null) }
            return
        }
        runJob = viewModelScope.launch {
            if (!immediate) delay(140)
            execute()
        }
    }

    /** The main button for on-demand tools, and "New" for generators. */
    fun run() {
        runJob?.cancel()
        if (!hasInput(_state.value)) return
        if (spec.longRunning) {
            startLong()
            return
        }
        runJob = viewModelScope.launch { execute() }
    }

    private suspend fun execute() = runLock.withLock { executeLocked() }

    private suspend fun executeLocked() {
        val s = _state.value
        if (isLive) _state.update { it.copy(busy = true) }
        val input = when (spec.input) {
            InputSpec.None -> ToolInput.None
            is InputSpec.Text -> ToolInput.Text(s.text)
            is InputSpec.Files -> ToolInput.Files(s.files)
        }
        val started = PlatformTime.now()
        if (!isLive) _state.update { it.copy(status = RunStatus.Working(null, started), saved = null) }
        try {
            val result = withContext(Dispatchers.Default) {
                engine.run(input, s.options) { p -> _state.update { st -> if (st.status is RunStatus.Working) st.copy(status = RunStatus.Working(p, started)) else st } }
            }
            output = null
            _state.update {
                it.copy(
                    status = RunStatus.Done(result, PlatformTime.now() - started),
                    lastResult = result,
                    editingInput = if (spec.layout == ToolLayout.Code && !isLive) false else it.editingInput,
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: ToolException) {
            _state.update { it.copy(status = RunStatus.Failed(e.error), lastResult = if (isLive) null else it.lastResult) }
        } catch (e: Throwable) {
            _state.update { it.copy(status = RunStatus.Failed(ToolError.Unsupported(e.message ?: "Something went wrong"))) }
        } finally {
            if (isLive) _state.update { it.copy(busy = false) }
        }
    }

    fun cancel() {
        runJob?.cancel()
        longJob?.markFinished()
        longJob = null
        _state.update { it.copy(status = RunStatus.Idle) }
    }

    private fun startLong() {
        val handle = ToolLongJob(tool.name, _state.value.files.firstOrNull()?.name ?: tool.name) { cancel() }
        longJob = handle
        runJob = viewModelScope.launch {
            launch {
                _state.collect { st -> handle.progress.value = (st.status as? RunStatus.Working)?.progress }
            }.also { watcher ->
                try {
                    execute()
                } finally {
                    watcher.cancel()
                    handle.markFinished()
                }
            }
        }
        graph.platform.startLongJob(handle)
    }

    // ---- output ----

    val currentResult: ToolResult? get() = (_state.value.status as? RunStatus.Done)?.result ?: _state.value.lastResult

    /** Text that Copy puts on the clipboard. */
    fun copyText(): String? = when (val r = currentResult) {
        is ToolResult.Text -> r.value.ifEmpty { null } ?: r.sections.joinToString("\n") { s -> s.items.joinToString("\n") { "${it.label}: ${it.value}" } }
        is ToolResult.Report -> r.plainText ?: buildString {
            r.summary?.headline?.let { appendLine(it) }
            r.sections.forEach { section ->
                section.title?.let { appendLine(it) }
                section.items.forEach { appendLine("${it.label}: ${it.value}") }
            }
        }.trim()
        else -> null
    }

    fun copy() {
        val r = currentResult ?: return
        viewModelScope.launch {
            if (r is ToolResult.Image) {
                graph.files.copyImage(outputFile() ?: return@launch)
                toast("Image copied")
            } else {
                val text = copyText() ?: return@launch
                graph.files.copyText(text, tool.name)
                toast("Copied")
            }
        }
    }

    fun share() {
        val r = currentResult ?: return
        viewModelScope.launch {
            when (r) {
                is ToolResult.Text -> if (r.value.length < 100_000 && r.fileName == null) graph.files.shareText(copyText() ?: return@launch) else graph.files.shareFiles(listOfNotNull(outputFile()))
                is ToolResult.Report -> graph.files.shareText(copyText() ?: return@launch)
                else -> graph.files.shareFiles(listOfNotNull(outputFile()) + ((r as? ToolResult.Files)?.files?.drop(1) ?: emptyList()))
            }
        }
    }

    /** The file Save and Share use, written once per result. */
    suspend fun outputFile(): LocalFile? {
        output?.let { return it }
        val made = when (val r = currentResult) {
            is ToolResult.Text -> graph.files.writeText(r.value, r.fileName ?: defaultFileName(r), r.mimeType)
            is ToolResult.Image -> graph.files.writePng(r.image, r.fileName)
            is ToolResult.Files -> r.files.firstOrNull()
            is ToolResult.Report -> graph.files.writeText(copyText() ?: "", "${tool.id}.txt", "text/plain")
            null -> null
        }
        output = made
        return made
    }

    private fun defaultFileName(r: ToolResult.Text): String = when (r.mimeType) {
        "application/json" -> "${tool.id}.json"
        "text/csv" -> "${tool.id}.csv"
        "text/html" -> "${tool.id}.html"
        "text/markdown" -> "${tool.id}.md"
        else -> "${tool.id}.txt"
    }

    suspend fun suggestedFileName(): String = outputFile()?.name ?: "${tool.id}.txt"

    fun outputKind(): FileKind = when (val r = currentResult) {
        is ToolResult.Image -> FileKind.Images
        is ToolResult.Files -> FileKind.of(r.files.firstOrNull()?.mimeType ?: "")
        is ToolResult.Text -> FileKind.of(r.mimeType)
        else -> FileKind.Documents
    }

    /** Saves to the folder for this kind of file (picked once), or the default Pocketkit folder. */
    fun save(fileName: String? = null, folder: SaveTarget.Folder? = null) {
        viewModelScope.launch {
            val file = outputFile() ?: return@launch
            val kind = outputKind()
            val settings = graph.state.value.settings
            val target = folder ?: settings.saveFolders[kind.toSaveKind()]?.let { SaveTarget.Folder(it.uri, it.label) } ?: SaveTarget.Default(kind)
            try {
                val many = (currentResult as? ToolResult.Files)?.files.orEmpty()
                val location = if (many.size > 1) {
                    var last: SavedLocation? = null
                    many.forEach { f ->
                        last = graph.files.save(f, target, f.name)
                        graph.store.addSavedFile(SavedFile(last!!.name ?: f.name, f.sizeBytes, tool.id, locationLabel = last!!.label, uri = last!!.uri))
                    }
                    last!!
                } else {
                    val name = fileName?.takeIf { it.isNotBlank() } ?: file.name
                    graph.files.save(file, target, name).also {
                        graph.store.addSavedFile(SavedFile(it.name ?: name, file.sizeBytes, tool.id, locationLabel = it.label, uri = it.uri))
                    }
                }
                _state.update { it.copy(saved = location, saveProblem = null) }
            } catch (e: StorageFullException) {
                _state.update { it.copy(saveProblem = SaveProblem.StorageFull(e.neededBytes, e.freeBytes, graph.files.cacheSizeBytes())) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _state.update { it.copy(saveProblem = SaveProblem.Other(e.message ?: "Couldn't save")) }
            }
        }
    }

    fun dismissSaveProblem() = _state.update { it.copy(saveProblem = null) }

    fun clearCacheAndRetrySave() {
        viewModelScope.launch {
            graph.files.clearCache()
            output = null
            _state.update { it.copy(saveProblem = null) }
            save()
        }
    }

    fun openSaved() {
        val saved = _state.value.saved ?: return
        viewModelScope.launch { graph.files.openSaved(saved.uri, outputFile()?.mimeType ?: "*/*") }
    }

    fun setAskWhereToSave(ask: Boolean) {
        viewModelScope.launch { graph.store.updateSettings { it.copy(askWhereToSave = ask) } }
    }

    fun toggleFavourite() {
        viewModelScope.launch { graph.store.toggleFavourite(tool.id) }
    }

    private fun toast(text: String) {
        _state.update { it.copy(toast = text) }
        viewModelScope.launch {
            delay(1800)
            _state.update { if (it.toast == text) it.copy(toast = null) else it }
        }
    }

    fun dismissImportProblem() = _state.update { it.copy(importProblem = null) }

    override fun onCleared() {
        // A long job keeps running in the service only while its tool screen exists in the back stack.
        longJob?.markFinished()
    }
}

internal fun FileKind.toSaveKind(): SaveKind = when (this) {
    FileKind.Images -> SaveKind.Images
    FileKind.Documents -> SaveKind.Documents
    FileKind.Media -> SaveKind.Media
    FileKind.Other -> SaveKind.Other
}

private class ToolLongJob(override val title: String, override val subtitle: String, private val onCancel: () -> Unit) : LongJobHandle {
    override val progress = MutableStateFlow<Float?>(null)
    override val finished = MutableStateFlow(false)
    override fun cancel() = onCancel()
    fun markFinished() {
        finished.value = true
    }
}
