package app.pocketkit.android

import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import app.pocketkit.storage.Theme

/** Keeps the status and navigation bar icons readable for the app's own theme choice, not just the system's. */
@Composable
fun ComponentActivity.SystemBarsFor(theme: Theme) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (theme) {
        Theme.System -> systemDark
        Theme.Light -> false
        Theme.Dark -> true
    }
    DisposableEffect(dark) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
            navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark },
        )
        onDispose { }
    }
}
