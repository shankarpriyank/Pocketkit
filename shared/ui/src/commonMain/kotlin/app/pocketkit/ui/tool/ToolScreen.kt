package app.pocketkit.ui.tool

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.TextFormat
import app.pocketkit.engine.Tone
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.files.formatBytes
import app.pocketkit.registry.ToolInfo
import app.pocketkit.ui.components.ActionBar
import app.pocketkit.ui.components.Banner
import app.pocketkit.ui.components.ButtonKind
import app.pocketkit.ui.components.FavouriteStar
import app.pocketkit.ui.components.Overline
import app.pocketkit.ui.components.PkButton
import app.pocketkit.ui.components.PkCard
import app.pocketkit.ui.components.PkIconButton
import app.pocketkit.ui.components.PkLink
import app.pocketkit.ui.components.PkProgressBar
import app.pocketkit.ui.components.SmallButton
import app.pocketkit.ui.components.StatusPill
import app.pocketkit.ui.components.TextArea
import app.pocketkit.ui.components.ToolTopBar
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.platform.rememberFilePicker
import app.pocketkit.ui.platform.rememberTakePhoto
import app.pocketkit.ui.screens.ToolDetailsSheet
import app.pocketkit.ui.theme.CategoryColors
import app.pocketkit.ui.theme.Pk
import app.pocketkit.ui.util.PlatformTime
import kotlinx.coroutines.launch

/**
 * One screen for all tools: input, options, result, then Save, Share or Copy.
 * The spec's layout picks which of the designed variations to show.
 */
@Composable
fun ToolScreen(
    graph: AppGraph,
    tool: ToolInfo,
    inputId: String?,
    onBack: (() -> Unit)?,
    onOpenTool: (String) -> Unit,
    owner: androidx.lifecycle.ViewModelStoreOwner? = null,
    drafts: ToolDrafts? = null,
    draftKey: String = tool.id,
) {
    val storeOwner = owner ?: checkNotNull(androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner.current)
    val vm = viewModel(viewModelStoreOwner = storeOwner, key = "tool:${tool.id}:${inputId ?: ""}") { ToolViewModel(graph, tool, inputId, drafts, draftKey) }
    val state by vm.state.collectAsState()
    val store by graph.state.collectAsState()
    val colors = Pk.category(tool.category)
    val spec = vm.spec
    val isFavourite = tool.id in store.favourites
    var showDetails by remember { mutableStateOf(false) }
    var showSaveSheet by remember { mutableStateOf(false) }
    var showCancel by remember { mutableStateOf(false) }
    var showNotifyAsk by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val input = spec.input
    val picker = rememberFilePicker(
        accepts = when (input) {
            is InputSpec.Files -> input.accepts
            is InputSpec.Text -> input.acceptsFiles
            InputSpec.None -> emptyList()
        },
        multiple = (input as? InputSpec.Files)?.multiple ?: false,
        media = (input as? InputSpec.Files)?.media ?: false,
        onPicked = vm::addFiles,
    )
    val browse = rememberFilePicker(accepts = (input as? InputSpec.Files)?.accepts ?: emptyList(), multiple = (input as? InputSpec.Files)?.multiple ?: false, media = false, onPicked = vm::addFiles)
    val camera = rememberTakePhoto { uri -> if (uri != null) vm.addFiles(listOf(uri)) }

    fun onSave() {
        if (store.settings.askWhereToSave) showSaveSheet = true else vm.save()
    }

    fun onMainAction() {
        if (spec.longRunning && !store.settings.notificationsAsked && !graph.platform.notificationsAllowed()) {
            showNotifyAsk = true
        } else {
            vm.run()
        }
    }

    val statusTag = when (val st = state.status) {
        is RunStatus.Done -> "status:done"
        is RunStatus.Failed -> "status:failed:" + st.error.message
        is RunStatus.Working -> "status:working"
        RunStatus.Idle -> "status:idle"
    }
    val hints = remember(tool.impl, state.options) { resultHints(tool.impl, state.options) }
    CompositionLocalProvider(LocalResultHints provides hints) {
        Column(Modifier.fillMaxSize().background(Pk.colors.paper).testTag("tool:${tool.id}")) {
            // Test hook: the run state, read by the on-device tool sweep.
            Box(Modifier.size(0.dp).testTag(statusTag))
            ToolTopBar(tool.name, tool.category, onBack) {
                FavouriteStar(tool.name, isFavourite, { vm.toggleFavourite() })
                PkIconButton(PkIcons.MoreVertical, "More options", { showDetails = true })
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    if (state.busy) DelayedBusyBar(colors)
                    when (spec.layout) {
                        ToolLayout.Generator -> GeneratorBody(vm, state, colors)
                        ToolLayout.Text -> TextBody(vm, state, colors, onOpenFile = picker::launch)
                        ToolLayout.Code -> CodeBody(vm, state, colors, onOpenFile = picker::launch)
                        ToolLayout.Calculator -> CalculatorBody(vm, state, colors)
                        ToolLayout.Image -> ImageBody(vm, state, colors)
                        ToolLayout.Files, ToolLayout.Report -> FilesBody(
                            vm, state, colors, tool,
                            onChoose = picker::launch, onBrowse = browse::launch, onCamera = camera::launch,
                            onOpenTool = onOpenTool, onCancel = { showCancel = true },
                        )
                    }
                    state.importProblem?.let { NoticeBanner(it, Tone.Warning, colors) }
                    if (!spec.layout.isFileLayout) {
                        state.saved?.let { saved ->
                            Banner(
                                icon = PkIcons.CheckCircle,
                                title = "Saved to ${saved.label}",
                                tint = Pk.colors.success.copy(alpha = 0.12f),
                                tone = Pk.colors.success,
                                trailing = { PkButton("Open", vm::openSaved, kind = ButtonKind.Text, tone = Pk.colors.success) },
                            )
                        }
                    }
                }
                ToastPill(state.toast, Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp))
            }
            ToolActions(vm, state, colors, onSave = ::onSave, onMain = ::onMainAction, onCancel = { showCancel = true })
        }
    }

    if (showDetails) {
        ToolDetailsSheet(graph, tool, onDismiss = { showDetails = false }, onOpen = null)
    }
    if (showSaveSheet) {
        SaveSheet(
            vm = vm,
            graph = graph,
            colors = colors,
            onDismiss = { showSaveSheet = false },
        )
    }
    state.saveProblem?.let { problem ->
        SaveProblemSheet(problem, colors, onClear = vm::clearCacheAndRetrySave, onElsewhere = { vm.dismissSaveProblem(); showSaveSheet = true }, onDismiss = vm::dismissSaveProblem)
    }
    if (showCancel) {
        CancelJobDialog(tool, onStop = { vm.cancel(); showCancel = false }, onKeep = { showCancel = false })
    }
    if (showNotifyAsk) {
        NotifyAskSheet(
            colors = colors,
            onAllow = {
                showNotifyAsk = false
                scope.launch { graph.store.updateSettings { it.copy(notificationsAsked = true) } }
                graph.platform.requestNotifications { vm.run() }
            },
            onNotNow = {
                showNotifyAsk = false
                scope.launch { graph.store.updateSettings { it.copy(notificationsAsked = true) } }
                vm.run()
            },
        )
    }
}

// ---------------------------------------------------------------- layouts

@Composable
private fun ColumnScope.GeneratorBody(vm: ToolViewModel, state: ToolUiState, colors: CategoryColors) {
    val result = vm.currentResult
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(colors.tint).padding(horizontal = 20.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when (result) {
            is ToolResult.Text -> {
                SelectionContainer {
                    Text(
                        result.value,
                        style = Pk.type.monoLarge.copy(fontSize = if (result.value.length > 40) 18.sp else 25.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.5.sp),
                        color = Pk.colors.ink,
                    )
                }
                result.summary?.let { SummaryHeader(it, colors) }
                result.sections.forEach { SectionView(it, colors) }
            }
            null -> Text(if (state.status is RunStatus.Failed) "" else "…", style = Pk.type.monoLarge, color = Pk.colors.ink3)
            else -> ResultView(result, colors)
        }
        (state.status as? RunStatus.Failed)?.let { ErrorLine(it.error) }
    }
    OptionsCard(vm.spec.options, state.options, vm::setOption, colors, title = null)
}

@Composable
private fun ColumnScope.TextBody(vm: ToolViewModel, state: ToolUiState, colors: CategoryColors, onOpenFile: () -> Unit) {
    val input = vm.spec.input as? InputSpec.Text
    TextInputBlock(vm, state, input, onOpenFile, note = if (vm.isLive) "Updates as you type" else null)
    OptionsCard(vm.spec.options, state.options, vm::setOption, colors)
    (state.status as? RunStatus.Failed)?.let { ErrorBanner(it.error, colors) }
    val result = vm.currentResult
    if (result != null && state.text.isNotEmpty()) ResultView(result, colors)
    if (state.status is RunStatus.Working) PkProgressBar(0.3f, colors.tone)
}

@Composable
private fun TextInputBlock(vm: ToolViewModel, state: ToolUiState, input: InputSpec.Text?, onOpenFile: () -> Unit, note: String?) {
    val clipboard = LocalClipboardManager.current
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (state.text.length > LARGE_TEXT_CHARS) {
            LargeTextPreview(state.text, mono = input?.mono ?: false)
        } else {
            TextArea(
                value = state.text,
                onValueChange = vm::setText,
                placeholder = input?.placeholder ?: "Type or paste text",
                mono = input?.mono ?: false,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton("Paste", PkIcons.Clipboard, { clipboard.getText()?.text?.let { vm.setText(it); vm.setEditingInput(false) } })
            if (state.text.isNotEmpty()) SmallButton("Clear", PkIcons.Trash, { vm.setText(""); vm.setEditingInput(true) })
            if (!input?.acceptsFiles.isNullOrEmpty()) SmallButton("Open file", PkIcons.Folder, onOpenFile)
            Box(Modifier.weight(1f))
            // Only when there's room beside the buttons.
            if (note != null && input?.acceptsFiles.isNullOrEmpty()) Text(note, style = Pk.type.caption, color = Pk.colors.ink3)
        }
    }
}

@Composable
private fun ColumnScope.CodeBody(vm: ToolViewModel, state: ToolUiState, colors: CategoryColors, onOpenFile: () -> Unit) {
    val result = vm.currentResult
    val failed = (state.status as? RunStatus.Failed)?.error
    val showInput = state.editingInput || state.text.isEmpty() || result == null
    if (state.text.isNotEmpty() && (result != null || failed != null)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
            androidx.compose.foundation.layout.FlowRow(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (failed != null) {
                    StatusPill(failed.shortLabel(), Pk.colors.danger)
                } else {
                    result?.summary?.chips?.forEach { ChipView(it, colors) }
                    result?.summary?.detail?.let { Text(it, style = Pk.type.caption, color = Pk.colors.ink3, maxLines = 1) }
                }
            }
            if (result != null && failed == null) {
                PkLink(if (showInput) "Show result" else "Edit input", { vm.setEditingInput(!showInput) }, color = Pk.colors.accent)
            }
        }
    }
    if (showInput || failed != null) {
        TextInputBlock(vm, state, vm.spec.input as? InputSpec.Text, onOpenFile, note = null)
        failed?.let { ErrorBanner(it, colors) }
    }
    if (!showInput && failed == null && result != null) {
        when (result) {
            is ToolResult.Text -> {
                if (result.value.isNotEmpty()) TextResultCard(result.value, result.format.takeIf { it != TextFormat.Plain } ?: TextFormat.Mono, colors)
                result.sections.forEach { SectionView(it, colors) }
                result.summary?.notice?.let { NoticeBanner(it.text, it.tone, colors) }
            }
            else -> ResultView(result, colors, showSummary = false)
        }
    }
    OptionsCard(vm.spec.options, state.options, vm::setOption, colors)
}

@Composable
private fun ColumnScope.CalculatorBody(vm: ToolViewModel, state: ToolUiState, colors: CategoryColors) {
    // As designed: what kind of thing first, then the number you type, then the units.
    val ordered = vm.spec.options.sortedBy { option ->
        when {
            option is OptionSpec.Choice && option.style == app.pocketkit.engine.ChoiceStyle.Chips -> 0
            option is OptionSpec.TextField -> 1
            else -> 2
        }
    }
    OptionsCard(ordered, state.options, vm::setOption, colors, title = null)
    (state.status as? RunStatus.Failed)?.let { ErrorBanner(it.error, colors) }
    val result = vm.currentResult
    if (result != null && state.status !is RunStatus.Failed) {
        result.summary?.let { summary ->
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(colors.tint).padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                summary.headline?.let { SelectionContainer { Text(it, style = Pk.type.displayLarge, color = Pk.colors.ink) } }
                summary.detail?.let { Text(it, style = Pk.type.bodyStrong, color = colors.tone) }
            }
            summary.notice?.let { NoticeBanner(it.text, it.tone, colors) }
        }
        when (result) {
            is ToolResult.Report -> result.sections.forEach { SectionView(it, colors) }
            is ToolResult.Text -> {
                if (result.value.isNotEmpty()) TextResultCard(result.value, result.format, colors)
                result.sections.forEach { SectionView(it, colors) }
            }
            else -> ResultView(result, colors, showSummary = false)
        }
    }
}

@Composable
private fun ColumnScope.ImageBody(vm: ToolViewModel, state: ToolUiState, colors: CategoryColors) {
    val visible = vm.spec.options
    val splitAt = visible.indexOfFirst { it is OptionSpec.ColorOption }.let { if (it < 0) visible.size else it }
    OptionsCard(visible.take(splitAt), state.options, vm::setOption, colors, title = null)
    val result = vm.currentResult
    (state.status as? RunStatus.Failed)?.let { ErrorBanner(it.error, colors) }
    if (result is ToolResult.Image && state.status !is RunStatus.Failed) {
        ImagePreview(result)
        result.summary?.detail?.let {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(PkIcons.Info, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(18.dp))
                Text(it, style = Pk.type.caption, color = Pk.colors.ink3)
            }
        }
        result.summary?.notice?.let { NoticeBanner(it.text, it.tone, colors) }
    } else if (result != null && result !is ToolResult.Image) {
        ResultView(result, colors)
    }
    OptionsCard(visible.drop(splitAt), state.options, vm::setOption, colors, title = null)
}

/** "Updating…" for live tools, but only when a recalculation takes long enough to notice. */
@Composable
private fun DelayedBusyBar(colors: CategoryColors) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(400)
        visible = true
    }
    if (visible) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            PkProgressBar(0.35f, colors.tone, height = 4.dp)
            Text("Updating…", style = Pk.type.caption, color = Pk.colors.ink3)
        }
    }
}

/** Above this, the input shows as a read-only preview: editing megabytes in a text box freezes a phone. */
private const val LARGE_TEXT_CHARS = 150_000

@Composable
private fun LargeTextPreview(text: String, mono: Boolean) {
    val lines = remember(text) { text.count { it == '\n' } + 1 }
    val preview = remember(text) { text.take(2_000) }
    PkCard(spacing = 10.dp, radius = 18.dp) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(PkIcons.FileText, contentDescription = null, tint = Pk.colors.ink2, modifier = Modifier.size(20.dp))
            Text(
                "Large text · ${formatBytes(text.encodeToByteArray().size.toLong())} · ${lines} lines",
                style = Pk.type.bodyStrong, color = Pk.colors.ink,
            )
        }
        Text(
            preview + "…",
            style = if (mono) Pk.type.mono14 else Pk.type.body15,
            color = Pk.colors.ink2,
            maxLines = 8,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
        Text("Showing the start. The tool works on all of it.", style = Pk.type.caption, color = Pk.colors.ink3)
    }
}

// ---------------------------------------------------------------- bottom actions

@Composable
private fun ToolActions(vm: ToolViewModel, state: ToolUiState, colors: CategoryColors, onSave: () -> Unit, onMain: () -> Unit, onCancel: () -> Unit) {
    val spec = vm.spec
    val result = vm.currentResult
    val hasResult = result != null && state.status !is RunStatus.Failed
    val working = state.status is RunStatus.Working
    val done = state.status is RunStatus.Done
    val big = true
    // Files and on-demand tools before they run: the main verb.
    if (spec.runMode is RunMode.OnAction && !done && !(spec.layout == ToolLayout.Code && hasResult)) {
        val needsInput = when (spec.input) {
            InputSpec.None -> false
            is InputSpec.Text -> state.text.isEmpty()
            is InputSpec.Files -> state.files.isEmpty()
        }
        if (spec.layout in setOf(ToolLayout.Files, ToolLayout.Report) && needsInput) return
        ActionBar {
            if (working) {
                PkButton("Cancel", onCancel, Modifier.weight(1f), icon = PkIcons.Close, kind = ButtonKind.Tonal, tone = colors.tone, tint = colors.tint, large = big)
            } else {
                PkButton((spec.runMode as RunMode.OnAction).label, onMain, Modifier.weight(1f), icon = PkIcons.Sparkle, tone = colors.tone, onTone = colors.onTone, large = big, enabled = !needsInput)
            }
        }
        return
    }
    if (!hasResult) return
    val output = spec.output
    ActionBar {
        when {
            spec.layout == ToolLayout.Generator -> {
                PkButton("Copy", vm::copy, Modifier.weight(1f), icon = PkIcons.Copy, tone = colors.tone, onTone = colors.onTone, large = big)
                PkButton("New", vm::run, icon = PkIcons.Refresh, kind = ButtonKind.Tonal, tone = colors.tone, tint = colors.tint, large = big)
            }
            result is ToolResult.Image -> {
                if (output.canSave) {
                    PkButton(if (state.saved != null) "Saved" else "Save image", onSave, Modifier.weight(1f), icon = if (state.saved != null) PkIcons.Check else PkIcons.Download, tone = colors.tone, onTone = colors.onTone, large = big, enabled = state.saved == null)
                }
                if (output.canCopy) PkIconButton(PkIcons.Copy, "Copy image", vm::copy, size = 56.dp)
                if (output.canShare) PkIconButton(PkIcons.Share, "Share", vm::share, size = 56.dp)
            }
            result is ToolResult.Files -> {
                PkButton(if (state.saved != null) "Saved" else if (result.files.size > 1) "Save ${result.files.size} files" else "Save", onSave, Modifier.weight(1f), icon = if (state.saved != null) PkIcons.Check else PkIcons.Download, tone = colors.tone, onTone = colors.onTone, large = big, enabled = state.saved == null)
                PkButton("Share", vm::share, icon = PkIcons.Share, kind = ButtonKind.Tonal, tone = colors.tone, tint = colors.tint, large = big)
                PkIconButton(PkIcons.Refresh, "Start over", vm::startOver, size = 56.dp)
            }
            else -> {
                val label = when {
                    spec.layout == ToolLayout.Calculator -> "Copy result"
                    result is ToolResult.Report && spec.layout == ToolLayout.Text -> "Copy stats"
                    result is ToolResult.Report -> "Copy all"
                    else -> "Copy"
                }
                if (output.canCopy) PkButton(label, vm::copy, Modifier.weight(1f), icon = PkIcons.Copy, tone = colors.tone, onTone = colors.onTone, large = big)
                if (output.canSave && result is ToolResult.Text && spec.layout != ToolLayout.Calculator) {
                    PkIconButton(if (state.saved != null) PkIcons.Check else PkIcons.Download, if (state.saved != null) "Saved" else "Save as file", onSave, size = 56.dp, enabled = state.saved == null)
                }
                if (output.canShare) PkIconButton(PkIcons.Share, "Share", vm::share, size = 56.dp)
            }
        }
    }
}

// ---------------------------------------------------------------- shared bits

@Composable
fun ErrorLine(error: ToolError) {
    Text(error.message, style = Pk.type.caption, color = Pk.colors.danger)
}

@Composable
fun ErrorBanner(error: ToolError, colors: CategoryColors) {
    val where = (error as? ToolError.InvalidInput)?.let { e ->
        listOfNotNull(e.line?.let { "line $it" }, e.column?.let { "column $it" }).joinToString(", ").ifEmpty { null }
    }
    Banner(
        icon = PkIcons.Warning,
        title = error.message,
        body = where?.let { "At $it" } ?: when (error) {
            is ToolError.TooLarge -> "This tool works with up to ${formatBytes(error.limitBytes)}."
            else -> null
        },
        tint = Pk.colors.danger.copy(alpha = 0.10f),
        tone = Pk.colors.danger,
    )
}

fun ToolError.shortLabel(): String = when (this) {
    is ToolError.InvalidInput -> buildString {
        append("Invalid")
        if (line != null) append(" · line $line")
    }
    is ToolError.Damaged -> "Can't open"
    is ToolError.TooLarge -> "Too large"
    is ToolError.NeedsPassword -> "Locked"
    is ToolError.Unsupported -> "Not supported"
}

@Composable
fun ToastPill(text: String?, modifier: Modifier = Modifier) {
    AnimatedVisibility(text != null, modifier, enter = fadeIn(), exit = fadeOut()) {
        Row(
            Modifier.clip(RoundedCornerShape(999.dp)).background(Pk.colors.ink).padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(PkIcons.Check, contentDescription = null, tint = Pk.colors.paper, modifier = Modifier.size(18.dp))
            Text(text ?: "", style = Pk.type.chip, color = Pk.colors.paper)
        }
    }
}

/** How long a job took, as the Done header writes it: "Done in 3 seconds". */
fun tookText(ms: Long, verb: String = "Done"): String {
    val s = (ms + 500) / 1000
    return when {
        ms < 1000 -> "$verb in under a second"
        s < 60 -> "$verb in $s second${if (s == 1L) "" else "s"}"
        else -> "$verb in ${s / 60} min ${s % 60} s"
    }
}

internal fun elapsedSince(startedAt: Long): Long = PlatformTime.now() - startedAt
