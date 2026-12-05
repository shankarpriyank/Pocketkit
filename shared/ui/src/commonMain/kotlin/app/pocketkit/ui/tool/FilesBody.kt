package app.pocketkit.ui.tool

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.LocalFile
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.files.formatBytes
import app.pocketkit.registry.ToolInfo
import app.pocketkit.ui.components.ButtonKind
import app.pocketkit.ui.components.CategoryIconTile
import app.pocketkit.ui.components.PkButton
import app.pocketkit.ui.components.PkCard
import app.pocketkit.ui.components.PkIconButton
import app.pocketkit.ui.components.PkLink
import app.pocketkit.ui.components.PkProgressBar
import app.pocketkit.ui.components.StatusPill
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.theme.CategoryColors
import app.pocketkit.ui.theme.Pk

/** File tools: choose, adjust, work, done; plus the damaged, too-large and locked states. */
@Composable
fun ColumnScope.FilesBody(
    vm: ToolViewModel,
    state: ToolUiState,
    colors: CategoryColors,
    tool: ToolInfo,
    onChoose: () -> Unit,
    onBrowse: () -> Unit,
    onCamera: () -> Unit,
    onOpenTool: (String) -> Unit,
    onCancel: () -> Unit,
) {
    val input = vm.spec.input as? InputSpec.Files ?: return
    val status = state.status
    val failed = (status as? RunStatus.Failed)?.error

    if (state.files.isEmpty() && failed == null) {
        EmptyFilesState(input, colors, tool, onChoose, onBrowse, onCamera)
        return
    }
    if (failed != null && failed !is ToolError.InvalidInput && failed !is ToolError.Unsupported) {
        FileErrorState(failed, state.files.firstOrNull(), colors, onChooseAnother = onChoose)
        return
    }

    if (status is RunStatus.Working) {
        PkCard(spacing = 12.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Working…", style = Pk.type.section, color = Pk.colors.ink, modifier = Modifier.weight(1f))
                status.progress?.let { Text("${(it * 100).toInt()}%", style = Pk.type.bodyStrong, color = colors.tone) }
            }
            PkProgressBar(status.progress ?: 0.05f, colors.tone)
            Text(state.files.firstOrNull()?.name ?: "", style = Pk.type.caption, color = Pk.colors.ink3)
            if (vm.spec.longRunning) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(PkIcons.Bell, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(18.dp))
                    Text("You can leave the app. We'll keep going and send a notification when it's ready.", style = Pk.type.caption, color = Pk.colors.ink2)
                }
            }
        }
    }

    val result = (status as? RunStatus.Done)?.result
    if (result != null) {
        DoneHeader(result.summary?.headline ?: "Done", tookText((status as RunStatus.Done).tookMs))
        when (result) {
            is ToolResult.Files -> {
                if (result.comparison.isNotEmpty()) ComparisonCard(result.comparison, colors)
                result.items.sortedBy { it.ok }.forEach { item ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(if (item.ok) PkIcons.CheckCircle else PkIcons.XCircle, contentDescription = null, tint = if (item.ok) Pk.colors.success else Pk.colors.danger, modifier = Modifier.size(22.dp))
                        Column(Modifier.weight(1f)) {
                            Text(item.name, style = Pk.type.rowTitle, color = Pk.colors.ink)
                            Text(item.detail, style = Pk.type.caption, color = Pk.colors.ink3)
                        }
                    }
                }
                result.files.take(3).forEach { OutputFileRow(it) }
            }
            else -> ResultView(result, colors, showSummary = false)
        }
        result.summary?.notice?.let { NoticeBanner(it.text, it.tone, colors) }
        state.saved?.let { saved ->
            app.pocketkit.ui.components.Banner(
                icon = PkIcons.CheckCircle,
                title = "Saved to ${saved.label}",
                tint = Pk.colors.success.copy(alpha = 0.12f),
                tone = Pk.colors.success,
                trailing = { PkButton("Open", vm::openSaved, kind = ButtonKind.Text, tone = Pk.colors.success) },
            )
        }
        return
    }

    // Chosen files, then options.
    PkCard(padding = PaddingValues(14.dp), spacing = 10.dp) {
        state.files.forEachIndexed { index, file ->
            FileRow(file, onRemove = { vm.removeFile(index) }, onReplace = if (!input.multiple) onChoose else null)
        }
        if (input.multiple) PkLink("Add more", onChoose, color = colors.tone, icon = PkIcons.Plus)
    }
    if (status !is RunStatus.Working) {
        OptionsCard(vm.spec.options, state.options, vm::setOption, colors)
        failed?.let { ErrorBanner(it, colors) }
    }
}

@Composable
private fun EmptyFilesState(input: InputSpec.Files, colors: CategoryColors, tool: ToolInfo, onChoose: () -> Unit, onBrowse: () -> Unit, onCamera: () -> Unit) {
    PkCard(padding = PaddingValues(24.dp), spacing = 14.dp) {
        CategoryIconTile(tool.category, size = 64.dp, radius = 20.dp, iconSize = 30.dp)
        Text(input.chooseTitle, style = Pk.type.sheetTitle, color = Pk.colors.ink)
        val limit = input.maxBytesEach?.let { " · up to ${formatBytes(it)} each" } ?: ""
        Text(input.typesLabel + limit, style = Pk.type.body15, color = Pk.colors.ink2)
        val noun = if (input.media && input.accepts.all { it.startsWith("image/") }) (if (input.multiple) "photos" else "a photo") else (if (input.multiple) "files" else "a file")
        PkButton("Choose $noun", onChoose, Modifier.fillMaxWidth(), icon = if (input.media) PkIcons.Image else PkIcons.Folder, tone = colors.tone, onTone = colors.onTone)
        if (input.media) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PkButton("Browse files", onBrowse, Modifier.weight(1f), icon = PkIcons.Folder, kind = ButtonKind.Outline)
                if (input.accepts.any { it.startsWith("image/") }) PkButton("Take photo", onCamera, Modifier.weight(1f), icon = PkIcons.Camera, kind = ButtonKind.Outline)
            }
        }
    }
    PkCard(padding = PaddingValues(18.dp), spacing = 12.dp) {
        val steps = listOf(
            Triple("1", "Choose", if (input.multiple) "One file or many" else "Pick a file"),
            Triple("2", "Adjust", "Pick the options you want"),
            Triple("3", "Save", "Or share it straight away"),
        )
        steps.forEach { (n, title, body) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.size(32.dp).clip(CircleShape).background(colors.tint), contentAlignment = Alignment.Center) {
                    Text(n, style = Pk.type.bodyStrong, color = colors.tone)
                }
                Column {
                    Text(title, style = Pk.type.rowTitle, color = Pk.colors.ink)
                    Text(body, style = Pk.type.caption, color = Pk.colors.ink3)
                }
            }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(PkIcons.Info, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(18.dp))
        Text("Tip: share files from any app straight to Pocketkit.", style = Pk.type.caption, color = Pk.colors.ink3)
    }
}

@Composable
private fun FileRow(file: LocalFile, onRemove: () -> Unit, onReplace: (() -> Unit)?) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)).background(Pk.colors.surface2), contentAlignment = Alignment.Center) {
            Icon(if (file.mimeType.startsWith("image/")) PkIcons.Image else PkIcons.File, contentDescription = null, tint = Pk.colors.ink2, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(file.name, style = Pk.type.rowTitle.copy(fontWeight = FontWeight.Bold), color = Pk.colors.ink, maxLines = 1)
            Text(formatBytes(file.sizeBytes), style = Pk.type.caption, color = Pk.colors.ink3)
        }
        if (onReplace != null) PkIconButton(PkIcons.Refresh, "Replace ${file.name}", onReplace, tint = Pk.colors.ink2, size = 44.dp)
        PkIconButton(PkIcons.Close, "Remove ${file.name}", onRemove, tint = Pk.colors.ink2, size = 44.dp)
    }
}

@Composable
private fun OutputFileRow(file: LocalFile) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(PkIcons.File, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(18.dp))
        Text("${file.name} · ${formatBytes(file.sizeBytes)}", style = Pk.type.caption, color = Pk.colors.ink3)
    }
}

/** "This PDF can't be opened", "This video is too big", "This PDF needs a password". */
@Composable
private fun FileErrorState(error: ToolError, file: LocalFile?, colors: CategoryColors, onChooseAnother: () -> Unit) {
    if (file != null) {
        PkCard(padding = PaddingValues(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(file.name, style = Pk.type.rowTitle.copy(fontWeight = FontWeight.Bold), color = Pk.colors.ink)
                    Text(formatBytes(file.sizeBytes), style = Pk.type.caption, color = Pk.colors.ink3)
                }
                StatusPill(error.shortLabel(), if (error is ToolError.NeedsPassword) Pk.colors.warning else Pk.colors.danger)
            }
        }
    }
    val (title, body) = when (error) {
        is ToolError.Damaged -> "This file can't be opened" to "It looks damaged or only partly downloaded. Try getting a fresh copy, then open it again."
        is ToolError.TooLarge -> "This file is too big for this tool" to "This tool works with files up to ${formatBytes(error.limitBytes)} on this phone. Make it smaller first, then try again."
        is ToolError.NeedsPassword -> "This file needs a password" to "The password is used on this phone only and never stored."
        else -> error.message to null
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        Icon(PkIcons.Warning, contentDescription = null, tint = Pk.colors.danger, modifier = Modifier.size(32.dp))
        Text(title, style = Pk.type.sheetTitle, color = Pk.colors.ink)
        if (body != null) Text(body, style = Pk.type.body15, color = Pk.colors.ink2)
    }
    PkButton("Choose another file", onChooseAnother, Modifier.fillMaxWidth(), icon = PkIcons.Folder, kind = ButtonKind.Outline)
}

internal val ToolLayout.isFileLayout: Boolean get() = this == ToolLayout.Files || this == ToolLayout.Report
