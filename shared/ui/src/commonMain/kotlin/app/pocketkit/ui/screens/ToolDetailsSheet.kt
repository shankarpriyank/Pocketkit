package app.pocketkit.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.pocketkit.engine.InputSpec
import app.pocketkit.registry.ToolInfo
import app.pocketkit.ui.components.CardDivider
import app.pocketkit.ui.components.CategoryIconTile
import app.pocketkit.ui.components.Overline
import app.pocketkit.ui.components.PkButton
import app.pocketkit.ui.components.PkSheet
import app.pocketkit.ui.components.SheetActionRow
import app.pocketkit.ui.components.StatusPill
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.theme.Pk
import kotlinx.coroutines.launch

/** A tool's details: what it does, what it opens, and the ways to reach it faster. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolDetailsSheet(graph: AppGraph, tool: ToolInfo, onDismiss: () -> Unit, onOpen: (() -> Unit)?) {
    val store by graph.state.collectAsState()
    val scope = rememberCoroutineScope()
    val colors = Pk.category(tool.category)
    val isFavourite = tool.id in store.favourites
    val isTileTool = store.settings.tileToolId == tool.id
    val spec = graph.engineFor(tool)?.spec(tool.preset)
    val opens = opensLabels(tool, spec?.input)

    PkSheet(onDismiss = onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            CategoryIconTile(tool.category, size = 56.dp, radius = 16.dp, iconSize = 28.dp)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(tool.name, style = Pk.type.sheetTitle, color = Pk.colors.ink)
                Text("${tool.category.label} · works offline", style = Pk.type.caption, color = Pk.colors.ink3)
            }
        }
        Text(tool.description + ".", style = Pk.type.body15, color = Pk.colors.ink2)
        if (opens.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Overline("Opens")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    opens.forEach { StatusPill(it, Pk.colors.ink2) }
                }
            }
        }
        CardDivider()
        Column {
            SheetActionRow(
                if (isFavourite) PkIcons.StarFilled else PkIcons.Star,
                if (isFavourite) "Remove from favourites" else "Add to favourites",
                "Shows on Home and on the app icon",
                { scope.launch { graph.store.toggleFavourite(tool.id) } },
            )
            if (graph.platform.canPinShortcuts) {
                SheetActionRow(PkIcons.Widgets, "Add to home screen", "A shortcut icon for this tool", { graph.platform.pinShortcut(tool) })
            }
            SheetActionRow(
                PkIcons.ToggleTile,
                if (isTileTool) "Used for the Quick Settings tile" else "Use for the Quick Settings tile",
                "Open it from the notification shade",
                {
                    scope.launch { graph.store.updateSettings { it.copy(tileToolId = tool.id) } }
                    graph.platform.onTileToolChanged(tool)
                    if (graph.platform.canRequestTile) graph.platform.requestAddTile(tool)
                },
            )
            if (opens.isNotEmpty()) {
                SheetActionRow(PkIcons.Share, "Accepts shared files", "Appears when you share ${opens.first()} files to Pocketkit", {})
            }
        }
        if (onOpen != null) {
            PkButton("Open tool", onOpen, Modifier.fillMaxWidth(), tone = colors.tone, onTone = colors.onTone, large = true)
        }
    }
}

private val knownTypes = mapOf(
    "text/plain" to "Text", "text/markdown" to "MD", "text/csv" to "CSV", "text/tab-separated-values" to "TSV",
    "application/json" to "JSON", "application/xml" to "XML", "text/xml" to "XML", "application/yaml" to "YAML",
    "application/x-yaml" to "YAML", "application/sql" to "SQL", "text/html" to "HTML", "application/pdf" to "PDF",
)

/** Short labels of what a tool opens: JPG, PNG, PDF, CSV, JSON, Text... */
fun opensLabels(tool: ToolInfo, input: InputSpec?): List<String> {
    val fromSpec = when (input) {
        is InputSpec.Files -> input.accepts
        is InputSpec.Text -> input.acceptsFiles
        else -> emptyList()
    }.mapNotNull { a ->
        when {
            a in knownTypes -> knownTypes[a]
            a.startsWith(".") -> a.substring(1).uppercase()
            a == "image/*" -> "Images"
            a == "video/*" -> "Video"
            a == "audio/*" -> "Audio"
            a.contains("/") -> a.substringAfter('/').substringAfterLast('.').substringAfterLast('-').uppercase().takeIf { it.length <= 6 && it != "*" }
            else -> null
        }
    }
    val fromRegistry = tool.accepts.filter { it != "any" }.map {
        when (it) {
            "image" -> "Images"; "text" -> "Text"; "pdf" -> "PDF"; "video" -> "Video"; "audio" -> "Audio"
            else -> it.uppercase()
        }
    }
    return (fromSpec + fromRegistry).distinct().take(6)
}
