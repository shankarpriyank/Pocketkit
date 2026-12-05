package app.pocketkit.files

import app.pocketkit.engine.LocalFile
import app.pocketkit.engine.RasterImage

/**
 * Placeholder for the iOS app: the interface is shared, so the iOS version only needs this class
 * filled in (UIDocumentPickerViewController, UIActivityViewController, UIPasteboard, Photos).
 */
class IosFileGateway : FileGateway {
    override suspend fun describe(uris: List<String>): List<IncomingFile> = TODO("iOS file support comes with the iOS app")
    override suspend fun importToJob(uris: List<String>): ImportResult = TODO("iOS file support comes with the iOS app")
    override suspend fun readText(file: LocalFile, maxChars: Int): String = TODO("iOS file support comes with the iOS app")
    override suspend fun writeText(text: String, fileName: String, mimeType: String): LocalFile = TODO("iOS file support comes with the iOS app")
    override suspend fun writePng(image: RasterImage, fileName: String): LocalFile = TODO("iOS file support comes with the iOS app")
    override suspend fun save(file: LocalFile, target: SaveTarget, fileName: String): SavedLocation = TODO("iOS file support comes with the iOS app")
    override fun shareFiles(files: List<LocalFile>) = TODO("iOS file support comes with the iOS app")
    override fun shareText(text: String) = TODO("iOS file support comes with the iOS app")
    override fun copyText(text: String, label: String) = TODO("iOS file support comes with the iOS app")
    override fun copyImage(file: LocalFile) = TODO("iOS file support comes with the iOS app")
    override fun openSaved(uri: String, mimeType: String) = TODO("iOS file support comes with the iOS app")
    override suspend fun cacheSizeBytes(): Long = 0
    override suspend fun clearCache() {}
    override suspend fun cleanUpOnStart() {}
    override fun freeSpaceBytes(): Long = Long.MAX_VALUE
}
