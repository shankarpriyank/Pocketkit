package app.pocketkit.android.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import app.pocketkit.android.SystemBarsFor
import app.pocketkit.android.graph
import app.pocketkit.storage.Theme
import app.pocketkit.ui.screens.WidgetConfigScreen
import app.pocketkit.ui.theme.PkTheme
import app.pocketkit.ui.theme.ThemeMode
import kotlinx.coroutines.launch

/** Set up (or reconfigure) a Pocketkit widget. */
class WidgetConfigActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setContent {
            val store by graph.state.collectAsState()
            SystemBarsFor(store.settings.theme)
            val mode = when (store.settings.theme) { Theme.System -> ThemeMode.System; Theme.Light -> ThemeMode.Light; Theme.Dark -> ThemeMode.Dark }
            PkTheme(mode) {
                WidgetConfigScreen(
                    graph = graph,
                    initial = store.settings.widgets[widgetId],
                    onDone = { config ->
                        lifecycleScope.launch {
                            graph.store.updateSettings { it.copy(widgets = it.widgets + (widgetId to config)) }
                            ToolsWidget.updateAll(this@WidgetConfigActivity)
                            setResult(RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
                            finish()
                        }
                    },
                    onCancel = { finish() },
                )
            }
        }
    }
}
