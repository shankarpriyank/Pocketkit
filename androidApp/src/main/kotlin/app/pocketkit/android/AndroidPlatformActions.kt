package app.pocketkit.android

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.pocketkit.android.jobs.LongJobService
import app.pocketkit.android.tile.PocketkitTileService
import app.pocketkit.android.widget.ToolsWidget
import app.pocketkit.registry.Category
import app.pocketkit.registry.ToolInfo
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.data.LongJobHandle
import app.pocketkit.ui.data.PlatformActions
import app.pocketkit.ui.screens.textSelectionCandidates
import app.pocketkit.ui.screens.widgetLabel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class AndroidPlatformActions(private val context: Context) : PlatformActions {
    private lateinit var graph: AppGraph
    var activity: MainActivity? = null

    fun attach(graph: AppGraph) {
        this.graph = graph
        // Keep the launcher shortcuts, text-selection entries and widgets in step with settings.
        graph.scope.launch {
            graph.store.state.map { it.favourites.take(4) }.distinctUntilChanged().collect { ids ->
                updateLauncherShortcuts(ids.mapNotNull { graph.directory[it] })
            }
        }
        graph.scope.launch {
            graph.store.state.map { it.settings.textSelectionTools }.distinctUntilChanged().collect { applyTextSelectionTools(it) }
        }
    }

    override val appVersion: String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "0.1"
    }.getOrDefault("0.1")

    override val canPinShortcuts: Boolean get() = ShortcutManagerCompat.isRequestPinShortcutSupported(context)
    override val canRequestTile: Boolean get() = Build.VERSION.SDK_INT >= 33

    override fun notificationsAllowed(): Boolean = NotificationManagerCompat.from(context).areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(context, android.Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    override fun requestNotifications(onResult: (Boolean) -> Unit) {
        val a = activity
        if (Build.VERSION.SDK_INT < 33 || a == null) onResult(notificationsAllowed()) else a.requestNotificationPermission(onResult)
    }

    private fun shortcut(tool: ToolInfo, id: String = "tool-${tool.id}"): ShortcutInfoCompat =
        ShortcutInfoCompat.Builder(context, id)
            .setShortLabel(widgetLabel(tool))
            .setLongLabel(tool.name)
            .setIcon(IconCompat.createWithResource(context, shortcutIcon(tool.category)))
            .setIntent(IntentRouter.openToolIntent(context, tool.id))
            .build()

    override fun pinShortcut(tool: ToolInfo) {
        if (canPinShortcuts) ShortcutManagerCompat.requestPinShortcut(context, shortcut(tool, "pin-${tool.id}"), null)
    }

    override fun updateLauncherShortcuts(tools: List<ToolInfo>) {
        val launcher = tools.take(4).map { shortcut(it) }
        // Direct-share targets: tools that accept shared text or files appear in the share sheet.
        val share = tools.filter { it.accepts.isNotEmpty() }.take(4).map { tool ->
            ShortcutInfoCompat.Builder(context, "share-${tool.id}")
                .setShortLabel(widgetLabel(tool))
                .setLongLabel(tool.name)
                .setIcon(IconCompat.createWithResource(context, shortcutIcon(tool.category)))
                .setIntent(IntentRouter.openToolIntent(context, tool.id))
                .setCategories(setOf("app.pocketkit.category.SHARE_TOOL"))
                .setLongLived(true)
                .build()
        }
        runCatching {
            ShortcutManagerCompat.setDynamicShortcuts(context, launcher)
            share.forEach { ShortcutManagerCompat.pushDynamicShortcut(context, it) }
        }
    }

    override fun requestAddTile(tool: ToolInfo) {
        if (Build.VERSION.SDK_INT < 33) return
        val manager = context.getSystemService(StatusBarManager::class.java) ?: return
        manager.requestAddTileService(
            ComponentName(context, PocketkitTileService::class.java),
            widgetLabel(tool),
            Icon.createWithResource(context, tileIcon(tool.category)),
            ContextCompat.getMainExecutor(context),
        ) { }
    }

    override fun onTileToolChanged(tool: ToolInfo) {
        PocketkitTileService.requestUpdate(context)
    }

    override fun applyTextSelectionTools(toolIds: List<String>) {
        val pm = context.packageManager
        textSelectionCandidates.forEach { id ->
            val alias = aliasFor(id) ?: return@forEach
            val state = if (id in toolIds) PackageManager.COMPONENT_ENABLED_STATE_ENABLED else PackageManager.COMPONENT_ENABLED_STATE_DISABLED
            runCatching { pm.setComponentEnabledSetting(ComponentName(context, alias), state, PackageManager.DONT_KILL_APP) }
        }
    }

    override fun refreshWidgets() {
        graph.scope.launch { ToolsWidget.updateAll(context) }
    }

    override fun startLongJob(job: LongJobHandle) {
        LongJobService.start(context, job)
    }

    companion object {
        private val aliases = mapOf(
            "case-converter" to "ChangeCase", "word-counter" to "CountWords", "base64" to "Base64",
            "url-encoder" to "UrlEncode", "html-entities" to "HtmlEscape", "remove-extra-spaces" to "CleanSpaces",
            "sort-lines" to "SortLines", "json-formatter" to "FormatJson",
        )

        fun aliasFor(toolId: String): String? = aliases[toolId]?.let { "app.pocketkit.android.text.$it" }

        fun shortcutIcon(category: Category): Int = when (category) {
            Category.Images -> R.drawable.ic_shortcut_images
            Category.Pdf -> R.drawable.ic_shortcut_pdf
            Category.Developer -> R.drawable.ic_shortcut_developer
            Category.Text -> R.drawable.ic_shortcut_text
            Category.Data -> R.drawable.ic_shortcut_data
            Category.Media -> R.drawable.ic_shortcut_media
            Category.Utilities -> R.drawable.ic_shortcut_utilities
            Category.Design -> R.drawable.ic_shortcut_design
            Category.Security -> R.drawable.ic_shortcut_security
            Category.Files -> R.drawable.ic_shortcut_files
            Category.Social -> R.drawable.ic_shortcut_social
            Category.Business -> R.drawable.ic_shortcut_business
        }

        fun tileIcon(category: Category): Int = when (category) {
            Category.Images -> R.drawable.ic_tile_images
            Category.Pdf -> R.drawable.ic_tile_pdf
            Category.Developer -> R.drawable.ic_tile_developer
            Category.Text -> R.drawable.ic_tile_text
            Category.Data -> R.drawable.ic_tile_data
            Category.Media -> R.drawable.ic_tile_media
            Category.Utilities -> R.drawable.ic_tile_utilities
            Category.Design -> R.drawable.ic_tile_design
            Category.Security -> R.drawable.ic_tile_security
            Category.Files -> R.drawable.ic_tile_files
            Category.Social -> R.drawable.ic_tile_social
            Category.Business -> R.drawable.ic_tile_business
        }
    }
}
