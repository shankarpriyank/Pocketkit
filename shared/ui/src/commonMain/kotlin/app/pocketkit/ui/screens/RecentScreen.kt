package app.pocketkit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import app.pocketkit.files.formatBytes
import app.pocketkit.registry.ToolInfo
import app.pocketkit.storage.SavedFile
import app.pocketkit.ui.components.Banner
import app.pocketkit.ui.components.ButtonKind
import app.pocketkit.ui.components.Overline
import app.pocketkit.ui.components.PageHeader
import app.pocketkit.ui.components.PkButton
import app.pocketkit.ui.components.PkIconButton
import app.pocketkit.ui.components.SegmentedControl
import app.pocketkit.ui.components.SheetActionRow
import app.pocketkit.ui.components.ToolRow
import app.pocketkit.ui.components.PkSheet
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.theme.Pk
import app.pocketkit.ui.util.clockTime
import app.pocketkit.ui.util.dayHeading
import app.pocketkit.ui.util.epochDayOf
import app.pocketkit.ui.util.relativeTime
import kotlinx.coroutines.launch

/** Recent tools, and the names and sizes of files you saved (never the files themselves). */
@Composable
fun RecentScreen(graph: AppGraph, onOpenTool: (ToolInfo) -> Unit) {
    val store by graph.state.collectAsState()
    val scope = rememberCoroutineScope()
    var savedTab by rememberSaveable { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf<ToolInfo?>(null) }

    Column(Modifier.fillMaxSize().background(Pk.colors.paper)) {
        PageHeader("Recent") { PkIconButton(PkIcons.MoreVertical, "More options", { menu = true }) }
        Box(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
            SegmentedControl(listOf(false to "Tools", true to "Saved files"), savedTab, { savedTab = it }, Pk.colors.accent)
        }
        if (!savedTab) {
            val recent = store.recentTools.mapNotNull { r -> graph.directory[r.toolId]?.let { it to r.usedAt } }
            if (recent.isEmpty()) {
                EmptyRecent("Tools you open show up here.")
            } else {
                LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp)) {
                    items(recent, key = { it.first.id }) { (tool, usedAt) ->
                        ToolRow(tool, "Used ${relativeTime(usedAt)}", tool.id in store.favourites, { onOpenTool(tool) }, { scope.launch { graph.store.toggleFavourite(tool.id) } }, { details = tool })
                    }
                }
            }
        } else {
            val files = store.savedFiles
            if (files.isEmpty()) {
                EmptyRecent("Files you save show up here, with the tool that made them.")
            } else {
                val groups = files.groupBy { epochDayOf(it.savedAt) }
                LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    groups.forEach { (_, dayFiles) ->
                        item { Overline(dayHeading(dayFiles.first().savedAt), Modifier.padding(top = 12.dp, bottom = 4.dp)) }
                        items(dayFiles) { file -> SavedFileRow(graph, file, onUseAgain = { graph.directory[file.toolId]?.let(onOpenTool) }) }
                    }
                    item {
                        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(PkIcons.Lock, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(16.dp))
                            Text("Only names and sizes are kept here. The files themselves live where you saved them.", style = Pk.type.caption, color = Pk.colors.ink3)
                        }
                    }
                }
            }
        }
    }
    if (menu) {
        PkSheet(onDismiss = { menu = false }) {
            Text("Recent", style = Pk.type.sheetTitle, color = Pk.colors.ink)
            SheetActionRow(PkIcons.Trash, "Clear recent tools", null, { scope.launch { graph.store.clearRecentTools() }; menu = false })
            SheetActionRow(PkIcons.Trash, "Clear saved files list", "The files themselves stay where you saved them", { scope.launch { graph.store.clearSavedFiles() }; menu = false })
        }
    }
    details?.let { tool -> ToolDetailsSheet(graph, tool, onDismiss = { details = null }, onOpen = { details = null; onOpenTool(tool) }) }
}

@Composable
private fun EmptyRecent(text: String) {
    Box(Modifier.padding(20.dp)) {
        Banner(PkIcons.Clock, "Nothing here yet", text, Pk.colors.surface2, Pk.colors.ink2)
    }
}

@Composable
private fun SavedFileRow(graph: AppGraph, file: SavedFile, onUseAgain: () -> Unit) {
    val tool = graph.directory[file.toolId]
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp).clip(RoundedCornerShape(16.dp)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(tool?.let { Pk.category(it.category).tint } ?: Pk.colors.surface2), contentAlignment = Alignment.Center) {
            Icon(PkIcons.File, contentDescription = null, tint = tool?.let { Pk.category(it.category).tone } ?: Pk.colors.ink2, modifier = Modifier.size(22.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(file.name, style = Pk.type.rowTitle, color = Pk.colors.ink, maxLines = 1)
            Text(listOfNotNull(formatBytes(file.sizeBytes), tool?.name, clockTime(file.savedAt)).joinToString(" · "), style = Pk.type.caption, color = Pk.colors.ink3, maxLines = 1)
        }
        if (tool != null) PkButton("Use again", onUseAgain, kind = ButtonKind.Text, tone = Pk.category(tool.category).tone)
    }
}
