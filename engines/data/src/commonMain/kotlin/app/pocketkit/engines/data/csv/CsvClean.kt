package app.pocketkit.engines.data.csv

/** One cleaning operation from the site's panel. Column numbers are 0-based. */
internal sealed interface CleanOp {
    data object Trim : CleanOp
    data object Dedupe : CleanOp
    data object RemoveEmptyRows : CleanOp
    data object RemoveEmptyColumns : CleanOp
    data class FindReplace(
        /** Null means every column. */
        val cols: List<Int>?,
        val find: String,
        val replace: String,
        val regex: Boolean,
        val caseSensitive: Boolean,
        val wholeCell: Boolean,
    ) : CleanOp
    data class Rename(val col: Int, val name: String) : CleanOp
    data class ChangeCase(val col: Int, val mode: String) : CleanOp
    data class Convert(val col: Int, val to: String) : CleanOp
    data class FillMissing(val col: Int, val value: String) : CleanOp
    data class Split(val col: Int, val delimiter: String, val keep: Boolean = false) : CleanOp
    data class Merge(val cols: List<Int>, val separator: String, val name: String, val keep: Boolean = false) : CleanOp
    data class DeleteColumn(val col: Int) : CleanOp
}

internal class Cleaned(val dataset: Dataset, val summary: String)

/** Thrown when a find pattern is not a valid regular expression. */
internal class InvalidPatternException(message: String) : Exception(message)

/** `applyClean(dataset, op)`. */
internal object CsvClean {
    fun apply(ds: Dataset, op: CleanOp): Cleaned {
        val n = ds.rows.size
        return when (op) {
            CleanOp.Trim -> {
                var changed = 0
                val rows = ds.rows.map { row ->
                    var out: MutableList<String>? = null
                    for (i in row.indices) {
                        val v = collapseWhitespace(JsText.trim(row[i]))
                        if (v != row[i]) {
                            if (out == null) out = row.toMutableList()
                            out[i] = v
                            changed++
                        }
                    }
                    out ?: row
                }
                Cleaned(Dataset(ds.columns.map { JsText.trim(it) }, rows), "Trimmed whitespace in ${JsText.locale(changed)} cells")
            }
            CleanOp.Dedupe -> {
                val seen = HashSet<String>()
                val rows = ds.rows.filter { seen.add(CsvData.rowKey(it)) }
                Cleaned(Dataset(ds.columns, rows), "Removed ${JsText.locale(n - rows.size)} duplicate rows")
            }
            CleanOp.RemoveEmptyRows -> {
                val rows = ds.rows.filter { row -> row.any { !CellRules.isMissing(it) } }
                Cleaned(Dataset(ds.columns, rows), "Removed ${JsText.locale(n - rows.size)} empty rows")
            }
            CleanOp.RemoveEmptyColumns -> {
                val keep = ds.columns.indices.map { c -> ds.rows.any { !CellRules.isMissing(it[c]) } }
                val removed = keep.count { !it }
                Cleaned(
                    Dataset(ds.columns.filterIndexed { i, _ -> keep[i] }, ds.rows.map { row -> row.filterIndexed { i, _ -> keep[i] } }),
                    "Removed $removed empty column${if (removed == 1) "" else "s"}",
                )
            }
            is CleanOp.FindReplace -> findReplace(ds, op)
            is CleanOp.Rename -> {
                val names = ds.columns.toMutableList()
                val old = names[op.col]
                names[op.col] = JsText.trim(op.name).ifEmpty { old }
                Cleaned(Dataset(CsvData.dedupeNames(names), ds.rows), "Renamed “$old” to “${names[op.col]}”")
            }
            is CleanOp.ChangeCase -> {
                val transform: (String) -> String = when (op.mode) {
                    "upper" -> { s -> s.uppercase() }
                    "lower" -> { s -> s.lowercase() }
                    else -> ::titleCase
                }
                val rows = ds.rows.map { row -> row.toMutableList().also { it[op.col] = transform(row[op.col]) } }
                Cleaned(Dataset(ds.columns, rows), "Changed case of “${ds.columns[op.col]}”")
            }
            is CleanOp.Convert -> convert(ds, op)
            is CleanOp.DeleteColumn -> Cleaned(
                Dataset(ds.columns.filterIndexed { i, _ -> i != op.col }, ds.rows.map { row -> row.filterIndexed { i, _ -> i != op.col } }),
                "Deleted column “${ds.columns[op.col]}”",
            )
            is CleanOp.FillMissing -> {
                var filled = 0
                val rows = ds.rows.map { row ->
                    if (!CellRules.isMissing(row[op.col])) {
                        row
                    } else {
                        filled++
                        row.toMutableList().also { it[op.col] = op.value }
                    }
                }
                Cleaned(Dataset(ds.columns, rows), "Filled ${JsText.locale(filled)} missing values in “${ds.columns[op.col]}”")
            }
            is CleanOp.Split -> split(ds, op)
            is CleanOp.Merge -> merge(ds, op)
        }
    }

    /** `.replace(/\s{2,}/g, " ")`. */
    private fun collapseWhitespace(s: String): String {
        var i = 0
        var sb: StringBuilder? = null
        while (i < s.length) {
            if (JsText.isWhitespace(s[i])) {
                var j = i
                while (j < s.length && JsText.isWhitespace(s[j])) j++
                if (j - i >= 2) {
                    if (sb == null) sb = StringBuilder(s.length).append(s, 0, i)
                    sb.append(' ')
                } else {
                    sb?.append(s, i, j)
                }
                i = j
            } else {
                sb?.append(s[i])
                i++
            }
        }
        return sb?.toString() ?: s
    }

    /** `s.toLowerCase().replace(/(^|[\s\-_/(])(\p{L})/gu, (m, p, l) => p + l.toUpperCase())`. */
    fun titleCase(input: String): String {
        val s = input.lowercase()
        val sb = StringBuilder(s.length)
        var i = 0
        fun letterAt(pos: Int): Int {
            if (pos >= s.length) return 0
            val c = s[pos]
            if (c.isHighSurrogate() && pos + 1 < s.length && s[pos + 1].isLowSurrogate()) return 0 // astral letters left as they are
            return if (c.isLetter()) 1 else 0
        }
        while (i < s.length) {
            if (i == 0 && letterAt(0) == 1) {
                sb.append(s.substring(0, 1).uppercase())
                i = 1
                continue
            }
            val c = s[i]
            if ((JsText.isWhitespace(c) || c == '-' || c == '_' || c == '/' || c == '(') && letterAt(i + 1) == 1) {
                sb.append(c).append(s.substring(i + 1, i + 2).uppercase())
                i += 2
                continue
            }
            if (c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate()) {
                sb.append(c).append(s[i + 1])
                i += 2
            } else {
                sb.append(c)
                i++
            }
        }
        return sb.toString()
    }

    private fun convert(ds: Dataset, op: CleanOp.Convert): Cleaned {
        var failed = 0
        val trueRe = setOf("true", "yes", "y", "t", "1")
        val falseRe = setOf("false", "no", "n", "f", "0")
        val timeRe = Regex("[0-9]{1,2}:[0-9]{2}")
        fun one(e: String): String {
            if (CellRules.isMissing(e)) return ""
            when (op.to) {
                "number" -> {
                    val v = CellRules.toNumber(e)
                    if (!v.isFinite()) {
                        failed++
                        return ""
                    }
                    return JsText.str(v)
                }
                "integer" -> {
                    val v = CellRules.toNumber(e)
                    if (!v.isFinite()) {
                        failed++
                        return ""
                    }
                    return JsText.str(JsText.round(v))
                }
                "boolean" -> {
                    val w = JsText.asciiLower(JsText.trim(e))
                    if (w in trueRe) return "true"
                    if (w in falseRe) return "false"
                    failed++
                    return ""
                }
                "date" -> {
                    val t = JsDate.parse(e)
                    if (t.isNaN()) {
                        failed++
                        return ""
                    }
                    val iso = JsDate.toIsoString(t)
                    return if (timeRe.containsMatchIn(e)) iso else iso.substring(0, 10)
                }
                else -> return e
            }
        }
        val rows = ds.rows.map { row -> row.toMutableList().also { it[op.col] = one(row[op.col]) } }
        val note = if (failed != 0) " · ${JsText.locale(failed)} values could not be converted and were cleared" else ""
        return Cleaned(Dataset(ds.columns, rows), "Converted “${ds.columns[op.col]}” to ${op.to}$note")
    }

    private fun split(ds: Dataset, op: CleanOp.Split): Cleaned {
        val parts = ds.rows.map { row -> if (op.delimiter.isNotEmpty()) row[op.col].split(op.delimiter) else listOf(row[op.col]) }
        var widest = 1
        for (p in parts) if (p.size > widest) widest = p.size
        val count = minOf(50, widest)
        val base = ds.columns[op.col]
        val newNames = List(count) { "$base ${it + 1}" }
        val keepUntil = op.col + if (op.keep) 1 else 0
        val before = ds.columns.subList(0, keepUntil)
        val after = ds.columns.subList(op.col + 1, ds.columns.size)
        val rows = ds.rows.mapIndexed { r, row ->
            val p = parts[r]
            val pieces = List(count) { k ->
                val piece = if (k == count - 1) {
                    if (k < p.size) p.subList(k, p.size).joinToString(op.delimiter) else ""
                } else {
                    p.getOrElse(k) { "" }
                }
                JsText.trim(piece)
            }
            row.subList(0, keepUntil) + pieces + row.subList(op.col + 1, row.size)
        }
        return Cleaned(Dataset(CsvData.dedupeNames(before + newNames + after), rows), "Split “$base” into $count columns")
    }

    private fun merge(ds: Dataset, op: CleanOp.Merge): Cleaned {
        val cols = op.cols.sorted()
        val name = JsText.trim(op.name).ifEmpty { cols.joinToString(" ") { ds.columns[it] } }
        fun kept(i: Int) = op.keep || i !in cols
        val columns = ds.columns.filterIndexed { i, _ -> kept(i) } + name
        val rows = ds.rows.map { row ->
            row.filterIndexed { i, _ -> kept(i) } + cols.map { row[it] }.filter { it.isNotEmpty() }.joinToString(op.separator)
        }
        return Cleaned(Dataset(CsvData.dedupeNames(columns), rows), "Merged ${cols.size} columns into “$name”")
    }

    // ---- find & replace ----

    private fun findReplace(ds: Dataset, op: CleanOp.FindReplace): Cleaned {
        val cols = op.cols ?: ds.columns.indices.toList()
        val matcher: Replacer = if (op.regex) RegexReplacer(op) else LiteralReplacer(op)
        var changed = 0
        val rows = ds.rows.map { row ->
            var out: MutableList<String>? = null
            for (c in cols) {
                val cell = row[c]
                if (!matcher.matches(cell)) continue
                val v = matcher.replace(cell)
                if (v != cell) {
                    if (out == null) out = row.toMutableList()
                    out[c] = v
                    changed++
                }
            }
            out ?: row
        }
        return Cleaned(Dataset(ds.columns, rows), "Replaced in ${JsText.locale(changed)} cells")
    }

    private interface Replacer {
        fun matches(cell: String): Boolean
        fun replace(cell: String): String
    }

    /** The escaped (plain text) pattern, matched with the JS `/i` rules when case doesn't matter. */
    private class LiteralReplacer(private val op: CleanOp.FindReplace) : Replacer {
        private val find = op.find

        private fun canon(c: Char): Char {
            if (op.caseSensitive) return c
            val upper = c.uppercase()
            if (upper.length != 1) return c
            val u = upper[0]
            if (c.code >= 128 && u.code < 128) return c
            return u
        }

        private fun matchesAt(s: String, pos: Int): Boolean {
            if (pos + find.length > s.length) return false
            for (k in find.indices) if (canon(s[pos + k]) != canon(find[k])) return false
            return true
        }

        override fun matches(cell: String): Boolean {
            if (op.wholeCell) return cell.length == find.length && matchesAt(cell, 0)
            if (find.isEmpty()) return true
            for (i in 0..cell.length - find.length) if (matchesAt(cell, i)) return true
            return false
        }

        override fun replace(cell: String): String {
            if (op.wholeCell) {
                return if (matches(cell)) Substitution.expand(op.replace, cell, cell, 0, emptyList(), null) else cell
            }
            val sb = StringBuilder()
            var i = 0
            var last = 0
            while (i <= cell.length - find.length) {
                if (matchesAt(cell, i)) {
                    sb.append(cell, last, i)
                    sb.append(Substitution.expand(op.replace, cell.substring(i, i + find.length), cell, i, emptyList(), null))
                    i += maxOf(1, find.length)
                    last = i
                } else {
                    i++
                }
            }
            sb.append(cell, last, cell.length)
            return sb.toString()
        }
    }

    private class RegexReplacer(private val op: CleanOp.FindReplace) : Replacer {
        private val names: List<String> = RegexTranslator.groupNames(op.find)
        private val regex: Regex = try {
            val source = RegexTranslator.translate(op.find)
            val pattern = if (op.wholeCell) "^(?:$source)\\z" else source
            if (op.caseSensitive) Regex(pattern) else Regex(pattern, RegexOption.IGNORE_CASE)
        } catch (e: Exception) {
            throw InvalidPatternException("The regular expression is invalid")
        }

        override fun matches(cell: String): Boolean = regex.containsMatchIn(cell)

        override fun replace(cell: String): String = regex.replace(cell) { m ->
            val captures = (1 until m.groups.size).map { m.groups[it]?.value }
            val named = if (names.isEmpty()) null else names.associateWith { name -> runCatching { m.groups[name]?.value }.getOrNull() }
            Substitution.expand(op.replace, m.value, cell, m.range.first, captures, named)
        }
    }
}

/** `GetSubstitution`: `$$`, `$&`, `` $` ``, `$'`, `$1`–`$99` and `$<name>` in a replacement string. */
internal object Substitution {
    fun expand(template: String, matched: String, str: String, position: Int, captures: List<String?>, named: Map<String, String?>?): String {
        if ('$' !in template) return template
        val sb = StringBuilder()
        var i = 0
        val m = captures.size
        while (i < template.length) {
            val c = template[i]
            if (c != '$' || i + 1 >= template.length) {
                sb.append(c)
                i++
                continue
            }
            val next = template[i + 1]
            when {
                next == '$' -> {
                    sb.append('$')
                    i += 2
                }
                next == '&' -> {
                    sb.append(matched)
                    i += 2
                }
                next == '`' -> {
                    sb.append(str, 0, position)
                    i += 2
                }
                next == '\'' -> {
                    val tail = minOf(str.length, position + matched.length)
                    sb.append(str, tail, str.length)
                    i += 2
                }
                next in '0'..'9' -> {
                    var digitCount = if (i + 2 < template.length && template[i + 2] in '0'..'9') 2 else 1
                    var index = template.substring(i + 1, i + 1 + digitCount).toInt()
                    if (index > m && digitCount == 2) {
                        digitCount = 1
                        index = template.substring(i + 1, i + 2).toInt()
                    }
                    if (index in 1..m) {
                        sb.append(captures[index - 1] ?: "")
                    } else {
                        sb.append(template, i, i + 1 + digitCount)
                    }
                    i += 1 + digitCount
                }
                next == '<' && named != null -> {
                    val close = template.indexOf('>', i + 2)
                    if (close < 0) {
                        sb.append("$<")
                        i += 2
                    } else {
                        sb.append(named[template.substring(i + 2, close)] ?: "")
                        i = close + 1
                    }
                }
                else -> {
                    sb.append('$')
                    i++
                }
            }
        }
        return sb.toString()
    }
}

/**
 * Rewrites a JavaScript pattern for Kotlin's regex engine where the two differ on common syntax:
 * `.` and `$` (JS has no "before a final newline" rule), `\s` (JS counts Unicode spaces), `\b`,
 * `[^]`, `[]`, and `[` or `&&` inside a character class. `\w` and `\d` are spelled out as ASCII,
 * because Android's regex engine (ICU) matches Unicode letters and digits for them; JavaScript doesn't.
 */
internal object RegexTranslator {
    private const val JS_SPACE = "\\t\\n\\u000B\\f\\r \\u00A0\\u1680\\u2000-\\u200A\\u2028\\u2029\\u202F\\u205F\\u3000\\uFEFF"
    private const val WORD = "[A-Za-z0-9_]"

    fun groupNames(pattern: String): List<String> {
        val names = ArrayList<String>()
        var i = 0
        var inClass = false
        while (i < pattern.length) {
            val c = pattern[i]
            when {
                c == '\\' -> i++
                inClass -> if (c == ']') inClass = false
                c == '[' -> inClass = true
                c == '(' && pattern.startsWith("(?<", i) && i + 3 < pattern.length && pattern[i + 3] != '=' && pattern[i + 3] != '!' -> {
                    val close = pattern.indexOf('>', i + 3)
                    if (close > 0) names.add(pattern.substring(i + 3, close))
                }
            }
            i++
        }
        return names
    }

    fun translate(p: String): String {
        val sb = StringBuilder()
        var i = 0
        var inClass = false
        while (i < p.length) {
            val c = p[i]
            if (c == '\\' && i + 1 < p.length) {
                val e = p[i + 1]
                if (inClass) {
                    when (e) {
                        's' -> sb.append(JS_SPACE)
                        'b' -> sb.append("\\x08")
                        'w' -> sb.append("A-Za-z0-9_")
                        'd' -> sb.append("0-9")
                        'W' -> sb.append("[^A-Za-z0-9_]")
                        'D' -> sb.append("[^0-9]")
                        else -> sb.append(c).append(e)
                    }
                } else {
                    when (e) {
                        's' -> sb.append("[").append(JS_SPACE).append("]")
                        'S' -> sb.append("[^").append(JS_SPACE).append("]")
                        'w' -> sb.append(WORD)
                        'W' -> sb.append("[^A-Za-z0-9_]")
                        'd' -> sb.append("[0-9]")
                        'D' -> sb.append("[^0-9]")
                        'b' -> sb.append("(?:(?<=$WORD)(?!$WORD)|(?<!$WORD)(?=$WORD))")
                        'B' -> sb.append("(?:(?<=$WORD)(?=$WORD)|(?<!$WORD)(?!$WORD))")
                        else -> sb.append(c).append(e)
                    }
                }
                i += 2
                continue
            }
            if (inClass) {
                when (c) {
                    ']' -> {
                        inClass = false
                        sb.append(c)
                    }
                    '[' -> sb.append("\\[")
                    '&' -> sb.append("\\&")
                    else -> sb.append(c)
                }
                i++
                continue
            }
            when {
                c == '[' && p.startsWith("[^]", i) -> {
                    sb.append("[\\s\\S]")
                    i += 3
                    continue
                }
                c == '[' && p.startsWith("[]", i) -> {
                    sb.append("(?!)")
                    i += 2
                    continue
                }
                c == '[' -> {
                    inClass = true
                    sb.append(c)
                    if (i + 1 < p.length && p[i + 1] == '^') {
                        sb.append('^')
                        i++
                    }
                    // A leading ']' is a literal in Java but closes an empty class in JS; JS has no such class here.
                }
                c == '.' -> sb.append("[^\\n\\r\\u2028\\u2029]")
                c == '$' -> sb.append("\\z")
                c == '{' && !isQuantifier(p, i) -> sb.append("\\{")
                else -> sb.append(c)
            }
            i++
        }
        return sb.toString()
    }

    private fun isQuantifier(p: String, open: Int): Boolean {
        var i = open + 1
        val start = i
        while (i < p.length && p[i] in '0'..'9') i++
        if (i == start) return false
        if (i < p.length && p[i] == ',') {
            i++
            while (i < p.length && p[i] in '0'..'9') i++
        }
        return i < p.length && p[i] == '}'
    }
}
