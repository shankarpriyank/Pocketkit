package app.pocketkit.ui.platform

import androidx.compose.runtime.Composable

// The iOS app will use UIDocumentPickerViewController and PHPickerViewController here.
@Composable
actual fun rememberFilePicker(accepts: List<String>, multiple: Boolean, media: Boolean, onPicked: (List<String>) -> Unit): Launcher = Launcher { onPicked(emptyList()) }

@Composable
actual fun rememberFolderPicker(onPicked: (uri: String, label: String) -> Unit): Launcher = Launcher { }

@Composable
actual fun rememberTakePhoto(onTaken: (String?) -> Unit): Launcher = Launcher { onTaken(null) }
