package app.pocketkit.android.tile

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import app.pocketkit.android.AndroidPlatformActions
import app.pocketkit.android.IntentRouter
import app.pocketkit.android.graph
import app.pocketkit.ui.screens.widgetLabel

/** A Quick Settings tile that opens one chosen tool in a tap. */
class PocketkitTileService : TileService() {
    override fun onStartListening() {
        val tile = qsTile ?: return
        val tool = graph.directory[graph.state.value.settings.tileToolId] ?: graph.directory.popular(1).firstOrNull()
        tile.label = tool?.let { widgetLabel(it) } ?: "Pocketkit"
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = "Pocketkit"
        tool?.let { tile.icon = Icon.createWithResource(this, AndroidPlatformActions.tileIcon(it.category)) }
        tile.state = Tile.STATE_INACTIVE
        tile.updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    override fun onClick() {
        val toolId = graph.state.value.settings.tileToolId
        val intent = IntentRouter.openToolIntent(this, toolId)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }

    companion object {
        fun requestUpdate(context: Context) {
            runCatching { requestListeningState(context, ComponentName(context, PocketkitTileService::class.java)) }
        }
    }
}
