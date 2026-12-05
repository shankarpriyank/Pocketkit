package app.pocketkit.ui.platform

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import app.pocketkit.engine.RasterImage
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo

actual fun RasterImage.toImageBitmap(): ImageBitmap {
    val bitmap = Bitmap()
    bitmap.allocPixels(ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL))
    val bytes = ByteArray(width * height * 4)
    for (i in argb.indices) {
        val p = argb[i]
        bytes[i * 4] = (p and 0xff).toByte()
        bytes[i * 4 + 1] = ((p shr 8) and 0xff).toByte()
        bytes[i * 4 + 2] = ((p shr 16) and 0xff).toByte()
        bytes[i * 4 + 3] = ((p ushr 24) and 0xff).toByte()
    }
    bitmap.installPixels(bytes)
    return bitmap.asComposeImageBitmap()
}
