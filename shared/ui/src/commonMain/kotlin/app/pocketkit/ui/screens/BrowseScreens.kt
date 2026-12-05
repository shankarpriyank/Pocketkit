package app.pocketkit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.pocketkit.registry.Category
import app.pocketkit.registry.ToolInfo
import app.pocketkit.ui.components.CategoryIconTile
import app.pocketkit.ui.components.PageHeader
import app.pocketkit.ui.components.PkChip
import app.pocketkit.ui.components.PkIconButton
import app.pocketkit.ui.components.ToolRow
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.theme.Pk
import kotlinx.coroutines.launch

/** Browse: every category with a count, most useful first. */
@Composable
fun BrowseScreen(graph: AppGraph, onCategory: (Category) -> Unit, onSearch: () -> Unit) {
    val directory = graph.directory
    Column(Modifier.fillMaxSize().background(Pk.colors.paper)) {
        PageHeader("Browse") { PkIconButton(PkIcons.Search, "Search", onSearch) }
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp)) {
            item {
                val n = directory.categories.size
                Text("$n categor${if (n == 1) "y" else "ies"} · ${toolCount(directory.totalCount)}", style = Pk.type.caption, color = Pk.colors.ink3, modifier = Modifier.padding(bottom = 8.dp))
            }
            items(directory.categories) { category ->
                Row(
                    Modifier.fillMaxWidth().defaultMinSize(minHeight = 72.dp).clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.Button) { onCategory(category) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CategoryIconTile(category, size = 48.dp, radius = 16.dp, iconSize = 24.dp)
                    Column(Modifier.weight(1f)) {
                        Text(category.label, style = Pk.type.rowTitle, color = Pk.colors.ink)
                        Text(category.blurb, style = Pk.type.caption, color = Pk.colors.ink3, maxLines = 1)
                    }
                    Text(directory.count(category).toString(), style = Pk.type.chip, color = Pk.colors.ink3)
                    Icon(PkIcons.ChevronRight, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

/** One category: header, sub-group chips, tools most-used first. */
@Composable
fun CategoryScreen(graph: AppGraph, category: Category, onBack: () -> Unit, onOpenTool: (ToolInfo) -> Unit, onSearch: () -> Unit) {
    val store by graph.state.collectAsState()
    val scope = rememberCoroutineScope()
    val colors = Pk.category(category)
    val tools = graph.directory.inCategory(category)
    val groups = graph.directory.groups(category)
    var group by rememberSaveable(category) { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf<ToolInfo?>(null) }
    val shown = tools.filter { group == null || it.group == group }

    Column(Modifier.fillMaxSize().background(Pk.colors.paper)) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            PkIconButton(PkIcons.ArrowLeft, "Back", onBack)
            Row(Modifier.weight(1f)) {}
            PkIconButton(PkIcons.Search, "Search in ${category.label}", onSearch)
        }
        LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 24.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                    CategoryIconTile(category, size = 64.dp, radius = 20.dp, iconSize = 30.dp)
                    Column {
                        Text(category.label, style = Pk.type.displayLarge, color = Pk.colors.ink)
                        Text("${toolCount(tools.size)} · ${category.tagline}", style = Pk.type.caption, color = Pk.colors.ink3)
                    }
                }
            }
            if (groups.size > 1) item {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PkChip("All", group == null, { group = null }, count = tools.size)
                    groups.forEach { (g, n) ->
                        PkChip(g, group == g, { group = if (group == g) null else g }, count = n, selectedBg = colors.tint, selectedFg = colors.tone)
                    }
                }
            }
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                    Icon(PkIcons.Sparkle, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(16.dp))
                    Text("Most used first", style = Pk.type.caption, color = Pk.colors.ink3)
                }
            }
            items(shown, key = { it.id }) { tool ->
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
    details?.let { tool -> ToolDetailsSheet(graph, tool, onDismiss = { details = null }, onOpen = { details = null; onOpenTool(tool) }) }
}
