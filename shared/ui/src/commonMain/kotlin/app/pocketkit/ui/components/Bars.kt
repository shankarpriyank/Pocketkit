package app.pocketkit.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.pocketkit.registry.Category
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.theme.Pk

/** Tool screen header: back, the tool's category tile and name, then actions (star, more). */
@Composable
fun ToolTopBar(
    title: String,
    category: Category?,
    onBack: (() -> Unit)?,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (onBack != null) PkIconButton(PkIcons.ArrowLeft, "Back", onBack) else Box(Modifier.width(12.dp))
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (category != null) CategoryIconTile(category, size = 32.dp, radius = 9.dp, iconSize = 17.dp)
            Text(title, style = Pk.type.screenTitle, color = Pk.colors.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        actions()
    }
}

/** A top-level page header: big title on the left, actions on the right. */
@Composable
fun PageHeader(title: String, actions: @Composable RowScope.() -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(start = 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = Pk.type.pageTitle, color = Pk.colors.ink, modifier = Modifier.weight(1f))
        actions()
    }
}

enum class Tab(val label: String, val icon: ImageVector) {
    Home("Home", PkIcons.Home),
    Browse("Browse", PkIcons.Grid),
    Favourites("Favourites", PkIcons.Star),
    Recent("Recent", PkIcons.Clock),
}

/** The bottom navigation: four tabs, the current one in a soft terracotta pill. */
@Composable
fun BottomNav(current: Tab?, onSelect: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Pk.colors.surface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Pk.colors.line))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = 12.dp)) {
            Tab.entries.forEach { tab ->
                val selected = tab == current
                Column(
                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(16.dp))
                        .clickable(role = Role.Tab) { onSelect(tab) }.semantics { this.selected = selected }.padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        Modifier.size(width = 60.dp, height = 32.dp).clip(CircleShape).background(if (selected) Pk.colors.accentTint else Pk.colors.surface),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            if (tab == Tab.Favourites && selected) PkIcons.StarFilled else tab.icon,
                            contentDescription = null,
                            tint = if (selected) Pk.colors.accent else Pk.colors.ink2,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    Text(
                        tab.label,
                        style = Pk.type.small.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                        color = if (selected) Pk.colors.ink else Pk.colors.ink2,
                    )
                }
            }
        }
    }
}

/** The navigation rail for tablets: the four tabs and Settings. */
@Composable
fun NavRail(current: Tab?, onSelect: (Tab) -> Unit, onSettings: () -> Unit, settingsSelected: Boolean) {
    Column(
        Modifier.fillMaxHeight().width(96.dp).background(Pk.colors.surface).statusBarsPadding().navigationBarsPadding().padding(vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(13.dp)).background(Pk.colors.accent),
            contentAlignment = Alignment.Center,
        ) { Icon(PkIcons.Logo, contentDescription = "Pocketkit", tint = Pk.colors.onAccent, modifier = Modifier.size(24.dp)) }
        Box(Modifier.height(8.dp))
        val items = Tab.entries.map { Triple(it.label, it.icon, it == current) to { onSelect(it) } } +
            (Triple("Settings", PkIcons.Settings, settingsSelected) to onSettings)
        items.forEach { (info, action) ->
            val (label, icon, selected) = info
            Column(
                Modifier.clip(RoundedCornerShape(16.dp)).clickable(role = Role.Tab, onClick = action).semantics { this.selected = selected }.padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    Modifier.size(width = 56.dp, height = 32.dp).clip(CircleShape).background(if (selected) Pk.colors.accentTint else Pk.colors.surface),
                    contentAlignment = Alignment.Center,
                ) { Icon(icon, contentDescription = null, tint = if (selected) Pk.colors.accent else Pk.colors.ink2, modifier = Modifier.size(22.dp)) }
                Text(label, style = Pk.type.small.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium), color = if (selected) Pk.colors.ink else Pk.colors.ink2)
            }
        }
    }
}
