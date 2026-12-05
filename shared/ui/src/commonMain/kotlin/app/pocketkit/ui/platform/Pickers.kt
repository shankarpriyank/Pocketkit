package app.pocketkit.ui.platform

import androidx.compose.runtime.Composable

fun interface Launcher {
    fun launch()
}

/**
 * The system file picker. [accepts] holds MIME types or patterns ("image/" + "*") and ".ext" entries.
 * With [media] the system Photo Picker opens instead (no storage permission needed).
 * [onPicked] receives platform addresses of the chosen items, or nothing if cancelled.
 */
@Composable
expect fun rememberFilePicker(accepts: List<String>, multiple: Boolean, media: Boolean, onPicked: (List<String>) -> Unit): Launcher

/** The system folder picker; the folder is remembered across restarts. */
@Composable
expect fun rememberFolderPicker(onPicked: (uri: String, label: String) -> Unit): Launcher

/** Opens the system camera app to take one photo (no camera permission needed). */
@Composable
expect fun rememberTakePhoto(onTaken: (String?) -> Unit): Launcher
