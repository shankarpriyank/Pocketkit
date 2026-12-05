package app.pocketkit.ui.platform

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import java.io.File

@Composable
actual fun rememberFilePicker(accepts: List<String>, multiple: Boolean, media: Boolean, onPicked: (List<String>) -> Unit): Launcher {
    val mimeTypes = remember(accepts) { toMimeTypes(accepts) }
    val documents = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        onPicked(uris.map(Uri::toString))
    }
    val document = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        onPicked(listOfNotNull(uri?.toString()))
    }
    val visualMany = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { uris ->
        onPicked(uris.map(Uri::toString))
    }
    val visualOne = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        onPicked(listOfNotNull(uri?.toString()))
    }
    return Launcher {
        if (media) {
            val onlyVideo = mimeTypes.all { it.startsWith("video/") }
            val onlyImage = mimeTypes.all { it.startsWith("image/") }
            val type = when {
                onlyImage -> ActivityResultContracts.PickVisualMedia.ImageOnly
                onlyVideo -> ActivityResultContracts.PickVisualMedia.VideoOnly
                else -> ActivityResultContracts.PickVisualMedia.ImageAndVideo
            }
            val request = PickVisualMediaRequest.Builder().setMediaType(type).build()
            if (multiple) visualMany.launch(request) else visualOne.launch(request)
        } else {
            val array = mimeTypes.ifEmpty { listOf("*/*") }.toTypedArray()
            if (multiple) documents.launch(array) else document.launch(array)
        }
    }
}

@Composable
actual fun rememberFolderPicker(onPicked: (uri: String, label: String) -> Unit): Launcher {
    val context = LocalContext.current
    val tree = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrDefault("")
            // "primary:Download/Receipts" → "Download / Receipts"
            val label = docId.substringAfter(':').ifEmpty { "Chosen folder" }.split('/').joinToString(" / ")
            onPicked(uri.toString(), label)
        }
    }
    return Launcher { tree.launch(null) }
}

@Composable
actual fun rememberTakePhoto(onTaken: (String?) -> Unit): Launcher {
    val context = LocalContext.current
    val target = remember {
        val dir = File(context.cacheDir, "jobs/camera").apply { mkdirs() }
        File(dir, "photo-${System.currentTimeMillis()}.jpg")
    }
    val uri = remember { FileProvider.getUriForFile(context, "${context.packageName}.files", target) }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        onTaken(if (ok) uri.toString() else null)
    }
    return Launcher { take.launch(uri) }
}

private fun toMimeTypes(accepts: List<String>): List<String> = accepts.mapNotNull { a ->
    when {
        a.startsWith(".") -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(a.substring(1).lowercase())
            ?: when (a.lowercase()) {
                ".md", ".markdown" -> "text/markdown"
                ".yaml", ".yml" -> "application/yaml"
                ".sql" -> "application/sql"
                ".tsv" -> "text/tab-separated-values"
                else -> null
            }
        else -> a
    }
}.flatMap { m ->
    // Many file managers label text files loosely; accept plain text and generic types too.
    if (m.startsWith("text/") || m in setOf("application/json", "application/xml", "application/yaml", "application/sql")) listOf(m, "text/plain", "application/octet-stream") else listOf(m)
}.distinct()
