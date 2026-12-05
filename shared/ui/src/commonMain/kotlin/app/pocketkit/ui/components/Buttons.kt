package app.pocketkit.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pocketkit.ui.theme.Pk

enum class ButtonKind { Primary, Tonal, Outline, Text, Danger }

/**
 * The design's pill buttons: 48 px (56 px in the bottom action bar), bold, the main action filled
 * in the tool's category tone (or terracotta for app-wide actions).
 */
@Composable
fun PkButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    kind: ButtonKind = ButtonKind.Primary,
    tone: Color = Pk.colors.accent,
    tint: Color = Pk.colors.accentTint,
    onTone: Color = Pk.colors.onAccent,
    large: Boolean = false,
    enabled: Boolean = true,
) {
    val shape = RoundedCornerShape(999.dp)
    val height = if (large) 56.dp else 48.dp
    val (bg, fg) = when (kind) {
        ButtonKind.Primary -> tone to onTone
        ButtonKind.Tonal -> tint to tone
        ButtonKind.Outline -> Pk.colors.surface to Pk.colors.ink
        ButtonKind.Text -> Color.Transparent to tone
        ButtonKind.Danger -> Pk.colors.danger to (if (Pk.colors.isDark) Pk.colors.paper else Color.White)
    }
    var mod = modifier.defaultMinSize(minHeight = height)
    if (kind == ButtonKind.Primary || kind == ButtonKind.Danger) mod = mod.warmShadow(shape, 4.dp, Pk.colors.shadow)
    mod = mod.clip(shape).background(bg)
    if (kind == ButtonKind.Outline) mod = mod.border(1.dp, Pk.colors.line2, shape)
    mod = mod.clickable(enabled = enabled, role = Role.Button, onClick = onClick).alpha(if (enabled) 1f else 0.45f)
    Row(
        modifier = mod.padding(horizontal = if (kind == ButtonKind.Text) 12.dp else 24.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(20.dp))
        Text(text, style = if (large) Pk.type.buttonLarge else Pk.type.button, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A 48 px round icon button with a label for screen readers. */
@Composable
fun PkIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = Pk.colors.ink,
    size: Dp = 48.dp,
    iconSize: Dp = 24.dp,
    enabled: Boolean = true,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription }
            .alpha(if (enabled) 1f else 0.4f),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** Small bordered button used for Paste and Clear: 36 px, 12 px corners. */
@Composable
fun SmallButton(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier.height(36.dp).clip(shape).background(Pk.colors.surface).border(1.dp, Pk.colors.line, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = Pk.colors.ink2, modifier = Modifier.size(16.dp))
        Text(text, style = Pk.type.chip, color = Pk.colors.ink2)
    }
}

/** A text link in terracotta (or a tone), like "Edit", "See all", "Add more photos". */
@Composable
fun PkLink(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Pk.colors.ink, icon: ImageVector? = null) {
    Row(
        modifier = modifier.defaultMinSize(minHeight = 40.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
        Text(text, style = Pk.type.link, color = color)
    }
}

/** The white bar pinned to the bottom of tool screens, holding the main action in thumb reach. */
@Composable
fun ActionBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Column(modifier.fillMaxWidth().warmShadow(RoundedCornerShape(0.dp), 10.dp, Pk.colors.shadow).background(Pk.colors.surface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Pk.colors.line))
        Row(
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}
