package app.pocketkit.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pocketkit.files.IncomingFile
import app.pocketkit.files.formatBytes
import app.pocketkit.registry.ToolInfo
import app.pocketkit.ui.components.ButtonKind
import app.pocketkit.ui.components.CategoryIconTile
import app.pocketkit.ui.components.Overline
import app.pocketkit.ui.components.PkButton
import app.pocketkit.ui.components.PkCard
import app.pocketkit.ui.components.StatusPill
import app.pocketkit.ui.components.ToolTopBar
import app.pocketkit.ui.data.AppGraph
import app.pocketkit.ui.data.PendingInput
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.theme.Pk

/**
 * A file shared or opened from another app: the tools that accept it, best match first.
 * An unsupported type gets the tools that work with any file.
 */
@Composable
fun OpenWithScreen(graph: AppGraph, inputId: String, onBack: () -> Unit, onOpenTool: (ToolInfo, String) -> Unit) {
    val pending = remember(inputId) { graph.peek(inputId) }
    var files by remember { mutableStateOf<List<IncomingFile>?>(null) }
    var showAll by remember { mutableStateOf(false) }
    LaunchedEffect(inputId) {
        files = when (pending) {
            is PendingInput.Uris -> runCatching { graph.files.describe(pending.uris) }.getOrDefault(emptyList())
            // Shared text is matched like a plain-text file.
            is PendingInput.Text -> sniffText(pending.text).let { (mime, ext) ->
                listOf(IncomingFile("", sharedTextTitle(pending.text), mime, pending.text.length.toLong(), ext))
            }
            null -> emptyList()
        }
    }
    val incoming = files
    val matches = remember(incoming) {
        val found = incoming?.let { list ->
            graph.directory.forFiles(list.map { it.mimeType }, list.map { it.extension }) { tool -> graph.engineFor(tool)?.spec(tool.preset)?.input }
        } ?: emptyList()
        val text = (pending as? PendingInput.Text)?.text
        if (text == null) found else rankForText(found, text)
    }
    val anyFile = remember { graph.directory.forAnyFile() }

    fun open(tool: ToolInfo) {
        // Each tool gets its own copy of the input, so going back and choosing another tool still works.
        val id = graph.park(pending ?: PendingInput.Uris(emptyList()))
        onOpenTool(tool, id)
    }

    Column(Modifier.fillMaxSize().background(Pk.colors.paper)) {
        ToolTopBar("Open with Pocketkit", null, onBack)
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            if (incoming == null) return@Column
            FileHeader(incoming)
            if (matches.isEmpty()) {
                val ext = incoming.firstOrNull()?.extension?.uppercase().orEmpty()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (ext.isNotEmpty()) "No tool opens .$ext files yet" else "No tool opens this file yet", style = Pk.type.sheetTitle, color = Pk.colors.ink)
                    Text(
                        if (anyFile.isNotEmpty()) "Pocketkit can't read what's inside this file. These tools work with any file:" else "Pocketkit can't read what's inside this file yet. More tools arrive with each update.",
                        style = Pk.type.body15, color = Pk.colors.ink2,
                    )
                }
                anyFile.forEach { MatchRow(it, best = false) { open(it) } }
                PkButton("Close", onBack, Modifier.fillMaxWidth(), kind = ButtonKind.Outline)
            } else {
                Overline(
                    when {
                        pending is PendingInput.Text -> "Best for this text"
                        incoming.size > 1 -> "Best for these files"
                        else -> "Best for this file"
                    },
                )
                val top = if (showAll) matches else matches.take(4)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    top.forEachIndexed { i, tool -> MatchRow(tool, best = i == 0) { open(tool) } }
                }
                if (matches.size > 4 && !showAll) {
                    Row(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button) { showAll = true }.padding(vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("All ${matches.size} tools that open ${kindName(incoming)}", style = Pk.type.link.copy(fontSize = Pk.type.rowTitle.fontSize), color = Pk.colors.accent, modifier = Modifier.weight(1f))
                        Icon(PkIcons.ChevronRight, contentDescription = null, tint = Pk.colors.accent, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(PkIcons.Lock, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(16.dp))
                Text("Pocketkit works on a private copy and deletes it when you're done.", style = Pk.type.caption, color = Pk.colors.ink3)
            }
        }
    }
}

/** What kind of text this looks like, as a MIME type and extension, so file-type tools (CSV, JSON) match it. */
internal fun sniffText(text: String): Pair<String, String> {
    val t = text.trim()
    val lines = t.lines().filter { it.isNotBlank() }
    return when {
        (t.startsWith("{") && t.endsWith("}")) || (t.startsWith("[") && t.endsWith("]")) -> "application/json" to "json"
        lines.size >= 2 && lines.take(6).map { l -> l.count { it == ',' } }.let { c -> c.first() > 0 && c.all { it == c.first() } } -> "text/csv" to "csv"
        lines.size >= 2 && lines.take(6).map { l -> l.count { it == '\t' } }.let { c -> c.first() > 0 && c.all { it == c.first() } } -> "text/tab-separated-values" to "tsv"
        t.startsWith("<") && t.endsWith(">") -> "application/xml" to "xml"
        Regex("^(#{1,6} |[-*] |\\d+\\. |> )", RegexOption.MULTILINE).containsMatchIn(t) -> "text/markdown" to "md"
        else -> "text/plain" to "txt"
    }
}

/** Puts the tools that fit what the shared text looks like first: JSON, CSV, Base64, encoded URLs, a link, or prose. */
internal fun rankForText(tools: List<ToolInfo>, text: String): List<ToolInfo> {
    val t = text.trim()
    val preferred = mutableListOf<String>()
    val looksJson = (t.startsWith("{") && t.endsWith("}")) || (t.startsWith("[") && t.endsWith("]"))
    val lines = t.lines()
    val looksCsv = lines.size >= 2 && lines.take(5).map { it.count { c -> c == ',' } }.let { counts -> counts.first() > 0 && counts.all { it == counts.first() } }
    val looksBase64 = t.length >= 8 && !t.contains(' ') && t.length % 4 == 0 && Regex("^[A-Za-z0-9+/]+=*$").matches(t)
    val looksUrlEncoded = Regex("%[0-9A-Fa-f]{2}").containsMatchIn(t)
    val looksEntities = Regex("&(#\\d+|[a-z]+);").containsMatchIn(t)
    val looksLink = Regex("^(https?://|www\\.)\\S+$").matches(t)
    if (looksJson) preferred += listOf("json-formatter", "json-validator", "json-viewer")
    if (looksCsv) preferred += listOf("csv-studio", "csv-analyzer", "csv-cleaner")
    if (looksBase64) preferred += "base64-decode"
    if (looksUrlEncoded) preferred += "url-decoder"
    if (looksEntities) preferred += "html-decode"
    if (looksLink) preferred += listOf("qr-generator", "url-encoder")
    if (sniffText(t).second == "md") preferred += listOf("markdown-preview", "markdown-editor")
    preferred += listOf("word-counter", "case-converter", "character-counter", "qr-generator", "remove-extra-spaces", "sort-lines", "base64", "url-encoder")
    // Decoders only make sense for text that looks encoded.
    val decoders = setOf("base64-decode", "url-decoder", "html-decode")
    val order = preferred.withIndex().associate { (i, id) -> id to i }
    return tools.sortedWith(
        compareBy<ToolInfo> { order[it.id] ?: Int.MAX_VALUE }
            .thenBy { if (it.id in decoders && order[it.id] == null) 1 else 0 },
    )
}

private fun sharedTextTitle(text: String): String {
    val firstLine = text.trim().lineSequence().firstOrNull().orEmpty()
    return "“" + (if (firstLine.length > 60) firstLine.take(57) + "…" else firstLine) + "”"
}

private fun kindName(files: List<IncomingFile>): String {
    if (files.singleOrNull()?.uri == "") return "text"
    val ext = files.map { it.extension.uppercase() }.distinct()
    return if (ext.size == 1 && ext.first().isNotEmpty()) "${ext.first()} files" else "these files"
}

@Composable
private fun FileHeader(files: List<IncomingFile>) {
    PkCard(padding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(14.dp)).background(Pk.colors.surface2), contentAlignment = Alignment.Center) {
                val ext = files.singleOrNull()?.extension?.uppercase()
                if (ext != null && ext.length in 1..4) Text(".$ext", style = Pk.type.small.copy(fontWeight = FontWeight.ExtraBold), color = Pk.colors.ink2)
                else Icon(PkIcons.File, contentDescription = null, tint = Pk.colors.ink2, modifier = Modifier.size(26.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                val total = files.sumOf { it.sizeBytes.coerceAtLeast(0) }
                if (files.size == 1) {
                    Text(files.first().name, style = Pk.type.rowTitle.copy(fontWeight = FontWeight.Bold), color = Pk.colors.ink, maxLines = 2)
                    val shared = files.first().uri == ""
                    Text(
                        when {
                            shared -> "Shared text · ${total} characters"
                            total > 0 -> formatBytes(total)
                            else -> files.first().mimeType
                        },
                        style = Pk.type.caption, color = Pk.colors.ink3,
                    )
                } else {
                    Text("${files.size} files", style = Pk.type.rowTitle.copy(fontWeight = FontWeight.Bold), color = Pk.colors.ink)
                    Text(listOf(formatBytes(total), files.map { it.extension.uppercase() }.distinct().joinToString(" and ")).joinToString(" · "), style = Pk.type.caption, color = Pk.colors.ink3)
                }
            }
        }
    }
}

@Composable
private fun MatchRow(tool: ToolInfo, best: Boolean, onClick: () -> Unit) {
    val colors = Pk.category(tool.category)
    val shape = RoundedCornerShape(20.dp)
    Row(
        Modifier.fillMaxWidth().defaultMinSize(minHeight = 72.dp).clip(shape)
            .background(if (best) colors.tint else Pk.colors.surface)
            .border(if (best) 2.dp else 1.dp, if (best) colors.tone else Pk.colors.line, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        CategoryIconTile(tool.category, solid = best)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (best) StatusPill("Best match", colors.tone)
            Text(tool.name, style = Pk.type.rowTitle.copy(fontWeight = FontWeight.Bold), color = Pk.colors.ink)
            Text(tool.description, style = Pk.type.caption, color = Pk.colors.ink2)
        }
        Icon(PkIcons.ChevronRight, contentDescription = null, tint = Pk.colors.ink3, modifier = Modifier.size(20.dp))
    }
}
