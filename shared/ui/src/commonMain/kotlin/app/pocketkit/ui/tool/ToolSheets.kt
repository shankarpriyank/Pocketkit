package app.pocketkit.ui.tool

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.pocketkit.files.SaveTarget
import app.pocketkit.files.formatBytes
import app.pocketkit.registry.ToolInfo
import app.pocketkit.storage.SaveFolder
import kotlinx.coroutines.launch
import app.pocketkit.ui.components.ButtonKind
import app.pocketkit.ui.components.CheckSquare
import app.pocketkit.ui.components.PkButton
import app.pocketkit.ui.components.PkDialog
import app.pocketkit.ui.components.PkSheet
import app.pocketkit.ui.components.PkTextField
import app.pocketkit.ui.components.RadioDot
import app.pocketkit.ui.components.SheetActionRow
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.platform.rememberFolderPicker
import app.pocketkit.ui.theme.CategoryColors
import app.pocketkit.ui.theme.Pk

/** Save: file name, where to save, and "Don't ask again". */
@Composable
fun SaveSheet(vm: ToolViewModel, graph: AppGraph, colors: CategoryColors, onDismiss: () -> Unit) {
    val store by graph.state.collectAsState()
    var fileName by remember { mutableStateOf("") }
    var extension by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        val name = vm.suggestedFileName()
        val dot = name.lastIndexOf('.')
        fileName = if (dot > 0) name.substring(0, dot) else name
        extension = if (dot > 0) name.substring(dot) else ""
    }
    val kind = vm.outputKind()
    val remembered = store.settings.saveFolders[kind.toSaveKind()]
    var chosen by remember { mutableStateOf<SaveTarget.Folder?>(null) }
    var useDefault by remember { mutableStateOf(true) }
    var dontAsk by remember { mutableStateOf(false) }
    val folderPicker = rememberFolderPicker { uri, label ->
        chosen = SaveTarget.Folder(uri, label)
        useDefault = false
    }
    val defaultLabel = remembered?.label ?: kind.defaultLabel
    val title = when (kind) {
        app.pocketkit.files.FileKind.Images -> "Save image"
        app.pocketkit.files.FileKind.Media -> "Save video"
        else -> "Save file"
    }

    PkSheet(onDismiss = onDismiss) {
        Text(title, style = Pk.type.sheetTitle, color = Pk.colors.ink)
        PkTextField(fileName, { fileName = it }, label = "File name", suffix = extension.ifEmpty { null })
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Save to", style = Pk.type.label, color = Pk.colors.ink)
            FolderChoice(
                title = defaultLabel,
                subtitle = if (remembered != null) "The folder you picked for these" else "Your default for ${kindNoun(kind)}",
                selected = useDefault,
                onClick = { useDefault = true },
            )
            FolderChoice(
                title = chosen?.label ?: "Choose a folder…",
                subtitle = if (chosen != null) "Remembered for next time" else "Pick any folder once, it's remembered",
                selected = !useDefault,
                onClick = { if (chosen == null) folderPicker.launch() else useDefault = false },
                trailingIcon = PkIcons.Folder,
            )
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(role = Role.Checkbox) { dontAsk = !dontAsk }.padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CheckSquare(dontAsk)
            Text("Don't ask again. Save here every time.", style = Pk.type.body15, color = Pk.colors.ink2)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            PkButton("Cancel", onDismiss, Modifier.weight(1f), kind = ButtonKind.Outline)
            PkButton(
                "Save",
                {
                    val target = if (useDefault) null else chosen
                    if (target != null) {
                        val saveKind = kind.toSaveKind()
                        graph.scope.launch {
                            graph.store.updateSettings { it.copy(saveFolders = it.saveFolders + (saveKind to SaveFolder(target.uri, target.label))) }
                        }
                    }
                    if (dontAsk) vm.setAskWhereToSave(false)
                    vm.save(fileName.trim().ifEmpty { "pocketkit" } + extension, target)
                    onDismiss()
                },
                Modifier.weight(1f),
                icon = PkIcons.Download,
                tone = colors.tone,
                onTone = colors.onTone,
            )
        }
    }
}

private fun kindNoun(kind: app.pocketkit.files.FileKind) = when (kind) {
    app.pocketkit.files.FileKind.Images -> "photos"
    app.pocketkit.files.FileKind.Documents -> "documents"
    app.pocketkit.files.FileKind.Media -> "video and audio"
    app.pocketkit.files.FileKind.Other -> "everything else"
}

@Composable
private fun FolderChoice(title: String, subtitle: String, selected: Boolean, onClick: () -> Unit, trailingIcon: androidx.compose.ui.graphics.vector.ImageVector? = null) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp).clip(shape)
            .border(if (selected) 2.dp else 1.dp, if (selected) Pk.colors.accent else Pk.colors.line, shape)
            .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        RadioDot(selected)
        Column(Modifier.weight(1f)) {
            Text(title, style = Pk.type.rowTitle, color = Pk.colors.ink)
            Text(subtitle, style = Pk.type.caption, color = Pk.colors.ink3)
        }
        if (trailingIcon != null) Icon(trailingIcon, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(20.dp))
    }
}

/** Not enough space to save: free Pocketkit's temporary files or save somewhere else. */
@Composable
fun SaveProblemSheet(problem: SaveProblem, colors: CategoryColors, onClear: () -> Unit, onElsewhere: () -> Unit, onDismiss: () -> Unit) {
    PkSheet(onDismiss = onDismiss) {
        when (problem) {
            is SaveProblem.StorageFull -> {
                Text("Not enough space to save", style = Pk.type.sheetTitle, color = Pk.colors.ink)
                Text("This file needs ${formatBytes(problem.neededBytes)}. Your phone has ${formatBytes(problem.freeBytes)} free.", style = Pk.type.body15, color = Pk.colors.ink2)
                if (problem.cacheBytes > 0) {
                    SheetActionRow(PkIcons.Trash, "Clear Pocketkit's temporary files (${formatBytes(problem.cacheBytes)})", null, onClear)
                }
                SheetActionRow(PkIcons.Folder, "Save to another place", null, onElsewhere)
            }
            is SaveProblem.Other -> {
                Text("Couldn't save", style = Pk.type.sheetTitle, color = Pk.colors.ink)
                Text(problem.message, style = Pk.type.body15, color = Pk.colors.ink2)
                SheetActionRow(PkIcons.Folder, "Save to another place", null, onElsewhere)
            }
        }
        PkButton("Cancel", onDismiss, Modifier.fillMaxWidth(), kind = ButtonKind.Outline)
    }
}

/** "Stop making this GIF?" */
@Composable
fun CancelJobDialog(tool: ToolInfo, onStop: () -> Unit, onKeep: () -> Unit) {
    PkDialog(
        title = "Stop ${tool.name}?",
        body = "The progress so far will be lost. Nothing has been saved yet.",
        onDismiss = onKeep,
        dismiss = { PkButton("Keep going", onKeep, kind = ButtonKind.Text) },
        confirm = { PkButton("Stop", onStop, kind = ButtonKind.Danger) },
    )
}

/** Asked once, before the first long job: allow a progress notification. */
@Composable
fun NotifyAskSheet(colors: CategoryColors, onAllow: () -> Unit, onNotNow: () -> Unit) {
    PkSheet(onDismiss = onNotNow) {
        Box(Modifier.size(56.dp).clip(CircleShape).background(colors.tint), contentAlignment = Alignment.Center) {
            Icon(PkIcons.Bell, contentDescription = null, tint = colors.tone, modifier = Modifier.size(28.dp))
        }
        Text("Know when it's done", style = Pk.type.sheetTitle, color = Pk.colors.ink)
        Text(
            "This can take a while. It keeps going if you leave Pocketkit, and a notification shows the progress and tells you when it's ready.",
            style = Pk.type.body15, color = Pk.colors.ink2,
        )
        PkButton("Allow notifications", onAllow, Modifier.fillMaxWidth(), tone = colors.tone, onTone = colors.onTone)
        PkButton("Not now", onNotNow, Modifier.fillMaxWidth(), kind = ButtonKind.Text, tone = Pk.colors.accent)
        Text("Asked once. You can change it later in Settings.", style = Pk.type.caption, color = Pk.colors.ink3, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}
