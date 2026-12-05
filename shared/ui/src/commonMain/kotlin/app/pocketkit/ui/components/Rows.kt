package app.pocketkit.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.pocketkit.registry.ToolInfo
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.icons.icon
import app.pocketkit.ui.theme.Pk

/**
 * A tool in a list: category tile, name, a short line, and a star to favourite it.
 * Tap opens the tool; long-press opens its details sheet.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ToolRow(
    tool: ToolInfo,
    subtitle: String = tool.description,
    isFavourite: Boolean,
    onOpen: () -> Unit,
    onToggleFavourite: () -> Unit,
    onLongPress: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    title: AnnotatedString = AnnotatedString(tool.name),
    subtitleTone: Color? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = 64.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                .combinedClickable(role = Role.Button, onClick = onOpen, onLongClick = onLongPress, onLongClickLabel = "Details")
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            CategoryIconTile(tool.category)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(title, style = Pk.type.rowTitle, color = Pk.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = Pk.type.caption, color = subtitleTone ?: Pk.colors.ink3, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        FavouriteStar(tool.name, isFavourite, onToggleFavourite, size = 44)
    }
}

@Composable
fun FavouriteStar(toolName: String, isFavourite: Boolean, onToggle: () -> Unit, size: Int = 48) {
    PkIconButton(
        icon = if (isFavourite) PkIcons.StarFilled else PkIcons.Star,
        contentDescription = if (isFavourite) "Remove from favourites: $toolName" else "Add to favourites: $toolName",
        onClick = onToggle,
        tint = if (isFavourite) Pk.colors.ink else Pk.colors.ink3,
        size = size.dp,
    )
}

/** Tool name with the searched words highlighted in the category tone. */
@Composable
fun highlighted(name: String, tokens: List<String>, tone: Color): AnnotatedString = buildAnnotatedString {
    val lower = name.lowercase()
    val marks = BooleanArray(name.length)
    for (token in tokens) {
        var start = 0
        while (true) {
            val i = lower.indexOf(token, start)
            if (i < 0) break
            val atWordStart = i == 0 || !lower[i - 1].isLetterOrDigit()
            if (atWordStart) for (k in i until minOf(name.length, i + token.length)) marks[k] = true
            start = i + 1
        }
    }
    var i = 0
    while (i < name.length) {
        val mark = marks[i]
        var j = i
        while (j < name.length && marks[j] == mark) j++
        if (mark) withStyle(SpanStyle(color = tone, fontWeight = FontWeight.Bold)) { append(name.substring(i, j)) } else append(name.substring(i, j))
        i = j
    }
}

/** A settings row: icon, title, subtitle, and a chevron or any trailing control. */
@Composable
fun SettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = { Icon(PkIcons.ChevronRight, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(20.dp)) },
    iconTint: Color = Pk.colors.ink2,
) {
    Row(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 60.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Pk.type.rowTitle, color = Pk.colors.ink)
            if (subtitle != null) Text(subtitle, style = Pk.type.caption, color = Pk.colors.ink3)
        }
        trailing?.invoke()
    }
}

/** A white group card holding settings rows, 24 px corners, 18 px side padding. */
@Composable
fun SettingsGroup(title: String?, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (title != null) Overline(title)
        PkCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp), spacing = 0.dp, content = content)
    }
}

/** A row in a sheet: icon, title, subtitle; the whole row is the button. */
@Composable
fun SheetActionRow(icon: ImageVector, title: String, subtitle: String?, onClick: () -> Unit, tint: Color = Pk.colors.ink) {
    Row(
        modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = Pk.type.rowTitle, color = Pk.colors.ink)
            if (subtitle != null) Text(subtitle, style = Pk.type.caption, color = Pk.colors.ink3)
        }
    }
}

/** A section heading with an optional link on the right ("Favourites · Edit"). */
@Composable
fun SectionHeader(title: String, action: String? = null, onAction: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = Pk.type.section, color = Pk.colors.ink, modifier = Modifier.weight(1f))
        if (action != null && onAction != null) PkLink(action, onAction)
    }
}

/** A tool tile big enough for the thumb: tint background, solid icon square, name and category. */
@Composable
fun FavouriteTile(tool: ToolInfo, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Pk.category(tool.category)
    val shape = RoundedCornerShape(24.dp)
    Column(
        modifier = modifier.height(108.dp).clip(shape).background(colors.tint).clickable(role = Role.Button, onClick = onClick).padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(colors.tone), contentAlignment = Alignment.Center) {
            Icon(tool.category.icon, contentDescription = null, tint = colors.onTone, modifier = Modifier.size(22.dp))
        }
        Column {
            Text(tool.name, style = Pk.type.bodyStrong.copy(lineHeight = Pk.type.bodyStrong.fontSize * 1.2), color = Pk.colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(tool.category.label, style = Pk.type.small, color = colors.tone)
        }
    }
}
