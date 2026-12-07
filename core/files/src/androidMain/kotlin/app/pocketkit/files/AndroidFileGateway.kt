package app.pocketkit.files

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import app.pocketkit.engine.LocalFile
import app.pocketkit.engine.RasterImage
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Android files: copies inputs into `cache/jobs/<id>/`, saves through MediaStore (no storage
 * permission needed on Android 10+) or a Storage Access Framework folder picked once, and shares
 * through FileProvider.
 */
class AndroidFileGateway(private val context: Context) : FileGateway {
    private val jobsDir: File get() = File(context.cacheDir, "jobs").apply { mkdirs() }
    private val authority = "${context.packageName}.files"

    private fun newJobDir(): File = File(jobsDir, UUID.randomUUID().toString().take(8)).apply { mkdirs() }

    override suspend fun describe(uris: List<String>): List<IncomingFile> = withContext(Dispatchers.IO) {
        uris.map { describeOne(Uri.parse(it)) }
    }

    private fun describeOne(uri: Uri): IncomingFile {
        var name: String? = null
        var size = -1L
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val s = c.getColumnIndex(OpenableColumns.SIZE)
                        if (n >= 0) name = c.getString(n)
                        if (s >= 0 && !c.isNull(s)) size = c.getLong(s)
                    }
                }
            }
        } else if (uri.scheme == "file") {
            val f = File(uri.path ?: "")
            name = f.name
            size = f.length()
        }
        val displayName = name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        val ext = displayName.substringAfterLast('.', "").lowercase()
        val mime = context.contentResolver.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
            ?: "application/octet-stream"
        return IncomingFile(uri.toString(), displayName, mime, size, ext)
    }

    override suspend fun importToJob(uris: List<String>): ImportResult = withContext(Dispatchers.IO) {
        val dir = newJobDir()
        val files = mutableListOf<LocalFile>()
        val failed = mutableListOf<String>()
        val usedNames = mutableSetOf<String>()
        for (raw in uris) {
            val uri = Uri.parse(raw)
            val info = describeOne(uri)
            var name = safeName(info.name)
            var n = 2
            while (!usedNames.add(name)) name = withSuffix(safeName(info.name), "-${n++}")
            val target = File(dir, name)
            val ok = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } } != null
            }.getOrDefault(false)
            if (ok) files += LocalFile(target.absolutePath, name, info.mimeType, target.length()) else failed += info.name
        }
        ImportResult(files, failed)
    }

    override suspend fun readText(file: LocalFile, maxChars: Int): String = withContext(Dispatchers.IO) {
        val f = File(file.path)
        // Rough guard before reading: UTF-8 is at least one byte per character.
        if (f.length() > maxChars.toLong() * 4) throw ToolException(ToolError.TooLarge(file.name, maxChars.toLong()))
        val text = f.readText()
        if (text.length > maxChars) throw ToolException(ToolError.TooLarge(file.name, maxChars.toLong()))
        text.removePrefix("﻿")
    }

    override suspend fun writeText(text: String, fileName: String, mimeType: String): LocalFile = withContext(Dispatchers.IO) {
        val f = File(newJobDir(), safeName(fileName))
        f.writeText(text)
        LocalFile(f.absolutePath, f.name, mimeType, f.length())
    }

    override suspend fun writePng(image: RasterImage, fileName: String): LocalFile = withContext(Dispatchers.IO) {
        val bitmap = Bitmap.createBitmap(image.argb, image.width, image.height, Bitmap.Config.ARGB_8888)
        val f = File(newJobDir(), safeName(fileName))
        f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()
        LocalFile(f.absolutePath, f.name, "image/png", f.length())
    }

    override suspend fun save(file: LocalFile, target: SaveTarget, fileName: String): SavedLocation = withContext(Dispatchers.IO) {
        val source = File(file.path)
        val free = freeSpaceBytes()
        if (source.length() > free) throw StorageFullException(source.length(), free)
        try {
            when (target) {
                is SaveTarget.Folder -> saveToTree(source, Uri.parse(target.uri), fileName, file.mimeType, target.label)
                is SaveTarget.Default -> saveToMediaStore(source, target.kind, fileName, file.mimeType)
            }
        } catch (e: IOException) {
            if (e.message?.contains("ENOSPC") == true || e.message?.contains("No space") == true) {
                throw StorageFullException(source.length(), freeSpaceBytes())
            }
            throw e
        }
    }

    private fun saveToMediaStore(source: File, kind: FileKind, fileName: String, mimeType: String): SavedLocation {
        val resolver = context.contentResolver
        val (collection, relative) = when (kind) {
            FileKind.Images -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "${Environment.DIRECTORY_PICTURES}/Pocketkit"
            FileKind.Media -> if (mimeType.startsWith("audio/")) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "${Environment.DIRECTORY_MUSIC}/Pocketkit"
            } else {
                MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "${Environment.DIRECTORY_MOVIES}/Pocketkit"
            }
            FileKind.Documents -> MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "${Environment.DIRECTORY_DOCUMENTS}/Pocketkit"
            FileKind.Other -> MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY) to "${Environment.DIRECTORY_DOWNLOADS}/Pocketkit"
        }
        // Not inserted as pending: MediaStore picks the final name at insert time (numbering a taken
        // one), so a clash shows there and can be retried. Publishing a pending entry later renames it,
        // and a clash then fails without a way to recover the entry.
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relative)
        }
        val uri = insertWithFreeName(collection, values, fileName)
        try {
            resolver.openOutputStream(uri)?.use { out -> source.inputStream().use { it.copyTo(out) } } ?: throw IOException("Couldn't write $fileName")
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        val label = relative.replace("/", " / ")
        return SavedLocation(uri.toString(), label, displayName(uri))
    }

    /**
     * Inserts the MediaStore entry. MediaStore adds " (1)" for a name whose file exists, but an entry
     * whose file was deleted outside MediaStore makes the insert fail ("UNIQUE constraint failed:
     * files._data"); then try "name (2).ext", "name (3).ext" and so on.
     */
    private fun insertWithFreeName(collection: Uri, values: ContentValues, fileName: String): Uri {
        var last: Exception? = null
        for (attempt in 1..20) {
            val name = if (attempt == 1) fileName else numbered(fileName, attempt)
            values.put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            try {
                context.contentResolver.insert(collection, values)?.let { return it }
            } catch (e: SecurityException) {
                throw e
            } catch (e: RuntimeException) {
                last = e
            }
        }
        throw IOException("Couldn't create $fileName", last)
    }

    private fun numbered(fileName: String, n: Int): String {
        val dot = fileName.lastIndexOf('.')
        return if (dot > 0) "${fileName.substring(0, dot)} ($n)${fileName.substring(dot)}" else "$fileName ($n)"
    }

    /** The name the provider actually gave the file. */
    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()

    private fun saveToTree(source: File, tree: Uri, fileName: String, mimeType: String, label: String): SavedLocation {
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val created = DocumentsContract.createDocument(context.contentResolver, parent, mimeType, fileName)
            ?: throw IOException("Couldn't create $fileName in $label")
        context.contentResolver.openOutputStream(created)?.use { out -> source.inputStream().use { it.copyTo(out) } }
            ?: throw IOException("Couldn't write $fileName")
        return SavedLocation(created.toString(), label, displayName(created))
    }

    private fun contentUri(file: LocalFile): Uri = FileProvider.getUriForFile(context, authority, File(file.path))

    override fun shareFiles(files: List<LocalFile>) {
        if (files.isEmpty()) return
        val uris = ArrayList(files.map(::contentUri))
        val mime = files.map { it.mimeType }.distinct().singleOrNull() ?: "*/*"
        val send = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris.first())
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        send.type = mime
        send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(files.first().name, uris.first()).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
    }

    override fun shareText(text: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun copyText(text: String, label: String) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    override fun copyImage(file: LocalFile) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        clipboard.setPrimaryClip(ClipData.newUri(context.contentResolver, file.name, contentUri(file)))
    }

    /**
     * "Open with" for a saved file, leaving Pocketkit itself out (it would only offer its own tools
     * again). With no other app for the type, the system chooser says so rather than nothing happening.
     */
    override fun openSaved(uri: String, mimeType: String) {
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(uri), mimeType).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val chooser = Intent.createChooser(view, null)
            .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context.packageName, "app.pocketkit.android.MainActivity")))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
        runCatching { context.startActivity(chooser) }
    }

    override suspend fun cacheSizeBytes(): Long = withContext(Dispatchers.IO) { jobsDir.walkBottomUp().filter { it.isFile }.sumOf { it.length() } }

    override suspend fun clearCache() {
        withContext(Dispatchers.IO) { jobsDir.listFiles()?.forEach { it.deleteRecursively() } }
    }

    override suspend fun cleanUpOnStart() = clearCache()

    override fun freeSpaceBytes(): Long = runCatching {
        StatFs(Environment.getExternalStorageDirectory().path).availableBytes
    }.getOrDefault(Long.MAX_VALUE)

    private fun safeName(name: String): String =
        name.replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001f]"), "_").trim().ifEmpty { "file" }.take(120)

    @Suppress("unused")
    private val isAtLeastQ = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
}
