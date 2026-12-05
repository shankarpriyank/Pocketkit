package app.pocketkit.android

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.pocketkit.ui.PocketkitApp

class MainActivity : ComponentActivity() {
    private var onPermission: ((Boolean) -> Unit)? = null
    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        onPermission?.invoke(granted)
        onPermission = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as PocketkitApplication
        app.platform.activity = this
        if (savedInstanceState == null) IntentRouter.route(app.graph, intent)
        setContent {
            val store by app.graph.state.collectAsState()
            SystemBarsFor(store.settings.theme)
            PocketkitApp(app.graph)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        IntentRouter.route(graph, intent)
    }

    override fun onDestroy() {
        val app = application as PocketkitApplication
        if (app.platform.activity === this) app.platform.activity = null
        super.onDestroy()
    }

    fun requestNotificationPermission(onResult: (Boolean) -> Unit) {
        onPermission = onResult
        notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
    }
}
