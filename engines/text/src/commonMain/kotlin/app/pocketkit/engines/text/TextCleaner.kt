package app.pocketkit.engines.text

import app.pocketkit.engine.ChoiceItem
import app.pocketkit.engine.ChoiceStyle
import app.pocketkit.engine.Condition
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.JsNumbers
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.Preset
import app.pocketkit.engine.RandomSource
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.Summary
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolSpec
import app.pocketkit.engine.nextUInt32s
import app.pocketkit.engine.secureRandomSource
import app.pocketkit.engines.text.unicode.Collator
import app.pocketkit.engines.text.unicode.Unicode
import app.pocketkit.engines.text.unicode.charCount
import app.pocketkit.engines.text.unicode.cpAt

/** The site's text-cleaner operations and extractors. Ids are the site's `ops` and `kind` values. */
class TextCleaning(private val random: RandomSource) {

    data class Op(val id: String, val label: String, val group: String)
    data class Kind(val id: String, val label: String)

    companion object {
        /** In the order the site applies them. */
        val ops: List<Op> = listOf(
            Op("trimLines", "Trim spaces at the start and end of each line", "Whitespace"),
            Op("collapseSpaces", "Remove extra spaces", "Whitespace"),
            Op("removeEmptyLines", "Remove empty lines", "Lines"),
            Op("dedupeLines", "Remove duplicate lines", "Lines"),
            Op("dedupeLinesInsensitive", "Remove duplicates, ignoring case", "Lines"),
            Op("removeLineNumbers", "Remove line numbers at the start", "Lines"),
            Op("sortAsc", "Sort A to Z", "Order"),
            Op("sortDesc", "Sort Z to A", "Order"),
            Op("sortNatural", "Sort naturally (2 before 10)", "Order"),
            Op("sortLength", "Sort by length", "Order"),
            Op("reverseLines", "Reverse the order of lines", "Order"),
            Op("shuffleLines", "Shuffle lines", "Order"),
            Op("removeUrls", "Remove links", "Content"),
            Op("removeEmails", "Remove email addresses", "Content"),
            Op("stripHtml", "Remove HTML tags", "Content"),
            Op("smartQuotesToStraight", "Curly quotes to straight quotes", "Content"),
        )
        val kinds: List<Kind> = listOf(
            Kind("urls", "Links"),
            Kind("emails", "Email addresses"),
            Kind("hashtags", "Hashtags"),
            Kind("mentions", "Mentions"),
            Kind("numbers", "Numbers"),
            Kind("phones", "Phone numbers"),
        )
        val defaultOps: Set<String> = setOf("trimLines", "removeEmptyLines", "dedupeLines")

        /** Sort operations and shuffle exclude each other on the site. */
        val orderOps: List<String> = listOf("sortAsc", "sortDesc", "sortNatural", "sortLength", "shuffleLines")

        // JS regexes translated for Kotlin: \s and \b spelled out the way JavaScript defines them (ASCII \b).
        private const val WS = JsText.WHITESPACE_CLASS
        private const val B = "(?:(?<=[A-Za-z0-9_])(?![A-Za-z0-9_])|(?<![A-Za-z0-9_])(?=[A-Za-z0-9_]))"
        internal val urlRegex = Regex("$B(?:https?://|www\\.)[^$WS<>\"'`)\\]]+[^$WS<>\"'`)\\].,;:!?]", RegexOption.IGNORE_CASE)
        internal val emailRegex = Regex("$B[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$B")
        private val mentionRegex = Regex("(?<![A-Za-z0-9_@])@[A-Za-z0-9_](?:[A-Za-z0-9_.]*[A-Za-z0-9_])?(?![A-Za-z0-9_@.]*\\.[A-Za-z]{2,})")
        private val numberRegex = Regex("-?$B[0-9]{1,3}(?:[,$WS][0-9]{3})*(?:\\.[0-9]+)?$B|-?$B[0-9]+(?:\\.[0-9]+)?$B")
        private val phoneRegex = Regex("\\+?[0-9][0-9$WS().-]{7,}[0-9]")
        private val lineNumberRegex = Regex("^[$WS]*[0-9]+[.):\\]]?[$WS]+")
        private val scriptStyleRegex = Regex("<(script|style)[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE)
        private val tagRegex = Regex("<[^>]+>")

        private val base = Collator(Collator.Strength.Base)
        private val natural = Collator(Collator.Strength.Base, numeric = true)
    }

    /** Clean mode: applies the selected operations in the site's order. */
    fun clean(text: String, selected: Set<String>): String {
        var r = text
        for (op in ops) if (op.id in selected) r = apply(op.id, r)
        return r
    }

    private inline fun perLine(text: String, transform: (List<String>) -> List<String>): String =
        transform(JsText.splitLines(text)).joinToString("\n")

    fun apply(op: String, text: String): String = when (op) {
        "trimLines" -> perLine(text) { lines -> lines.map { JsText.trim(it) } }
        "collapseSpaces" -> collapseSpaces(text)
        "removeEmptyLines" -> perLine(text) { lines -> lines.filter { JsText.trim(it).isNotEmpty() } }
        "dedupeLines" -> perLine(text) { lines -> lines.distinct() }
        "dedupeLinesInsensitive" -> perLine(text) { lines -> lines.distinctBy { JsText.trim(it.lowercase()) } }
        "removeLineNumbers" -> perLine(text) { lines -> lines.map { lineNumberRegex.replaceFirst(it, "") } }
        "sortAsc" -> perLine(text) { lines -> lines.sortedWith(base) }
        "sortDesc" -> perLine(text) { lines -> lines.sortedWith { a, b -> base.compare(b, a) } }
        "sortNatural" -> perLine(text) { lines -> lines.sortedWith(natural) }
        "sortLength" -> perLine(text) { lines -> lines.sortedWith { a, b -> if (a.length != b.length) a.length - b.length else base.compare(a, b) } }
        "reverseLines" -> perLine(text) { lines -> lines.reversed() }
        "shuffleLines" -> perLine(text) { lines -> shuffle(lines) }
        "removeUrls" -> urlRegex.replace(text, "")
        "removeEmails" -> emailRegex.replace(text, "")
        "stripHtml" -> tagRegex.replace(scriptStyleRegex.replace(text, ""), "")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
        "smartQuotesToStraight" -> buildString(text.length) {
            for (c in text) when (c) {
                '‘', '’', '‚', '′' -> append('\'')
                '“', '”', '„', '″' -> append('"')
                '…' -> append("...")
                '–', '—' -> append('-')
                else -> append(c)
            }
        }
        else -> text
    }

    /** Fisher–Yates from the end with one random 32-bit value per line, as the site does. */
    private fun shuffle(lines: List<String>): List<String> {
        val t = lines.toMutableList()
        val r = random.nextUInt32s(t.size)
        for (e in t.size - 1 downTo 1) {
            val n = (r[e] % (e + 1)).toInt()
            val tmp = t[e]
            t[e] = t[n]
            t[n] = tmp
        }
        return t
    }

    private fun isLineTerminator(c: Char) = c == '\n' || c == '\r' || c == ' ' || c == ' '

    /** `.replace(/[^\S\r\n]+/g, " ").replace(/ +$/gm, "").replace(/^ +/gm, e => e.length > 1 ? "" : e)` */
    private fun collapseSpaces(text: String): String {
        val a = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (JsText.isWhitespace(c) && c != '\r' && c != '\n') {
                while (i < text.length && JsText.isWhitespace(text[i]) && text[i] != '\r' && text[i] != '\n') i++
                a.append(' ')
            } else {
                a.append(c)
                i++
            }
        }
        // Spaces before a line end or the end of the text go.
        val b = StringBuilder(a.length)
        i = 0
        while (i < a.length) {
            if (a[i] == ' ') {
                var j = i
                while (j < a.length && a[j] == ' ') j++
                if (j < a.length && !isLineTerminator(a[j])) b.append(a, i, j)
                i = j
            } else {
                b.append(a[i++])
            }
        }
        // More than one space at a line start goes; a single one stays.
        val c = StringBuilder(b.length)
        i = 0
        while (i < b.length) {
            val lineStart = i == 0 || isLineTerminator(b[i - 1])
            if (lineStart && b[i] == ' ') {
                var j = i
                while (j < b.length && b[j] == ' ') j++
                if (j - i == 1) c.append(' ')
                i = j
            } else {
                c.append(b[i++])
            }
        }
        return c.toString()
    }

    /** Extract mode: every match, trimmed; mentions skip the domains of email addresses. */
    fun extract(text: String, kind: String, uniqueOnly: Boolean = true): List<String> {
        val found = when (kind) {
            "urls" -> urlRegex.findAll(text).map { it.value }.toList()
            "emails" -> emailRegex.findAll(text).map { it.value }.toList()
            "hashtags" -> hashtags(text)
            "mentions" -> mentionRegex.findAll(text).map { it.value }.toList()
            "numbers" -> numberRegex.findAll(text).map { it.value }.toList()
            "phones" -> phoneRegex.findAll(text).map { it.value }.toList()
            else -> emptyList()
        }.map { JsText.trim(it) }
        if (kind == "mentions") {
            val emailDomains = extract(text, "emails", false).map { "@" + it.split("@")[1] }.toSet()
            return (if (uniqueOnly) found.distinct() else found).filter { it !in emailDomains }
        }
        return if (uniqueOnly) found.distinct() else found
    }

    /** `/(?<![\w#])#[\p{L}\p{N}_]+/gu` */
    private fun hashtags(text: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < text.length) {
            if (text[i] == '#' && (i == 0 || !isWordOrHash(text[i - 1]))) {
                var j = i + 1
                while (j < text.length) {
                    val cp = text.cpAt(j)
                    if (!(Unicode.isLetterOrNumber(cp) || cp == '_'.code)) break
                    j += charCount(cp)
                }
                if (j > i + 1) {
                    out.add(text.substring(i, j))
                    i = j
                    continue
                }
            }
            i++
        }
        return out
    }

    private fun isWordOrHash(c: Char) = c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_' || c == '#'

    /** What the site's result pane shows for these settings. */
    fun run(text: String, mode: String, selected: Set<String>, kind: String, uniqueOnly: Boolean): String =
        if (mode == "extract") extract(text, kind, uniqueOnly).joinToString("\n") else clean(text, selected)
}

/**
 * Text Cleaner and its presets: remove-duplicate-lines, sort-lines, reverse-lines, remove-empty-lines,
 * shuffle-lines, trim-whitespace, remove-extra-spaces, strip-html-tags, smart-quotes
 * (`{ ops: … }`) and extract-urls, -emails, -hashtags, -mentions, -numbers, -phone-numbers
 * (`{ mode: "extract", kind: … }`). A preset fixes its operation, so the operation list is hidden;
 * sort-lines and remove-duplicate-lines keep a choice between their close variants.
 */
class TextCleanerEngine(private val random: RandomSource = secureRandomSource()) : ToolEngine {
    override val implId: String = "text-cleaner"

    override fun spec(preset: Preset): ToolSpec {
        val presetOps = preset.string("ops")
        val presetMode = preset.string("mode")
        val input = InputSpec.Text(placeholder = "Paste text, a list or a log file", acceptsFiles = listOf("text/plain", "text/csv", "text/markdown", ".txt", ".csv", ".md", ".log"))
        val uniqueToggle = OptionSpec.Toggle("unique", "Only show each one once", default = true)
        val options: List<OptionSpec> = when {
            presetMode == "extract" -> listOf(uniqueToggle)
            presetOps != null -> when (presetOps) {
                in listOf("sortNatural", "sortAsc", "sortDesc", "sortLength") -> listOf(
                    OptionSpec.Choice(
                        key = "ops",
                        label = "Order",
                        choices = listOf(
                            ChoiceItem("sortNatural", "Natural (2 before 10)"),
                            ChoiceItem("sortAsc", "A to Z"),
                            ChoiceItem("sortDesc", "Z to A"),
                            ChoiceItem("sortLength", "Shortest first"),
                        ),
                        default = presetOps,
                    ),
                )
                in listOf("dedupeLines", "dedupeLinesInsensitive") -> listOf(
                    OptionSpec.Choice(
                        key = "ops",
                        label = "Duplicates",
                        choices = listOf(ChoiceItem("dedupeLines", "Exact match"), ChoiceItem("dedupeLinesInsensitive", "Ignore case and spaces")),
                        default = presetOps,
                    ),
                )
                else -> emptyList()
            }
            else -> fullOptions(uniqueToggle)
        }
        val shuffleOnly = presetOps == "shuffleLines"
        return ToolSpec(
            implId = implId,
            input = input,
            options = options,
            layout = ToolLayout.Text,
            runMode = if (shuffleOnly) RunMode.OnAction("Shuffle") else RunMode.Live,
        )
    }

    private fun fullOptions(uniqueToggle: OptionSpec.Toggle): List<OptionSpec> {
        val clean = Condition("mode", setOf("clean"))
        val extract = Condition("mode", setOf("extract"))
        return buildList {
            add(
                OptionSpec.Choice(
                    "mode", "Mode",
                    listOf(ChoiceItem("clean", "Clean up"), ChoiceItem("extract", "Pull out")),
                    default = "clean",
                ),
            )
            for (op in TextCleaning.ops) {
                if (op.id in TextCleaning.orderOps) continue
                add(OptionSpec.Toggle(op.id, op.label, default = op.id in TextCleaning.defaultOps, visibleWhen = clean))
            }
            add(
                OptionSpec.Choice(
                    "order", "Order",
                    listOf(ChoiceItem("none", "Keep the order")) + TextCleaning.orderOps.map { id ->
                        ChoiceItem(id, TextCleaning.ops.first { it.id == id }.label)
                    },
                    default = "none",
                    style = ChoiceStyle.Dropdown,
                    visibleWhen = clean,
                ),
            )
            add(
                OptionSpec.Choice(
                    "kind", "What to pull out",
                    TextCleaning.kinds.map { ChoiceItem(it.id, it.label) },
                    default = "urls",
                    style = ChoiceStyle.Dropdown,
                    visibleWhen = extract,
                ),
            )
            add(uniqueToggle.copy(visibleWhen = extract))
        }
    }

    /** The operations to apply: the preset's `ops` list, else the switches, else the site's defaults. */
    internal fun selectedOps(options: Options): Set<String> {
        options["ops"]?.toString()?.let { return it.split(",").toSet() }
        val toggles = TextCleaning.ops.map { it.id }.filter { it !in TextCleaning.orderOps }
        if (toggles.none { options[it] != null } && options["order"] == null) return TextCleaning.defaultOps
        val set = toggles.filter { options.bool(it) }.toMutableSet()
        val order = options.string("order", "none")
        if (order in TextCleaning.orderOps) set += order
        return set
    }

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val text = (input as? ToolInput.Text)?.value ?: ""
        val mode = options.string("mode", "clean").takeIf { it == "clean" || it == "extract" } ?: "clean"
        val kind = options.string("kind", "urls").takeIf { k -> TextCleaning.kinds.any { it.id == k } } ?: "urls"
        val cleaning = TextCleaning(random)
        val result = cleaning.run(text, mode, selectedOps(options), kind, options.bool("unique", true))
        val inLines = if (text.isEmpty()) 0 else text.split("\n").size
        val outLines = if (result.isEmpty()) 0 else result.split("\n").size
        val count = { n: Int -> JsNumbers.jsToLocaleString(n.toLong()) }
        val detail = if (mode == "clean") {
            "${count(inLines)} → ${count(outLines)} ${if (outLines == 1) "line" else "lines"}"
        } else {
            val label = TextCleaning.kinds.first { it.id == kind }.label.lowercase()
            if (outLines == 0) "No $label found" else "${count(outLines)} found"
        }
        return ToolResult.Text(
            value = result,
            summary = Summary(detail = detail),
            fileName = if (mode == "clean") "cleaned.txt" else "$kind.txt",
        )
    }
}
