package app.pocketkit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.pocketkit.files.FileKind
import app.pocketkit.files.formatBytes
import app.pocketkit.registry.ToolInfo
import app.pocketkit.storage.SaveFolder
import app.pocketkit.storage.SaveKind
import app.pocketkit.storage.Theme
import app.pocketkit.ui.components.Banner
import app.pocketkit.ui.components.ButtonKind
import app.pocketkit.ui.components.CategoryIconTile
import app.pocketkit.ui.components.CheckSquare
import app.pocketkit.ui.components.Overline
import app.pocketkit.ui.components.PkButton
import app.pocketkit.ui.components.PkCard
import app.pocketkit.ui.components.PkDialog
import app.pocketkit.ui.components.PkSheet
import app.pocketkit.ui.components.PkSwitch
import app.pocketkit.ui.components.SegmentedControl
import app.pocketkit.ui.components.SettingsGroup
import app.pocketkit.ui.components.SettingsRow
import app.pocketkit.ui.components.ToolTopBar
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.platform.rememberFolderPicker
import app.pocketkit.ui.theme.Pk
import kotlinx.coroutines.launch

/** Tools offered in Android's text-selection menu (each has a matching entry in the manifest). */
val textSelectionCandidates = listOf("case-converter", "word-counter", "base64", "url-encoder", "html-entities", "remove-extra-spaces", "sort-lines", "json-formatter")

@Composable
fun SettingsScreen(
    graph: AppGraph,
    onBack: (() -> Unit)?,
    onSaveLocations: () -> Unit,
    onAbout: () -> Unit,
    onTileChooser: () -> Unit,
    onFavourites: () -> Unit,
) {
    val store by graph.state.collectAsState()
    val settings = store.settings
    val scope = rememberCoroutineScope()
    var themeSheet by remember { mutableStateOf(false) }
    var textSheet by remember { mutableStateOf(false) }
    var clearDialog by remember { mutableStateOf(false) }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var refresh by remember { mutableStateOf(0) }
    LaunchedEffect(refresh) { cacheBytes = graph.files.cacheSizeBytes() }
    val textTools = settings.textSelectionTools.mapNotNull { graph.directory[it] }
    val tileTool = graph.directory[settings.tileToolId]

    Column(Modifier.fillMaxSize().background(Pk.colors.paper)) {
        ToolTopBar("Settings", null, onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            SettingsGroup("Look") {
                SettingsRow(PkIcons.Moon, "Theme", when (settings.theme) { Theme.System -> "Follow the system"; Theme.Light -> "Light"; Theme.Dark -> "Dark" }, { themeSheet = true })
            }
            SettingsGroup("Saving") {
                SettingsRow(PkIcons.Folder, "Save locations", saveSummary(settings.saveFolders), onSaveLocations)
                SettingsRow(
                    PkIcons.Download, "Ask where to save", "Every time you press Save",
                    onClick = { scope.launch { graph.store.updateSettings { it.copy(askWhereToSave = !it.askWhereToSave) } } },
                    trailing = { PkSwitch(settings.askWhereToSave, { v -> scope.launch { graph.store.updateSettings { it.copy(askWhereToSave = v) } } }, "Ask where to save") },
                )
            }
            SettingsGroup("In other apps") {
                SettingsRow(PkIcons.TextT, "Text selection menu", textTools.joinToString(", ") { shortTextLabel(it) }.ifEmpty { "Off" }, { textSheet = true })
                SettingsRow(PkIcons.Phone, "App icon shortcuts", "Your top 4 favourites", onFavourites)
                SettingsRow(PkIcons.ToggleTile, "Quick Settings tile", tileTool?.let { "Opens ${it.name}" } ?: "Choose a tool", onTileChooser)
            }
            SettingsGroup("Storage") {
                SettingsRow(
                    PkIcons.Database, "Temporary files", "${formatBytes(cacheBytes)} · cleared every time the app starts",
                    onClick = null,
                    trailing = { PkButton("Clear", { clearDialog = true }, kind = ButtonKind.Text, enabled = cacheBytes > 0) },
                )
            }
            SettingsGroup("Privacy and about") {
                SettingsRow(PkIcons.WifiOff, "No internet access", "Pocketkit can't connect to anything", onClick = null, trailing = { Icon(PkIcons.ShieldCheck, contentDescription = null, tint = Pk.colors.success, modifier = Modifier.size(22.dp)) })
                SettingsRow(PkIcons.Info, "About Pocketkit", "Version ${graph.platform.appVersion} · licences", onAbout)
            }
        }
    }

    if (themeSheet) {
        PkSheet(onDismiss = { themeSheet = false }) {
            Text("Theme", style = Pk.type.sheetTitle, color = Pk.colors.ink)
            SegmentedControl(
                listOf(Theme.System to "System", Theme.Light to "Light", Theme.Dark to "Dark"),
                settings.theme,
                { t -> scope.launch { graph.store.updateSettings { it.copy(theme = t) } } },
                Pk.colors.accent,
            )
            Text("System follows your phone, including its dark-mode schedule.", style = Pk.type.caption, color = Pk.colors.ink3)
        }
    }
    if (textSheet) {
        TextSelectionSheet(graph, settings.textSelectionTools, onDismiss = { textSheet = false })
    }
    if (clearDialog) {
        PkDialog(
            title = "Clear ${formatBytes(cacheBytes)} of temporary files?",
            body = "These are copies of files you opened in tools. Your favourites, recent list and settings stay as they are.",
            onDismiss = { clearDialog = false },
            dismiss = { PkButton("Cancel", { clearDialog = false }, kind = ButtonKind.Text) },
            confirm = {
                PkButton("Clear", {
                    scope.launch { graph.files.clearCache(); refresh++ }
                    clearDialog = false
                }, icon = PkIcons.Trash)
            },
        )
    }
}

private fun shortTextLabel(tool: ToolInfo): String = when (tool.id) {
    "case-converter" -> "Change case"
    "word-counter" -> "Count words"
    "base64" -> "Base64"
    "url-encoder" -> "URL encode"
    "html-entities" -> "HTML escape"
    "remove-extra-spaces" -> "Clean spaces"
    "sort-lines" -> "Sort lines"
    "json-formatter" -> "Format JSON"
    else -> tool.name
}

private fun saveSummary(folders: Map<SaveKind, SaveFolder>): String =
    if (folders.isEmpty()) "Pictures, Documents and Movies / Pocketkit" else "${folders.size} folder${if (folders.size == 1) "" else "s"} chosen, the rest / Pocketkit"

@Composable
private fun TextSelectionSheet(graph: AppGraph, selected: List<String>, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    val candidates = textSelectionCandidates.mapNotNull { graph.directory[it] }
    PkSheet(onDismiss = onDismiss) {
        Text("Text selection menu", style = Pk.type.sheetTitle, color = Pk.colors.ink)
        Text("Select text in any app and these tools appear in its menu. Choose up to three.", style = Pk.type.body15, color = Pk.colors.ink2)
        Column {
            candidates.forEach { tool ->
                val checked = tool.id in selected
                val canAdd = checked || selected.size < 3
                Row(
                    Modifier.fillMaxWidth().defaultMinSize(minHeight = 56.dp).clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = canAdd, role = Role.Checkbox) {
                            val next = if (checked) selected - tool.id else selected + tool.id
                            scope.launch { graph.store.updateSettings { it.copy(textSelectionTools = next) } }
                            graph.platform.applyTextSelectionTools(next)
                        }.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    CheckSquare(checked)
                    CategoryIconTile(tool.category, size = 36.dp, radius = 12.dp, iconSize = 18.dp)
                    Column(Modifier.weight(1f)) {
                        Text(shortTextLabel(tool), style = Pk.type.rowTitle, color = if (canAdd) Pk.colors.ink else Pk.colors.ink3)
                        Text(tool.name, style = Pk.type.caption, color = Pk.colors.ink3)
                    }
                }
            }
        }
    }
}

/** Where Save puts each kind of file; pick a folder once and it's remembered. */
@Composable
fun SaveLocationsScreen(graph: AppGraph, onBack: () -> Unit) {
    val store by graph.state.collectAsState()
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf<SaveKind?>(null) }
    val picker = rememberFolderPicker { uri, label ->
        val kind = picking ?: return@rememberFolderPicker
        scope.launch { graph.store.updateSettings { it.copy(saveFolders = it.saveFolders + (kind to SaveFolder(uri, label))) } }
    }
    val kinds = listOf(
        Triple(SaveKind.Images, "Photos and images", FileKind.Images),
        Triple(SaveKind.Documents, "PDFs and documents", FileKind.Documents),
        Triple(SaveKind.Media, "Video and audio", FileKind.Media),
        Triple(SaveKind.Other, "Everything else", FileKind.Other),
    )
    Column(Modifier.fillMaxSize().background(Pk.colors.paper)) {
        ToolTopBar("Save locations", null, onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Text("Where Save puts each kind of file. Pick a folder once and Pocketkit remembers it.", style = Pk.type.body15, color = Pk.colors.ink2)
            PkCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp), spacing = 0.dp) {
                kinds.forEach { (kind, title, fileKind) ->
                    val chosen = store.settings.saveFolders[kind]
                    SettingsRow(
                        when (kind) { SaveKind.Images -> PkIcons.Image; SaveKind.Documents -> PkIcons.FileText; SaveKind.Media -> PkIcons.Video; SaveKind.Other -> PkIcons.Folder },
                        title, chosen?.label ?: fileKind.defaultLabel,
                        onClick = null,
                        trailing = {
                            Row {
                                if (chosen != null) PkButton("Reset", { scope.launch { graph.store.updateSettings { it.copy(saveFolders = it.saveFolders - kind) } } }, kind = ButtonKind.Text, tone = Pk.colors.ink3)
                                PkButton("Change", { picking = kind; picker.launch() }, kind = ButtonKind.Text)
                            }
                        },
                    )
                }
            }
            PkCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp), spacing = 0.dp) {
                SettingsRow(
                    PkIcons.Download, "Ask every time", "Show the save sheet when you press Save",
                    onClick = null,
                    trailing = { PkSwitch(store.settings.askWhereToSave, { v -> scope.launch { graph.store.updateSettings { it.copy(askWhereToSave = v) } } }, "Ask every time") },
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(PkIcons.Info, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(16.dp))
                Text("Photos and videos also show up in your gallery.", style = Pk.type.caption, color = Pk.colors.ink3)
            }
        }
    }
}

@Composable
fun AboutScreen(graph: AppGraph, onBack: () -> Unit) {
    var licences by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().background(Pk.colors.paper)) {
        ToolTopBar("About", null, onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(72.dp).clip(RoundedCornerShape(22.dp)).background(Pk.colors.accent), contentAlignment = Alignment.Center) {
                    Icon(PkIcons.Logo, contentDescription = null, tint = Pk.colors.onAccent, modifier = Modifier.size(40.dp))
                }
                Text("Pocketkit", style = Pk.type.displayLarge, color = Pk.colors.ink)
                Text("Version ${graph.platform.appVersion} · personal build · ${toolCount(graph.directory.totalCount)} so far", style = Pk.type.caption, color = Pk.colors.ink3)
            }
            Banner(PkIcons.WifiOff, "No internet access", "Pocketkit is built without Android's internet permission, so it can't send anything anywhere, even if it wanted to.", Pk.colors.success.copy(alpha = 0.12f), Pk.colors.success)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Overline("Kept on this phone")
                listOf("Favourites and recent tools", "Your settings", "Names and sizes of files you saved (not the files)").forEach {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(PkIcons.Check, contentDescription = null, tint = Pk.colors.success, modifier = Modifier.size(18.dp))
                        Text(it, style = Pk.type.body15, color = Pk.colors.ink2)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Overline("Where the tools come from")
                Text(
                    "Pocketkit rebuilds the tools from Jellykit, a free browser toolkit, as native code for personal use. It isn't made by or connected to Jellykit.",
                    style = Pk.type.body15, color = Pk.colors.ink2,
                )
            }
            PkCard(padding = PaddingValues(horizontal = 18.dp, vertical = 4.dp), spacing = 0.dp) {
                SettingsRow(PkIcons.FileText, "Open-source licences", "Kotlin, Compose Multiplatform, AndroidX and more", { licences = true })
            }
        }
    }
    if (licences) {
        PkSheet(onDismiss = { licences = false }) {
            Text("Open-source licences", style = Pk.type.sheetTitle, color = Pk.colors.ink)
            openSourceLicences.forEach { (name, licence) ->
                Column {
                    Text(name, style = Pk.type.rowTitle, color = Pk.colors.ink)
                    Text(licence, style = Pk.type.caption, color = Pk.colors.ink3)
                }
            }
        }
    }
}

private val openSourceLicences = listOf(
    "Kotlin, kotlinx.coroutines, kotlinx.serialization" to "Apache License 2.0 · JetBrains",
    "Compose Multiplatform" to "Apache License 2.0 · JetBrains and Google",
    "AndroidX (Activity, Core, DataStore, Glance, Lifecycle, Navigation)" to "Apache License 2.0 · Google",
    "Okio" to "Apache License 2.0 · Square",
    "Bricolage Grotesque, Figtree, JetBrains Mono" to "SIL Open Font License 1.1",
    "QR code encoder (port of qrcode-generator by Kazuhiko Arase)" to "MIT License",
    "log2 (port of FreeBSD e_log2.c)" to "Copyright Sun Microsystems, freely distributable",
)

/** Choose the tool the Quick Settings tile opens. Favourites first. */
@Composable
fun TileChooserScreen(graph: AppGraph, onBack: () -> Unit) {
    val store by graph.state.collectAsState()
    val scope = rememberCoroutineScope()
    val favourites = store.favourites.mapNotNull { graph.directory[it] }
    val rest = graph.directory.available.filter { it.id !in store.favourites }
    val current = store.settings.tileToolId
    Column(Modifier.fillMaxSize().background(Pk.colors.paper)) {
        ToolTopBar("Quick Settings tile", null, onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Choose the tool the tile opens. Favourites are listed first.", style = Pk.type.body15, color = Pk.colors.ink2)
            if (graph.platform.canRequestTile) {
                PkButton("Add the tile to Quick Settings", { graph.directory[current]?.let(graph.platform::requestAddTile) }, Modifier.fillMaxWidth(), icon = PkIcons.Plus, kind = ButtonKind.Tonal)
            }
            if (favourites.isNotEmpty()) Overline("Favourites")
            favourites.forEach { tool -> TileOption(tool, tool.id == current) { pick(scope, graph, tool) } }
            Overline("All tools")
            rest.forEach { tool -> TileOption(tool, tool.id == current) { pick(scope, graph, tool) } }
        }
    }
}

private fun pick(scope: kotlinx.coroutines.CoroutineScope, graph: AppGraph, tool: ToolInfo) {
    scope.launch { graph.store.updateSettings { it.copy(tileToolId = tool.id) } }
    graph.platform.onTileToolChanged(tool)
}

@Composable
private fun TileOption(tool: ToolInfo, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 60.dp).clip(RoundedCornerShape(16.dp))
            .background(if (selected) Pk.colors.accentTint else Pk.colors.paper)
            .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CategoryIconTile(tool.category, size = 40.dp, radius = 13.dp, iconSize = 20.dp)
        Text(tool.name, style = Pk.type.rowTitle, color = Pk.colors.ink, modifier = Modifier.weight(1f))
        app.pocketkit.ui.components.RadioDot(selected)
    }
}
