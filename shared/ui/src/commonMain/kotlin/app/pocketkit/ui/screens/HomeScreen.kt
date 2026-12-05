package app.pocketkit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.pocketkit.registry.Category
import app.pocketkit.registry.ToolInfo
import app.pocketkit.ui.components.CategoryIconTile
import app.pocketkit.ui.components.FavouriteTile
import app.pocketkit.ui.components.PkCard
import app.pocketkit.ui.components.PkIconButton
import app.pocketkit.ui.components.SearchPill
import app.pocketkit.ui.components.SectionHeader
import app.pocketkit.ui.components.ToolRow
import app.pocketkit.ui.components.warmShadow
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.theme.Pk
import app.pocketkit.ui.util.relativeTime
import kotlinx.coroutines.launch

/** Home: search, favourites, recent tools and categories. Built for quick, one-handed use. */
@Composable
fun HomeScreen(
    graph: AppGraph,
    onSearch: () -> Unit,
    onOpenTool: (ToolInfo) -> Unit,
    onCategory: (Category) -> Unit,
    onBrowse: () -> Unit,
    onFavourites: () -> Unit,
    onRecent: () -> Unit,
    onSettings: () -> Unit,
) {
    val store by graph.state.collectAsState()
    val directory = graph.directory
    val scope = rememberCoroutineScope()
    var details by remember { mutableStateOf<ToolInfo?>(null) }
    val favourites = store.favourites.mapNotNull { directory[it] }
    val recent = store.recentTools.mapNotNull { r -> directory[r.toolId]?.let { it to r.usedAt } }.take(3)

    Column(Modifier.fillMaxSize().background(Pk.colors.paper)) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val logoShape = RoundedCornerShape(11.dp)
            Box(
                Modifier.size(36.dp).warmShadow(logoShape, 4.dp, Pk.colors.shadow).clip(logoShape).background(Pk.colors.accent),
                contentAlignment = Alignment.Center,
            ) { Icon(PkIcons.Logo, contentDescription = null, tint = Pk.colors.onAccent, modifier = Modifier.size(20.dp)) }
            Text("Pocketkit", style = Pk.type.brand, color = Pk.colors.ink, modifier = Modifier.weight(1f))
            PkIconButton(PkIcons.Settings, "Settings", onSettings)
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SearchPill("Search ${directory.totalCount} tools", onSearch)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 4.dp)) {
                    Icon(PkIcons.Lock, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(16.dp))
                    Text("Offline. Your files never leave this phone.", style = Pk.type.caption, color = Pk.colors.ink3)
                }
            }

            if (favourites.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader("Favourites", "Edit", onFavourites)
                    favourites.take(4).chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            pair.forEach { FavouriteTile(it, { onOpenTool(it) }, Modifier.weight(1f)) }
                            if (pair.size == 1) Box(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader("Favourites")
                    PkCard(padding = PaddingValues(18.dp), spacing = 6.dp, background = Pk.colors.surface) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Box(Modifier.size(44.dp).clip(RoundedCornerShape(15.dp)).background(Pk.colors.accentTint), contentAlignment = Alignment.Center) {
                                Icon(PkIcons.Star, contentDescription = null, tint = Pk.colors.accent, modifier = Modifier.size(22.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text("Star the tools you use most", style = Pk.type.rowTitle, color = Pk.colors.ink)
                                Text("They show up here, and when you long-press the Pocketkit icon.", style = Pk.type.caption, color = Pk.colors.ink3)
                            }
                        }
                    }
                }
            }

            if (recent.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionHeader("Recent", "See all", onRecent)
                    recent.forEach { (tool, usedAt) ->
                        ToolRow(
                            tool = tool,
                            subtitle = "Used ${relativeTime(usedAt)}",
                            isFavourite = tool.id in store.favourites,
                            onOpen = { onOpenTool(tool) },
                            onToggleFavourite = { scope.launch { graph.store.toggleFavourite(tool.id) } },
                            onLongPress = { details = tool },
                        )
                    }
                }
            } else if (favourites.isEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionHeader("Popular to start with")
                    directory.popular(4).forEach { tool ->
                        ToolRow(
                            tool = tool,
                            isFavourite = tool.id in store.favourites,
                            onOpen = { onOpenTool(tool) },
                            onToggleFavourite = { scope.launch { graph.store.toggleFavourite(tool.id) } },
                            onLongPress = { details = tool },
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                SectionHeader("Categories", "All", onBrowse)
                directory.categories.take(6).chunked(3).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { category ->
                            CategoryTile(category, directory.count(category), { onCategory(category) }, Modifier.weight(1f))
                        }
                        repeat(3 - row.size) { Box(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
    details?.let { tool -> ToolDetailsSheet(graph, tool, onDismiss = { details = null }, onOpen = { details = null; onOpenTool(tool) }) }
}

@Composable
fun CategoryTile(category: Category, count: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier.clip(shape).background(Pk.colors.surface).border(1.dp, Pk.colors.line, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CategoryIconTile(category, size = 36.dp, radius = 12.dp, iconSize = 18.dp)
        Column {
            Text(category.label, style = Pk.type.chip.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = Pk.colors.ink, maxLines = 1)
            Text(toolCount(count), style = Pk.type.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Normal), color = Pk.colors.ink3)
        }
    }
}

fun toolCount(n: Int): String = if (n == 1) "1 tool" else "$n tools"
