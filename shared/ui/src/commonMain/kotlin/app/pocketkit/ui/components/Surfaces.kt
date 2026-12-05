package app.pocketkit.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pocketkit.registry.Category
import app.pocketkit.ui.icons.icon
import app.pocketkit.ui.theme.Pk

/** The design's gentle warm shadow: 0 1px 2px + 0 4px 14px of warm brown at 10%. */
fun Modifier.warmShadow(shape: Shape, elevation: Dp = 6.dp, color: Color): Modifier =
    shadow(elevation = elevation, shape = shape, clip = false, ambientColor = color, spotColor = color)

/** Soft white card, 24 px corners, hairline border. */
@Composable
fun PkCard(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(18.dp),
    spacing: Dp = 16.dp,
    radius: Dp = 24.dp,
    background: Color = Pk.colors.surface,
    border: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(background)
            .then(if (border) Modifier.border(1.dp, Pk.colors.line, shape) else Modifier)
            .padding(padding),
        verticalArrangement = Arrangement.spacedBy(spacing),
        content = content,
    )
}

/** Uppercase card label: OPTIONS, MOST USED WORDS. */
@Composable
fun Overline(text: String, modifier: Modifier = Modifier, color: Color = Pk.colors.ink3) {
    Text(text.uppercase(), style = Pk.type.overline, color = color, modifier = modifier)
}

/** A rounded tile with a category's tint and its icon in the strong tone. */
@Composable
fun CategoryIconTile(
    category: Category,
    size: Dp = 44.dp,
    radius: Dp = 15.dp,
    iconSize: Dp = 22.dp,
    icon: ImageVector = category.icon,
    solid: Boolean = false,
) {
    val colors = Pk.category(category)
    Box(
        modifier = Modifier.size(size).clip(RoundedCornerShape(radius)).background(if (solid) colors.tone else colors.tint),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = if (solid) colors.onTone else colors.tone, modifier = Modifier.size(iconSize))
    }
}

/** A soft tinted banner with an icon: estimates, tips and warnings. */
@Composable
fun Banner(
    icon: ImageVector,
    title: String,
    body: String? = null,
    tint: Color,
    tone: Color,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(tint).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tone, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Pk.type.bodyStrong, color = Pk.colors.ink)
            if (body != null) Text(body, style = Pk.type.caption, color = Pk.colors.ink2)
        }
        trailing?.invoke()
    }
}

/** A small rounded status pill: Valid, Contains location, Failed. */
@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier.height(24.dp).clip(RoundedCornerShape(999.dp)).background(color.copy(alpha = 0.12f)).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = Pk.type.small.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold), color = color, maxLines = 1)
    }
}

/** The thin rule between option rows. */
@Composable
fun CardDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(2.dp).clip(RoundedCornerShape(2.dp)).background(Pk.colors.divider))
}
