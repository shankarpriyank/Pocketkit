package app.pocketkit.parity

import android.content.res.AssetManager
import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner
import java.io.File

/** Copies the fixtures out of the test APK and points the parity tests at them, before any test loads. */
class ParityRunner : AndroidJUnitRunner() {
    override fun onCreate(arguments: Bundle?) {
        val context = context // the test APK's own context holds the assets
        val target = File(targetContext.cacheDir, "fixtures")
        target.deleteRecursively() // never test against fixtures left by an earlier build
        copyTree(context.assets, "fixtures", target)
        System.setProperty("pocketkit.fixtures", target.absolutePath)
        super.onCreate(arguments)
    }

    private fun copyTree(assets: AssetManager, path: String, dest: File) {
        val children = assets.list(path).orEmpty()
        if (children.isEmpty()) {
            dest.parentFile?.mkdirs()
            assets.open(path).use { input -> dest.outputStream().use { input.copyTo(it) } }
            return
        }
        dest.mkdirs()
        children.forEach { copyTree(assets, "$path/$it", File(dest, it)) }
    }
}
