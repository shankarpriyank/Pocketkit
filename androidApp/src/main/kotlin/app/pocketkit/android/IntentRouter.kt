package app.pocketkit.android

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.IntentCompat
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.data.OpenRequest
import app.pocketkit.ui.data.PendingInput

/** Turns incoming intents (launcher shortcut, tile, widget, share, Open with) into app navigation. */
object IntentRouter {
    const val ACTION_OPEN_TOOL = "app.pocketkit.OPEN_TOOL"
    const val EXTRA_TOOL = "tool"
    const val EXTRA_SEARCH = "search"
    const val EXTRA_INPUT = "input"

    fun openToolIntent(context: Context, toolId: String, inputId: String? = null): Intent =
        Intent(ACTION_OPEN_TOOL).setClass(context, MainActivity::class.java)
            .putExtra(EXTRA_TOOL, toolId)
            .apply { if (inputId != null) putExtra(EXTRA_INPUT, inputId) }
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun searchIntent(context: Context): Intent =
        Intent(ACTION_OPEN_TOOL).setClass(context, MainActivity::class.java).putExtra(EXTRA_SEARCH, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)

    fun route(graph: AppGraph, intent: Intent?) {
        intent ?: return
        val request = when (intent.action) {
            ACTION_OPEN_TOOL -> when {
                intent.getBooleanExtra(EXTRA_SEARCH, false) || intent.getStringExtra(EXTRA_SEARCH) == "true" -> OpenRequest.Search()
                else -> intent.getStringExtra(EXTRA_TOOL)?.let { OpenRequest.Tool(it, intent.getStringExtra(EXTRA_INPUT)) }
            }
            Intent.ACTION_SEND -> {
                val stream = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
                val text = intent.getStringExtra(Intent.EXTRA_TEXT)
                val input = when {
                    stream != null -> PendingInput.Uris(listOf(stream.toString()))
                    !text.isNullOrEmpty() -> PendingInput.Text(text)
                    else -> null
                }
                input?.let { toToolOrChooser(graph, intent, it) }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val uris = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                if (uris.isEmpty()) null else toToolOrChooser(graph, intent, PendingInput.Uris(uris.map(Uri::toString)))
            }
            Intent.ACTION_VIEW -> intent.data?.let { OpenRequest.OpenWith(graph.park(PendingInput.Uris(listOf(it.toString())))) }
            else -> null
        }
        if (request != null) graph.requestOpen(request)
    }

    /** A direct-share shortcut names its tool; otherwise show the tools that fit. */
    private fun toToolOrChooser(graph: AppGraph, intent: Intent, input: PendingInput): OpenRequest {
        val shortcutId = if (Build.VERSION.SDK_INT >= 29) intent.getStringExtra(Intent.EXTRA_SHORTCUT_ID) else null
        val toolId = shortcutId?.removePrefix("share-")?.takeIf { graph.directory[it] != null }
        val id = graph.park(input)
        return if (toolId != null) OpenRequest.Tool(toolId, id) else OpenRequest.OpenWith(id)
    }
}
