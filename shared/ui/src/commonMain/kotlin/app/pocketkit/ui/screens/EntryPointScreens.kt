package app.pocketkit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import app.pocketkit.engine.ToolResult
import app.pocketkit.registry.ToolInfo
import app.pocketkit.storage.WidgetConfig
import app.pocketkit.ui.components.ButtonKind
import app.pocketkit.ui.components.CategoryIconTile
import app.pocketkit.ui.components.CheckSquare
import app.pocketkit.ui.components.Overline
import app.pocketkit.ui.components.PkButton
import app.pocketkit.ui.components.PkCard
import app.pocketkit.ui.components.PkIconButton
import app.pocketkit.ui.components.SwitchRow
import app.pocketkit.ui.components.ToolTopBar
import app.pocketkit.ui.components.warmShadow
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.data.PendingInput
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.theme.Pk
import app.pocketkit.ui.tool.OptionsCard
import app.pocketkit.ui.tool.ResultView
import app.pocketkit.ui.tool.RunStatus
import app.pocketkit.ui.tool.ToolViewModel
import app.pocketkit.ui.tool.ErrorBanner

/**
 * A text tool run on text selected in another app, shown as a sheet over that app.
 * Copy puts the result on the clipboard; Replace swaps the selection when the app allows it.
 */
@Composable
fun TextActionContent(
    graph: AppGraph,
    tool: ToolInfo,
    text: String,
    sourceApp: String?,
    canReplace: Boolean,
    onReplace: (String) -> Unit,
    onOpenInApp: () -> Unit,
    onDismiss: () -> Unit,
) {
    val inputId = remember { graph.park(PendingInput.Text(text)) }
    val vm = viewModel(key = "text-action:${tool.id}") { ToolViewModel(graph, tool, inputId) }
    val state by vm.state.collectAsState()
    val colors = Pk.category(tool.category)
    val words = remember(text) { text.trim().split(Regex("\\s+")).count { it.isNotEmpty() } }
    val shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)

    Box(Modifier.fillMaxSize().background(Pk.colors.scrim).clickable(onClick = onDismiss, indication = null, interactionSource = null), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier.fillMaxWidth().warmShadow(shape, 12.dp, Pk.colors.shadow).clip(shape).background(Pk.colors.surface)
                .clickable(onClick = {}, indication = null, interactionSource = null)
                .navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(width = 36.dp, height = 4.dp).clip(RoundedCornerShape(999.dp)).background(Pk.colors.line2))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CategoryIconTile(tool.category, size = 44.dp, radius = 14.dp)
                Column(Modifier.weight(1f)) {
                    Text(tool.name, style = Pk.type.sheetTitle, color = Pk.colors.ink)
                    Text(listOfNotNull(sourceApp?.let { "From $it" }, "$words word${if (words == 1) "" else "s"}").joinToString(" · "), style = Pk.type.caption, color = Pk.colors.ink3)
                }
                PkIconButton(PkIcons.ExternalLink, "Open in Pocketkit", onOpenInApp)
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OptionsCard(vm.spec.options, state.options, vm::setOption, colors, title = null)
                (state.status as? RunStatus.Failed)?.let { ErrorBanner(it.error, colors) }
                vm.currentResult?.let { ResultView(it, colors) }
            }
            val resultText = (vm.currentResult as? ToolResult.Text)?.value
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                PkButton("Copy", vm::copy, Modifier.weight(1f), icon = PkIcons.Copy, tone = colors.tone, onTone = colors.onTone, large = true)
                if (canReplace && !resultText.isNullOrEmpty()) {
                    PkButton("Replace", { onReplace(resultText) }, Modifier.weight(1f), icon = PkIcons.Refresh, kind = ButtonKind.Tonal, tone = colors.tone, tint = colors.tint, large = true)
                }
            }
        }
    }
}

/** Set up a home-screen widget: search bar on or off, and four tools. */
@Composable
fun WidgetConfigScreen(graph: AppGraph, initial: WidgetConfig?, onDone: (WidgetConfig) -> Unit, onCancel: () -> Unit) {
    val store by graph.state.collectAsState()
    val defaults = (store.favourites + graph.directory.popular(8).map { it.id }).distinct().mapNotNull { graph.directory[it] }.take(4).map { it.id }
    val chosen = remember { mutableStateListOf(*(initial?.toolIds ?: defaults).toTypedArray()) }
    var showSearch by remember { mutableStateOf(initial?.showSearch ?: true) }
    val candidates = (store.favourites.mapNotNull { graph.directory[it] } + graph.directory.available).distinctBy { it.id }

    Column(Modifier.fillMaxSize().background(Pk.colors.paper)) {
        ToolTopBar("Set up widget", null, onCancel)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            WidgetPreview(graph, chosen.mapNotNull { graph.directory[it] }, showSearch)
            PkCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp), spacing = 0.dp) {
                SwitchRow("Show search bar", null, showSearch, { showSearch = it })
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Overline("Tools", Modifier.weight(1f))
                Text("${chosen.size} of 4 chosen", style = Pk.type.caption, color = Pk.colors.ink3)
            }
            Column {
                candidates.forEach { tool ->
                    val checked = tool.id in chosen
                    val enabled = checked || chosen.size < 4
                    Row(
                        Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).clip(RoundedCornerShape(12.dp))
                            .clickable(enabled = enabled, role = Role.Checkbox) { if (checked) chosen.remove(tool.id) else chosen.add(tool.id) }.padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        CheckSquare(checked)
                        CategoryIconTile(tool.category, size = 36.dp, radius = 12.dp, iconSize = 18.dp)
                        Text(tool.name, style = Pk.type.rowTitle, color = if (enabled) Pk.colors.ink else Pk.colors.ink3, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
        Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 14.dp)) {
            PkButton("Add widget", { onDone(WidgetConfig(chosen.toList(), showSearch)) }, Modifier.fillMaxWidth(), icon = PkIcons.Widgets, large = true, enabled = chosen.isNotEmpty() || showSearch)
        }
    }
}

@Composable
private fun WidgetPreview(graph: AppGraph, tools: List<ToolInfo>, showSearch: Boolean) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Pk.colors.surface2).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (showSearch) {
            Row(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(999.dp)).background(Pk.colors.surface).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(PkIcons.Search, contentDescription = null, tint = Pk.colors.ink, modifier = Modifier.size(20.dp))
                Text("Search ${graph.directory.totalCount} tools", style = Pk.type.body15, color = Pk.colors.ink3)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            tools.forEach { tool ->
                val colors = Pk.category(tool.category)
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(colors.tint).padding(vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CategoryIconTile(tool.category, size = 36.dp, radius = 12.dp, iconSize = 18.dp, solid = true)
                    Text(widgetLabel(tool), style = Pk.type.small.copy(fontWeight = FontWeight.Bold, fontSize = 11.sp), color = Pk.colors.ink, maxLines = 1)
                }
            }
            repeat(4 - tools.size) { Box(Modifier.weight(1f)) }
        }
    }
}

/** One short word for widget and tile labels: "Compress", "Words", "Password". */
fun widgetLabel(tool: ToolInfo): String = when (tool.id) {
    "word-counter" -> "Words"
    "password-generator" -> "Password"
    "qr-generator" -> "QR code"
    "json-formatter" -> "JSON"
    "case-converter" -> "Case"
    "unit-converter" -> "Units"
    else -> tool.name.split(' ').let { words -> if (words.size <= 2) tool.name else words.take(2).joinToString(" ") }
}
