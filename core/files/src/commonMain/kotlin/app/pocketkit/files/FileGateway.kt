package app.pocketkit.files

import app.pocketkit.engine.LocalFile
import app.pocketkit.engine.RasterImage

/**
 * Every tool reads and writes through this, so Save, Share and cleanup behave the same everywhere.
 *
 * In: picked, shared or "Open with" items are copied into `cache/jobs/<id>/` so engines work on a
 * plain file. Out: Save writes to a folder picked once, or to Pictures / Documents / Movies /
 * Download under "Pocketkit"; Share goes through the platform share sheet; Copy uses the clipboard.
 * Cleanup: job folders are deleted after Save or Share and again on every app start.
 */
interface FileGateway {
    /** Name, size and type of incoming items without copying them (for the "Open with" header). */
    suspend fun describe(uris: List<String>): List<IncomingFile>

    /** Copies items into a new job folder. Items that can't be read are listed in [ImportResult.failed]. */
    suspend fun importToJob(uris: List<String>): ImportResult

    /** Reads a text file from a job folder, refusing files longer than [maxChars]. */
    suspend fun readText(file: LocalFile, maxChars: Int): String

    /** Writes engine text output to a job file, ready to Save or Share. */
    suspend fun writeText(text: String, fileName: String, mimeType: String): LocalFile

    /** Encodes a picture to PNG in a job file, ready to Save or Share. */
    suspend fun writePng(image: RasterImage, fileName: String): LocalFile

    /** Saves [file] where [target] says. Throws [StorageFullException] when there is no room. */
    suspend fun save(file: LocalFile, target: SaveTarget, fileName: String = file.name): SavedLocation

    /** Opens the platform share sheet for files. */
    fun shareFiles(files: List<LocalFile>)

    /** Opens the platform share sheet for plain text. */
    fun shareText(text: String)

    fun copyText(text: String, label: String = "Pocketkit")

    /** Puts a picture on the clipboard. */
    fun copyImage(file: LocalFile)

    /** Opens a saved file in another app. */
    fun openSaved(uri: String, mimeType: String)

    /** Bytes used by job folders. */
    suspend fun cacheSizeBytes(): Long

    /** Deletes every job folder. */
    suspend fun clearCache()

    /** Deletes job folders left over from earlier runs. Called on app start. */
    suspend fun cleanUpOnStart()

    /** Free bytes where files are saved. */
    fun freeSpaceBytes(): Long
}

data class IncomingFile(val uri: String, val name: String, val mimeType: String, val sizeBytes: Long, val extension: String)

data class ImportResult(val files: List<LocalFile>, val failed: List<String>)

/** Where Save puts a file. */
sealed interface SaveTarget {
    /** The default folder for its kind, e.g. Pictures / Pocketkit, through the media store. */
    data class Default(val kind: FileKind) : SaveTarget

    /** A folder the person picked once with the system folder picker. */
    data class Folder(val uri: String, val label: String) : SaveTarget
}

/** The four kinds of file Save sorts into folders. */
enum class FileKind(val defaultLabel: String) {
    Images("Pictures / Pocketkit"),
    Documents("Documents / Pocketkit"),
    Media("Movies / Pocketkit"),
    Other("Download / Pocketkit");

    companion object {
        fun of(mimeType: String): FileKind = when {
            mimeType.startsWith("image/") -> Images
            mimeType.startsWith("video/") || mimeType.startsWith("audio/") -> Media
            mimeType == "application/pdf" || mimeType.startsWith("text/") || mimeType in documentTypes -> Documents
            else -> Other
        }

        private val documentTypes = setOf("application/json", "application/xml", "application/yaml", "application/sql", "text/csv", "text/markdown")
    }
}

/** Where a file was saved; [name] is the name it got (the system adds " (1)" when the name is taken). */
data class SavedLocation(val uri: String, val label: String, val name: String? = null)

class StorageFullException(val neededBytes: Long, val freeBytes: Long) : Exception("Not enough space to save")

/** Human file sizes the way the design writes them: 4.8 MB, 84 KB, 12 KB. */
fun formatBytes(bytes: Long): String {
    if (bytes < 1000) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes / 1000.0
    var unit = 0
    while (value >= 1000 && unit < units.lastIndex) {
        value /= 1000
        unit++
    }
    val text = if (value >= 100 || unit == 0) value.toLong().toString() else {
        val rounded = kotlin.math.round(value * 10) / 10
        if (rounded == kotlin.math.floor(rounded)) rounded.toLong().toString() else rounded.toString()
    }
    return "$text ${units[unit]}"
}

/** File name with [suffix] added before the extension: IMG_2041.jpg → IMG_2041-small.jpg. */
fun withSuffix(name: String, suffix: String, newExtension: String? = null): String {
    val dot = name.lastIndexOf('.')
    val base = if (dot > 0) name.substring(0, dot) else name
    val ext = newExtension ?: if (dot > 0) name.substring(dot + 1) else ""
    return if (ext.isEmpty()) "$base$suffix" else "$base$suffix.$ext"
}
