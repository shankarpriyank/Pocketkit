package app.pocketkit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import app.pocketkit.registry.ToolInfo
import app.pocketkit.ui.components.Banner
import app.pocketkit.ui.components.CategoryIconTile
import app.pocketkit.ui.components.Overline
import app.pocketkit.ui.components.PageHeader
import app.pocketkit.ui.components.PkCard
import app.pocketkit.ui.components.PkIconButton
import app.pocketkit.ui.components.PkLink
import app.pocketkit.ui.components.ToolRow
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.theme.Pk
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Favourites. In edit mode: remove, and drag to reorder; the top four go on the app icon. */
@Composable
fun FavouritesScreen(graph: AppGraph, onOpenTool: (ToolInfo) -> Unit, onBrowse: () -> Unit) {
    val store by graph.state.collectAsState()
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf<ToolInfo?>(null) }
    val tools = store.favourites.mapNotNull { graph.directory[it] }

    Column(Modifier.fillMaxSize().background(Pk.colors.paper)) {
        PageHeader("Favourites") {
            if (tools.isNotEmpty()) PkLink(if (editing) "Done" else "Edit", { editing = !editing }, color = Pk.colors.accent, modifier = Modifier.padding(end = 12.dp))
        }
        if (tools.isEmpty()) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Banner(PkIcons.Star, "No favourites yet", "Tap the star next to any tool. Your favourites show on Home and when you long-press the Pocketkit icon.", Pk.colors.accentTint, Pk.colors.accent)
                PkLink("Browse tools", onBrowse, color = Pk.colors.accent, icon = PkIcons.Grid)
            }
        } else if (editing) {
            ReorderList(
                tools = tools,
                onReorder = { ids -> scope.launch { graph.store.setFavourites(ids) } },
                onRemove = { id -> scope.launch { graph.store.toggleFavourite(id) } },
            )
        } else {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
                tools.forEach { tool ->
                    ToolRow(tool, tool.description, true, { onOpenTool(tool) }, { scope.launch { graph.store.toggleFavourite(tool.id) } }, { details = tool })
                }
            }
        }
    }
    LaunchedEffect(tools.take(4).map { it.id }) { graph.platform.updateLauncherShortcuts(tools.take(4)) }
    details?.let { tool -> ToolDetailsSheet(graph, tool, onDismiss = { details = null }, onOpen = { details = null; onOpenTool(tool) }) }
}

@Composable
private fun ReorderList(tools: List<ToolInfo>, onReorder: (List<String>) -> Unit, onRemove: (String) -> Unit) {
    val order = remember(tools.map { it.id }.toSet()) { mutableStateListOf(*tools.toTypedArray()) }
    var dragging by remember { mutableStateOf<String?>(null) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val rowHeightPx = with(LocalDensity.current) { 68.dp.toPx() }

    fun move(from: Int, to: Int) {
        if (from == to || to !in order.indices) return
        order.add(to, order.removeAt(from))
        onReorder(order.map { it.id })
    }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Banner(PkIcons.Phone, "The top four also appear when you long-press the app icon.", "Drag to reorder.", Pk.colors.accentTint, Pk.colors.accent)
        order.forEachIndexed { index, tool ->
            if (index == 0) Overline("On your app icon")
            if (index == 4) Overline("More favourites", Modifier.padding(top = 8.dp))
            val isDragging = dragging == tool.id
            Row(
                Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp)
                    .offset { IntOffset(0, if (isDragging) dragOffset.roundToInt() else 0) }
                    .graphicsLayer { if (isDragging) { scaleX = 1.02f; scaleY = 1.02f } }
                    .then(if (isDragging) Modifier.shadow(8.dp, RoundedCornerShape(16.dp)) else Modifier)
                    .clip(RoundedCornerShape(16.dp)).background(if (isDragging) Pk.colors.surface else Pk.colors.paper)
                    .semantics {
                        customActions = listOf(
                            CustomAccessibilityAction("Move up") { move(index, index - 1); true },
                            CustomAccessibilityAction("Move down") { move(index, index + 1); true },
                        )
                    },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PkIconButton(PkIcons.Minus, "Remove ${tool.name}", { onRemove(tool.id) }, tint = Pk.colors.danger, size = 44.dp)
                if (index < 4) {
                    Box(Modifier.size(24.dp).clip(CircleShape).background(Pk.colors.accentTint), contentAlignment = Alignment.Center) {
                        Text("${index + 1}", style = Pk.type.small.copy(fontWeight = FontWeight.Bold), color = Pk.colors.accent)
                    }
                }
                CategoryIconTile(tool.category, size = 40.dp, radius = 13.dp, iconSize = 20.dp)
                Column(Modifier.weight(1f)) {
                    Text(tool.name, style = Pk.type.rowTitle, color = Pk.colors.ink, maxLines = 1)
                    Text(tool.category.label, style = Pk.type.caption, color = Pk.colors.ink3)
                }
                Box(
                    Modifier.size(44.dp).pointerInput(tool.id) {
                        detectVerticalDragGestures(
                            onDragStart = { dragging = tool.id; dragOffset = 0f },
                            onDragEnd = { dragging = null; dragOffset = 0f },
                            onDragCancel = { dragging = null; dragOffset = 0f },
                            onVerticalDrag = { change, amount ->
                                change.consume()
                                dragOffset += amount
                                val current = order.indexOfFirst { it.id == tool.id }
                                val steps = (dragOffset / rowHeightPx).toInt()
                                if (steps != 0) {
                                    val target = (current + steps).coerceIn(0, order.lastIndex)
                                    if (target != current) {
                                        move(current, target)
                                        dragOffset -= (target - current) * rowHeightPx
                                    }
                                }
                            },
                        )
                    }.semantics { },
                    contentAlignment = Alignment.Center,
                ) { Icon(PkIcons.Grip, contentDescription = "Reorder ${tool.name}", tint = Pk.colors.ink3, modifier = Modifier.size(22.dp)) }
            }
        }
    }
}
