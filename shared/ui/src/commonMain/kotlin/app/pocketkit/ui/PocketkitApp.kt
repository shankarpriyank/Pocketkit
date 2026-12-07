package app.pocketkit.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.createSavedStateHandle
import app.pocketkit.ui.tool.ToolDraft
import app.pocketkit.ui.tool.ToolDrafts
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import app.pocketkit.registry.Category
import app.pocketkit.registry.ToolInfo
import app.pocketkit.storage.Theme
import app.pocketkit.ui.components.BottomNav
import app.pocketkit.ui.components.NavRail
import app.pocketkit.ui.components.Tab
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.data.OpenRequest
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.screens.AboutScreen
import app.pocketkit.ui.screens.BrowseScreen
import app.pocketkit.ui.screens.CategoryScreen
import app.pocketkit.ui.screens.FavouritesScreen
import app.pocketkit.ui.screens.HomeScreen
import app.pocketkit.ui.screens.OpenWithScreen
import app.pocketkit.ui.screens.RecentScreen
import app.pocketkit.ui.screens.SaveLocationsScreen
import app.pocketkit.ui.screens.SearchScreen
import app.pocketkit.ui.screens.SettingsScreen
import app.pocketkit.ui.screens.TileChooserScreen
import app.pocketkit.ui.screens.WelcomeScreen
import app.pocketkit.ui.theme.PkTheme
import app.pocketkit.ui.theme.Pk
import app.pocketkit.ui.theme.ThemeMode
import app.pocketkit.ui.tool.ToolScreen
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable object HomeRoute
@Serializable object BrowseRoute
@Serializable object FavouritesRoute
@Serializable object RecentRoute
@Serializable object SettingsRoute
@Serializable object SaveLocationsRoute
@Serializable object AboutRoute
@Serializable object TileChooserRoute
@Serializable object WelcomeRoute
@Serializable data class SearchRoute(val query: String = "")
@Serializable data class CategoryRoute(val id: String)
@Serializable data class ToolRoute(val id: String, val inputId: String? = null)
@Serializable data class OpenWithRoute(val inputId: String)

/** The whole app. Phones get bottom navigation; tablets and unfolded foldables get a rail and two panes. */
@Composable
fun PocketkitApp(graph: AppGraph) {
    val store by graph.state.collectAsState()
    val loaded by graph.loaded.collectAsState()
    val mode = when (store.settings.theme) {
        Theme.System -> ThemeMode.System
        Theme.Light -> ThemeMode.Light
        Theme.Dark -> ThemeMode.Dark
    }
    PkTheme(mode) {
        Box(Modifier.fillMaxSize().background(Pk.colors.paper)) {
            if (!loaded) return@Box
            if (!store.settings.welcomeDone) {
                val scope = rememberCoroutineScope()
                WelcomeScreen(graph.directory.totalCount) { scope.launch { graph.store.updateSettings { it.copy(welcomeDone = true) } } }
                return@Box
            }
            AdaptiveApp(graph)
        }
    }
}

// ---------------------------------------------------------------- the adaptive shell

/**
 * Keeps each open tool's state in its own store, so it survives rotation, folding and the switch
 * between the phone and two-pane layouts; the store is released when the tool is really closed.
 */
class ToolSessions(private val saved: SavedStateHandle) : ViewModel(), ToolDrafts {
    private val stores = mutableMapOf<String, ViewModelStore>()

    // Drafts go into Android's saved state, which has a size limit; very long text isn't kept.
    override fun load(key: String): ToolDraft? {
        val text = saved.get<String>("text:$key")
        val options = saved.get<String>("opts:$key")
        if (text == null && options == null) return null
        return ToolDraft(text.orEmpty(), decodeOptions(options.orEmpty()))
    }

    override fun save(key: String, draft: ToolDraft) {
        saved["text:$key"] = if (draft.text.length <= MAX_DRAFT_CHARS) draft.text else ""
        saved["opts:$key"] = encodeOptions(draft.options)
    }

    private fun forget(key: String) {
        saved.remove<String>("text:$key")
        saved.remove<String>("opts:$key")
    }
    private val handingOver = mutableSetOf<String>()

    /** The tool in the right-hand pane on wide screens. */
    var paneTool by mutableStateOf<PaneTool?>(null)

    fun owner(key: String): ViewModelStoreOwner {
        val store = stores.getOrPut(key) { ViewModelStore() }
        return object : ViewModelStoreOwner {
            override val viewModelStore: ViewModelStore = store
        }
    }

    fun handOver(key: String) {
        handingOver += key
    }

    fun release(key: String) {
        if (handingOver.remove(key)) return
        stores.remove(key)?.clear()
        forget(key)
    }

    companion object {
        private const val MAX_DRAFT_CHARS = 50_000

        private fun encodeOptions(options: Map<String, String>): String =
            options.entries.joinToString("\u001F") { (k, v) -> k + "\u001E" + v }

        private fun decodeOptions(raw: String): Map<String, String> =
            if (raw.isEmpty()) emptyMap() else raw.split('\u001F').mapNotNull { pair ->
                val i = pair.indexOf('\u001E')
                if (i < 0) null else pair.substring(0, i) to pair.substring(i + 1)
            }.toMap()
    }

    override fun onCleared() {
        stores.values.forEach { it.clear() }
        stores.clear()
    }
}

data class PaneTool(val id: String, val inputId: String?) {
    val key: String get() = toolKey(id, inputId)
}

fun toolKey(id: String, inputId: String?): String = id + "|" + (inputId ?: "")

/**
 * One navigation host for every width. Phones get bottom navigation and full-screen tools;
 * from 840 dp (tablets, unfolded foldables, phones in landscape) a rail appears and tools open in a
 * side pane. The host never leaves the tree, so changing width keeps your place and your work.
 */
@Composable
private fun AdaptiveApp(graph: AppGraph) {
    val nav = rememberNavController()
    val sessions = viewModel { ToolSessions(createSavedStateHandle()) }
    val entry by nav.currentBackStackEntryAsState()
    val destination = entry?.destination
    val tab = when {
        destination?.hasRoute(HomeRoute::class) == true -> Tab.Home
        destination?.hasRoute(BrowseRoute::class) == true || destination?.hasRoute(CategoryRoute::class) == true -> Tab.Browse
        destination?.hasRoute(FavouritesRoute::class) == true -> Tab.Favourites
        destination?.hasRoute(RecentRoute::class) == true -> Tab.Recent
        else -> null
    }
    val inSettings = destination?.let { d -> d.hasRoute(SettingsRoute::class) || d.hasRoute(SaveLocationsRoute::class) || d.hasRoute(AboutRoute::class) || d.hasRoute(TileChooserRoute::class) } == true

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 840.dp
        val currentWide by rememberUpdatedState(wide)

        fun openTool(id: String, inputId: String?) {
            if (currentWide) {
                sessions.paneTool?.let { old -> if (old.key != toolKey(id, inputId)) sessions.release(old.key) }
                sessions.paneTool = PaneTool(id, inputId)
            } else {
                nav.navigate(ToolRoute(id, inputId))
            }
        }

        // Hand the open tool across when the layout changes, keeping its state.
        LaunchedEffect(wide) {
            if (wide) {
                val top = nav.currentBackStackEntry
                if (top?.destination?.hasRoute(ToolRoute::class) == true) {
                    val route = top.toRoute<ToolRoute>()
                    val moving = PaneTool(route.id, route.inputId)
                    sessions.handOver(moving.key)
                    sessions.paneTool = moving
                    nav.popBackStack()
                }
            } else {
                sessions.paneTool?.let { moving ->
                    sessions.paneTool = null
                    nav.navigate(ToolRoute(moving.id, moving.inputId))
                }
            }
        }

        HandleOpenRequests(graph) { request ->
            when (request) {
                is OpenRequest.Tool -> openTool(request.toolId, request.inputId)
                is OpenRequest.OpenWith -> nav.navigate(OpenWithRoute(request.inputId))
                is OpenRequest.Search -> nav.navigate(SearchRoute(request.query))
                OpenRequest.Home -> nav.goToTab(Tab.Home)
            }
        }

        Row(Modifier.fillMaxSize()) {
            if (wide) NavRail(tab, { nav.goToTab(it) }, { nav.navigate(SettingsRoute) { launchSingleTop = true } }, inSettings)
            Column(if (wide) Modifier.width(400.dp).fillMaxHeight().border(width = 0.5.dp, color = Pk.colors.line) else Modifier.weight(1f).fillMaxHeight()) {
                Box(Modifier.weight(1f)) {
                    NavHost(
                        navController = nav,
                        startDestination = HomeRoute,
                        enterTransition = { fadeIn() + slideInHorizontally { it / 12 } },
                        exitTransition = { fadeOut() },
                        popEnterTransition = { fadeIn() },
                        popExitTransition = { fadeOut() + slideOutHorizontally { it / 12 } },
                    ) {
                        pocketkitGraph(graph, nav, sessions, onOpenTool = { tool, input -> openTool(tool.id, input) })
                    }
                }
                if (!wide && tab != null) BottomNav(tab) { selected -> nav.goToTab(selected) }
            }
            if (wide) {
                // Back closes the tool in the side pane first, as it closes the tool on a phone; without
                // this it went to the list, and at Home that left the app.
                app.pocketkit.ui.platform.PlatformBackHandler(enabled = sessions.paneTool != null) {
                    sessions.paneTool?.let { sessions.release(it.key) }
                    sessions.paneTool = null
                }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    val current = sessions.paneTool
                    val tool = current?.let { graph.directory[it.id] }
                    if (current == null || tool == null) {
                        EmptyPane(graph)
                    } else {
                        androidx.compose.runtime.key(current.key) {
                            ToolScreen(
                                graph, tool, current.inputId,
                                onBack = { sessions.release(current.key); sessions.paneTool = null },
                                onOpenTool = { id -> openTool(id, null) },
                                owner = sessions.owner(current.key),
                                drafts = sessions,
                                draftKey = current.key,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun NavHostController.goToTab(tab: Tab) {
    val route: Any = when (tab) {
        Tab.Home -> HomeRoute
        Tab.Browse -> BrowseRoute
        Tab.Favourites -> FavouritesRoute
        Tab.Recent -> RecentRoute
    }
    navigate(route) {
        popUpTo(HomeRoute) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/** Every list-side destination. On phones tools open full screen; on tablets they open in the side pane. */
private fun NavGraphBuilder.pocketkitGraph(
    graph: AppGraph,
    nav: NavHostController,
    sessions: ToolSessions,
    onOpenTool: (ToolInfo, String?) -> Unit,
) {
    val openCategory: (Category) -> Unit = { nav.navigate(CategoryRoute(it.id)) }
    composable<HomeRoute> {
        HomeScreen(
            graph,
            onSearch = { nav.navigate(SearchRoute()) },
            onOpenTool = { onOpenTool(it, null) },
            onCategory = openCategory,
            onBrowse = { nav.goToTab(Tab.Browse) },
            onFavourites = { nav.goToTab(Tab.Favourites) },
            onRecent = { nav.goToTab(Tab.Recent) },
            onSettings = { nav.navigate(SettingsRoute) },
        )
    }
    composable<BrowseRoute> { BrowseScreen(graph, openCategory) { nav.navigate(SearchRoute()) } }
    composable<FavouritesRoute> { FavouritesScreen(graph, { onOpenTool(it, null) }) { nav.goToTab(Tab.Browse) } }
    composable<RecentRoute> { RecentScreen(graph) { onOpenTool(it, null) } }
    composable<SearchRoute> { back ->
        SearchScreen(graph, back.toRoute<SearchRoute>().query, { nav.popBackStack() }, { onOpenTool(it, null) }, openCategory) { nav.goToTab(Tab.Browse) }
    }
    composable<CategoryRoute> { back ->
        val category = Category.fromId(back.toRoute<CategoryRoute>().id) ?: Category.Images
        CategoryScreen(graph, category, { nav.popBackStack() }, { onOpenTool(it, null) }) { nav.navigate(SearchRoute()) }
    }
    composable<OpenWithRoute> { back ->
        OpenWithScreen(graph, back.toRoute<OpenWithRoute>().inputId, { nav.popBackStack() }) { tool, input -> onOpenTool(tool, input) }
    }
    composable<SettingsRoute> {
        SettingsScreen(
            graph,
            onBack = { nav.popBackStack() },
            onSaveLocations = { nav.navigate(SaveLocationsRoute) },
            onAbout = { nav.navigate(AboutRoute) },
            onTileChooser = { nav.navigate(TileChooserRoute) },
            onFavourites = { nav.goToTab(Tab.Favourites) },
        )
    }
    composable<SaveLocationsRoute> { SaveLocationsScreen(graph) { nav.popBackStack() } }
    composable<AboutRoute> { AboutScreen(graph) { nav.popBackStack() } }
    composable<TileChooserRoute> { TileChooserScreen(graph) { nav.popBackStack() } }
    composable<ToolRoute>(enterTransition = { slideInHorizontally { it / 8 } + fadeIn() }, popExitTransition = { slideOutHorizontally { it / 8 } + fadeOut() }) { back ->
        val route = back.toRoute<ToolRoute>()
        val key = toolKey(route.id, route.inputId)
        // Release the tool's state only when its screen is really closed, not on a layout change.
        DisposableEffect(back) {
            val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_DESTROY) sessions.release(key) }
            back.lifecycle.addObserver(observer)
            onDispose { back.lifecycle.removeObserver(observer) }
        }
        val tool = graph.directory[route.id]
        if (tool == null) {
            MissingTool { nav.popBackStack() }
        } else {
            ToolScreen(graph, tool, route.inputId, onBack = { nav.popBackStack() }, onOpenTool = { id -> graph.directory[id]?.let { onOpenTool(it, null) } }, owner = sessions.owner(key), drafts = sessions, draftKey = key)
        }
    }
}

@Composable
private fun MissingTool(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("This tool isn't in Pocketkit yet", style = Pk.type.sheetTitle, color = Pk.colors.ink)
        Text("It arrives once it's rebuilt and tested.", style = Pk.type.body15, color = Pk.colors.ink2)
        app.pocketkit.ui.components.PkButton("Back", onBack, Modifier.padding(top = 16.dp))
    }
}

@Composable
private fun HandleOpenRequests(graph: AppGraph, handle: (OpenRequest) -> Unit) {
    val request by graph.openRequests.collectAsState()
    LaunchedEffect(request) {
        val r = request ?: return@LaunchedEffect
        graph.consumeOpenRequest()
        handle(r)
    }
}

@Composable
private fun EmptyPane(graph: AppGraph) {
    Column(Modifier.fillMaxSize().padding(48.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(Pk.colors.accentTint), contentAlignment = Alignment.Center) {
            Icon(PkIcons.Logo, contentDescription = null, tint = Pk.colors.accent, modifier = Modifier.size(40.dp))
        }
        Text("Pick a tool", style = Pk.type.sheetTitle, color = Pk.colors.ink, modifier = Modifier.padding(top = 16.dp))
        Text("It opens here, beside the list. ${graph.directory.totalCount} tools, all offline.", style = Pk.type.body15, color = Pk.colors.ink2)
    }
}
