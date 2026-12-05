package app.pocketkit.ui.platform

import androidx.compose.ui.graphics.ImageBitmap
import app.pocketkit.engine.RasterImage

/** Turns engine pixels into something Compose can draw. */
expect fun RasterImage.toImageBitmap(): ImageBitmap
