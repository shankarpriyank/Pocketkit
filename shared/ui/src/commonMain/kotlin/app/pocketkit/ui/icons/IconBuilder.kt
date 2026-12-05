package app.pocketkit.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import app.pocketkit.registry.Category

/** One path of a 24×24 stroke icon. */
internal class Seg(val pathData: String, val filled: Boolean = false)

/** Builds a 24×24 icon with 2px round strokes, tinted by `Icon(tint = ...)`. */
internal fun strokeIcon(name: String, vararg segs: Seg): ImageVector {
    val builder = ImageVector.Builder(name = name, defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
    for (seg in segs) {
        builder.addPath(
            pathData = addPathNodes(seg.pathData),
            fill = if (seg.filled) SolidColor(Color.Black) else null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        )
    }
    return builder.build()
}

/** Each category's icon, as on the foundations board. */
val Category.icon: ImageVector
    get() = when (this) {
        Category.Images -> PkIcons.Image
        Category.Pdf -> PkIcons.FileText
        Category.Developer -> PkIcons.Code
        Category.Text -> PkIcons.TextT
        Category.Data -> PkIcons.Table
        Category.Media -> PkIcons.PlayCircle
        Category.Utilities -> PkIcons.Calculator
        Category.Design -> PkIcons.Palette
        Category.Security -> PkIcons.Shield
        Category.Files -> PkIcons.Archive
        Category.Social -> PkIcons.MessageSquare
        Category.Business -> PkIcons.Briefcase
    }
