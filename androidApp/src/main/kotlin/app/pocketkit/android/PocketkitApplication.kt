package app.pocketkit.android

import android.app.Application
import app.pocketkit.files.AndroidFileGateway
import app.pocketkit.storage.PocketkitStore
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.data.allEngines
import java.io.File

class PocketkitApplication : Application() {
    lateinit var graph: AppGraph
        private set
    lateinit var platform: AndroidPlatformActions
        private set

    override fun onCreate() {
        super.onCreate()
        platform = AndroidPlatformActions(this)
        val store = PocketkitStore.create(File(filesDir, "pocketkit.preferences_pb").absolutePath) { System.currentTimeMillis() }
        graph = AppGraph(store = store, files = AndroidFileGateway(this), platform = platform, engines = allEngines())
        platform.attach(graph)
        Notifications.createChannels(this)
    }
}

val android.content.Context.graph: AppGraph get() = (applicationContext as PocketkitApplication).graph
