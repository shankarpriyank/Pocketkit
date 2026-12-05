package app.pocketkit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.pocketkit.registry.Category
import app.pocketkit.registry.ToolInfo
import app.pocketkit.ui.components.Overline
import app.pocketkit.ui.components.PkChip
import app.pocketkit.ui.components.PkIconButton
import app.pocketkit.ui.components.SearchField
import app.pocketkit.ui.components.SmallButton
import app.pocketkit.ui.components.ToolRow
import app.pocketkit.ui.components.highlighted
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.icons.icon
import app.pocketkit.ui.theme.Pk
import kotlinx.coroutines.launch

/** "Search by what you want to do": phrases that land on the right tool, when that tool is available. */
private val intentExamples = listOf(
    "shrink a photo" to "image-compressor",
    "remove location from photo" to "remove-metadata",
    "join two PDFs" to "pdf-merge",
    "make a strong password" to "password-generator",
    "tidy up some JSON" to "json-formatter",
    "count the words" to "word-counter",
    "turn a link into a QR code" to "qr-generator",
    "convert km to miles" to "length-converter",
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(
    graph: AppGraph,
    initialQuery: String,
    onBack: () -> Unit,
    onOpenTool: (ToolInfo) -> Unit,
    onCategory: (Category) -> Unit,
    onBrowse: () -> Unit,
) {
    val store by graph.state.collectAsState()
    val directory = graph.directory
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    var filter by rememberSaveable { mutableStateOf<String?>(null) }
    var details by remember { mutableStateOf<ToolInfo?>(null) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val hits = remember(query) { directory.search(query) }
    val categoriesInHits = hits.flatMap { listOf(it.tool.category) }.groupingBy { it }.eachCount()
    val shown = hits.filter { filter == null || it.tool.category.id == filter }

    fun remember(q: String) = scope.launch { graph.store.addRecentSearch(q) }
    fun open(tool: ToolInfo) {
        if (query.isNotBlank()) remember(query)
        onOpenTool(tool)
    }

    Column(Modifier.fillMaxSize().background(Pk.colors.paper).imePadding()) {
        Row(
            Modifier.fillMaxWidth().statusBarsPadding().height(72.dp).padding(start = 8.dp, end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            PkIconButton(PkIcons.ArrowLeft, "Back", onBack)
            SearchField(
                value = query,
                onValueChange = { query = it; filter = null },
                placeholder = "Search ${directory.totalCount} tools",
                onSubmit = { if (query.isNotBlank()) remember(query); focusManager.clearFocus() },
                onClear = { query = ""; filter = null },
                focusRequester = focus,
                modifier = Modifier.weight(1f),
            )
        }

        if (query.isBlank()) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(24.dp)) {
                if (store.recentSearches.isNotEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Overline("Recent searches", Modifier.weight(1f))
                            Text("Clear", style = Pk.type.link, color = Pk.colors.accent, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button) { scope.launch { graph.store.clearRecentSearches() } }.padding(8.dp))
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            store.recentSearches.forEach { q -> SmallButton(q, PkIcons.Clock, { query = q }) }
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Overline("Jump to a category")
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            directory.categories.forEach { c -> SmallButton(c.label, c.icon, { onCategory(c) }) }
                        }
                    }
                }
                val examples = intentExamples.mapNotNull { (phrase, id) -> directory[id]?.let { phrase to it } }.take(4)
                if (examples.isNotEmpty()) item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Overline("Search by what you want to do")
                        examples.forEach { (phrase, tool) ->
                            Row(
                                Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).clip(RoundedCornerShape(12.dp))
                                    .clickable(role = Role.Button) { query = phrase }.padding(horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(PkIcons.Search, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(18.dp))
                                Text("“$phrase”", style = Pk.type.body15, color = Pk.colors.ink, modifier = Modifier.weight(1f))
                                Text(tool.name, style = Pk.type.caption, color = Pk.colors.ink3)
                            }
                        }
                    }
                }
            }
        } else if (hits.isEmpty()) {
            NoResults(query, directory.closest(query), store.favourites, onOpen = ::open, onToggle = { t -> scope.launch { graph.store.toggleFavourite(t.id) } }, onBrowse = onBrowse, onLong = { details = it })
        } else {
            if (categoriesInHits.size > 1) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PkChip("All", filter == null, { filter = null }, count = hits.size)
                    categoriesInHits.entries.sortedByDescending { it.value }.forEach { (c, n) ->
                        val colors = Pk.category(c)
                        PkChip(c.label, filter == c.id, { filter = if (filter == c.id) null else c.id }, count = n, selectedBg = colors.tint, selectedFg = colors.tone)
                    }
                }
            }
            LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp)) {
                item { Text(toolCount(shown.size), style = Pk.type.caption, color = Pk.colors.ink3, modifier = Modifier.padding(vertical = 6.dp)) }
                items(shown, key = { it.tool.id }) { hit ->
                    val tool = hit.tool
                    val tone = Pk.category(tool.category).tone
                    ToolRow(
                        tool = tool,
                        title = highlighted(tool.name, hit.matchedTokens, tone),
                        subtitle = hit.viaKeyword?.let { "${tool.category.label} · matches “$it”" } ?: "${tool.category.label} · ${tool.description}",
                        isFavourite = tool.id in store.favourites,
                        onOpen = { open(tool) },
                        onToggleFavourite = { scope.launch { graph.store.toggleFavourite(tool.id) } },
                        onLongPress = { details = tool },
                    )
                }
            }
        }
    }
    details?.let { tool -> ToolDetailsSheet(graph, tool, onDismiss = { details = null }, onOpen = { details = null; open(tool) }) }
}

@Composable
private fun NoResults(
    query: String,
    closest: List<ToolInfo>,
    favourites: List<String>,
    onOpen: (ToolInfo) -> Unit,
    onToggle: (ToolInfo) -> Unit,
    onBrowse: () -> Unit,
    onLong: (ToolInfo) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("No tool called “$query”", style = Pk.type.sheetTitle, color = Pk.colors.ink)
            Text("Try a word for what you want to do, like count, format or convert.", style = Pk.type.body15, color = Pk.colors.ink2)
        }
        if (closest.isNotEmpty()) {
            Column {
                Overline("You might mean")
                closest.forEach { tool ->
                    ToolRow(tool, "Closest match · ${tool.description}", tool.id in favourites, { onOpen(tool) }, { onToggle(tool) }, { onLong(tool) })
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onBrowse).padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(PkIcons.Grid, contentDescription = null, tint = Pk.colors.accent, modifier = Modifier.size(22.dp))
            Text("Browse all categories", style = Pk.type.link.copy(fontSize = Pk.type.rowTitle.fontSize), color = Pk.colors.accent)
        }
        Box(Modifier.weight(1f))
    }
}
