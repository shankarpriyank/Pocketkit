package app.pocketkit.android.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import app.pocketkit.android.AndroidPlatformActions
import app.pocketkit.android.IntentRouter
import app.pocketkit.android.R
import app.pocketkit.android.graph
import app.pocketkit.registry.ToolInfo
import app.pocketkit.ui.screens.widgetLabel
import kotlinx.coroutines.flow.first

/** Home-screen widget: an optional search bar and up to four tools. */
class ToolsWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val state = context.graph.store.state.first()
        val config = state.settings.widgets[appWidgetId]
        val directory = context.graph.directory
        val tools = (config?.toolIds ?: (state.favourites + directory.popular(4).map { it.id }).distinct())
            .mapNotNull { directory[it] }.take(4)
        val showSearch = config?.showSearch ?: true
        val count = directory.totalCount
        provideContent { Content(context, tools, showSearch, count) }
    }

    @Composable
    private fun Content(context: Context, tools: List<ToolInfo>, showSearch: Boolean, count: Int) {
        val paper = ColorProvider(day = Color(0xFFF3ECE3), night = Color(0xFF2B2622))
        val surface = ColorProvider(day = Color(0xFFFFFFFF), night = Color(0xFF211D1A))
        val ink = ColorProvider(day = Color(0xFF2A211C), night = Color(0xFFF3EDE6))
        val ink3 = ColorProvider(day = Color(0xFF73665B), night = Color(0xFFAA9F94))
        Column(GlanceModifier.fillMaxSize().background(paper).cornerRadius(28.dp).padding(12.dp)) {
            if (showSearch) {
                Row(
                    GlanceModifier.fillMaxWidth().height(44.dp).background(surface).cornerRadius(22.dp).padding(horizontal = 14.dp)
                        .clickable(actionStartActivity(IntentRouter.searchIntent(context))),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(ImageProvider(R.drawable.ic_search), contentDescription = null, modifier = GlanceModifier.size(18.dp))
                    Spacer(GlanceModifier.width(10.dp))
                    Text("Search $count tools", style = TextStyle(color = ink3, fontSize = 14.sp))
                }
                Spacer(GlanceModifier.height(10.dp))
            }
            Row(GlanceModifier.fillMaxWidth()) {
                tools.forEachIndexed { index, tool ->
                    if (index > 0) Spacer(GlanceModifier.width(8.dp))
                    Column(
                        GlanceModifier.defaultWeight().background(surface).cornerRadius(20.dp).padding(vertical = 10.dp)
                            .clickable(actionStartActivity(IntentRouter.openToolIntent(context, tool.id))),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Image(ImageProvider(AndroidPlatformActions.shortcutIcon(tool.category)), contentDescription = tool.name, modifier = GlanceModifier.size(40.dp).cornerRadius(13.dp))
                        Spacer(GlanceModifier.height(6.dp))
                        Text(widgetLabel(tool), style = TextStyle(color = ink, fontSize = 12.sp, fontWeight = FontWeight.Bold), maxLines = 1)
                    }
                }
            }
        }
    }

    companion object {
        suspend fun updateAll(context: Context) = ToolsWidget().updateAll(context)
    }
}

class ToolsWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = ToolsWidget()
}
