package app.pocketkit.android

import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.pocketkit.storage.Theme
import app.pocketkit.ui.data.PendingInput
import app.pocketkit.ui.screens.TextActionContent
import app.pocketkit.ui.theme.PkTheme
import app.pocketkit.ui.theme.ThemeMode

/** Runs a text tool on text selected in another app (Android's PROCESS_TEXT), as a sheet over it. */
class TextActionActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val text = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString().orEmpty()
        val readOnly = intent.getBooleanExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, false)
        val toolId = toolIdFromAlias() ?: "case-converter"
        val tool = graph.directory[toolId]
        if (tool == null || text.isEmpty()) {
            finish()
            return
        }
        val source = callingPackage?.let { pkg ->
            runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrNull()
        }
        setContent {
            val store by graph.state.collectAsState()
            SystemBarsFor(store.settings.theme)
            val mode = when (store.settings.theme) { Theme.System -> ThemeMode.System; Theme.Light -> ThemeMode.Light; Theme.Dark -> ThemeMode.Dark }
            PkTheme(mode) {
                TextActionContent(
                    graph = graph,
                    tool = tool,
                    text = text,
                    sourceApp = source,
                    canReplace = !readOnly,
                    onReplace = { result ->
                        setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, result))
                        finish()
                    },
                    onOpenInApp = {
                        val inputId = graph.park(PendingInput.Text(text))
                        startActivity(IntentRouter.openToolIntent(this, tool.id, inputId))
                        finish()
                    },
                    onDismiss = { finish() },
                )
            }
        }
    }

    private fun toolIdFromAlias(): String? {
        val component = intent.component ?: return null
        return runCatching {
            packageManager.getActivityInfo(component, PackageManager.GET_META_DATA).metaData?.getString("app.pocketkit.tool")
        }.getOrNull()
    }
}
