package app.pocketkit.engines.data.csv

import app.pocketkit.engine.JsNumbers

internal enum class FilterOp(val id: String, val label: String, val needsValue: Boolean) {
    Contains("contains", "contains", true),
    Equals("equals", "equals", true),
    NotEquals("notEquals", "is not", true),
    StartsWith("startsWith", "starts with", true),
    Gt("gt", ">", true),
    Gte("gte", "≥", true),
    Lt("lt", "<", true),
    Lte("lte", "≤", true),
    Empty("empty", "is empty", false),
    NotEmpty("notEmpty", "is not empty", false);

    companion object {
        fun of(id: String): FilterOp? = entries.firstOrNull { it.id == id }
    }
}

internal class Filter(val col: Int, val op: FilterOp, val value: String)

internal class Sort(val col: Int, val descending: Boolean)

internal class Query(val search: String = "", val filters: List<Filter> = emptyList(), val sort: Sort? = null) {
    val narrows: Boolean get() = search.isNotEmpty() || filters.isNotEmpty()
}

/** `queryIndexes(dataset, types, query)`: the rows the table shows, in display order. */
internal object CsvQuery {
    fun indexes(dataset: Dataset, types: List<ColumnType>, query: Query): List<Int> {
        val search = JsText.trim(query.search).lowercase()
        val result = ArrayList<Int>()
        rows@ for (r in dataset.rows.indices) {
            val row = dataset.rows[r]
            if (search.isNotEmpty() && row.none { it.lowercase().contains(search) }) continue
            for (f in query.filters) {
                if (!matches(row.getOrElse(f.col) { "" }, f, types[f.col].isNumeric)) continue@rows
            }
            result.add(r)
        }
        val sort = query.sort ?: return result
        val col = sort.col
        val dir = if (sort.descending) -1 else 1
        val type = types[col]
        // NaN and missing values always go last; the site's comparators treat them as equal to each other.
        return when {
            type.isNumeric || type == ColumnType.Date -> {
                val keys = HashMap<Int, Double>(result.size)
                for (r in result) {
                    val cell = dataset.rows[r][col]
                    keys[r] = if (type == ColumnType.Date) {
                        JsDate.parse(cell)
                    } else {
                        CellRules.toNumber(cell).let { if (it.isFinite()) it else Double.NaN }
                    }
                }
                result.sortedWith { a, b ->
                    val x = keys.getValue(a)
                    val y = keys.getValue(b)
                    when {
                        x.isNaN() && y.isNaN() -> 0
                        x.isNaN() -> 1
                        y.isNaN() -> -1
                        else -> sign((x - y) * dir)
                    }
                }
            }
            else -> {
                // null marks a missing cell.
                val keys = HashMap<Int, CsvCollator.SortKey?>(result.size)
                for (r in result) {
                    val cell = dataset.rows[r][col]
                    keys[r] = if (CellRules.isMissing(cell)) null else CsvCollator.sortKey(cell)
                }
                result.sortedWith { a, b ->
                    val x = keys.getValue(a)
                    val y = keys.getValue(b)
                    when {
                        x == null && y == null -> 0
                        x == null -> 1
                        y == null -> -1
                        else -> x.compareTo(y) * dir
                    }
                }
            }
        }
    }

    private fun sign(d: Double): Int = if (d < 0) -1 else if (d > 0) 1 else 0

    private fun matches(cell: String, filter: Filter, numeric: Boolean): Boolean {
        val value = filter.value
        when (filter.op) {
            FilterOp.Empty -> return CellRules.isMissing(cell)
            FilterOp.NotEmpty -> return !CellRules.isMissing(cell)
            FilterOp.Contains -> return cell.lowercase().contains(value.lowercase())
            FilterOp.Equals -> return if (numeric) CellRules.toNumber(cell) == CellRules.toNumber(value) else cell.lowercase() == value.lowercase()
            FilterOp.NotEquals -> return if (numeric) {
                // NaN !== NaN, so a non-number cell never equals.
                !(CellRules.toNumber(cell) == CellRules.toNumber(value))
            } else {
                cell.lowercase() != value.lowercase()
            }
            FilterOp.StartsWith -> return cell.lowercase().startsWith(value.lowercase())
            else -> Unit
        }
        val n = if (numeric) CellRules.toNumber(cell) else JsDate.parse(cell)
        val v = if (numeric) CellRules.toNumber(value) else JsDate.parse(value)
        if (n.isNaN() || v.isNaN()) return false
        return when (filter.op) {
            FilterOp.Gt -> n > v
            FilterOp.Gte -> n >= v
            FilterOp.Lt -> n < v
            else -> n <= v
        }
    }
}

/** Export: `toDelimited` and `toJsonRecords`. */
internal object CsvExport {
    fun delimited(dataset: Dataset, delimiter: String, indexes: List<Int>? = null): String {
        val rows = indexes?.map { dataset.rows[it] } ?: dataset.rows
        return Papa.unparse(dataset.columns, rows, delimiter)
    }

    /** The delimiter the site writes for [format] given the file's own delimiter. */
    fun delimiterFor(format: String, fileDelimiter: String): String = when {
        format == "tsv" -> "\t"
        fileDelimiter == "\t" -> ","
        else -> fileDelimiter
    }

    private val trueWords = setOf("true", "yes", "y", "t")
    private val falseWords = setOf("false", "no", "n", "f")

    /** `JSON.stringify(records, null, 2)` with numbers and yes/no values typed by column. */
    fun jsonRecords(dataset: Dataset, types: List<ColumnType>, indexes: List<Int>? = null): String {
        val rows = indexes?.map { dataset.rows[it] } ?: dataset.rows
        if (rows.isEmpty()) return "[]"
        val sb = StringBuilder("[\n")
        rows.forEachIndexed { r, row ->
            // Object.fromEntries: a repeated key keeps its first position and its last value.
            val values = LinkedHashMap<String, String>()
            dataset.columns.forEachIndexed { i, name -> values[name] = jsonValue(row.getOrElse(i) { "" }, types[i]) }
            val keys = orderKeys(values.keys.toList())
            if (keys.isEmpty()) {
                sb.append("  {}")
            } else {
                sb.append("  {\n")
                keys.forEachIndexed { k, key ->
                    sb.append("    ").append(jsonString(key)).append(": ").append(values.getValue(key))
                    sb.append(if (k < keys.size - 1) ",\n" else "\n")
                }
                sb.append("  }")
            }
            sb.append(if (r < rows.size - 1) ",\n" else "\n")
        }
        return sb.append("]").toString()
    }

    private fun jsonValue(cell: String, type: ColumnType): String {
        if (CellRules.isMissing(cell)) return "null"
        if (type.isNumeric) {
            val v = CellRules.toNumber(cell)
            return if (v.isFinite()) JsNumbers.jsToString(v) else jsonString(cell)
        }
        if (type == ColumnType.Boolean) {
            val word = JsText.asciiLower(JsText.trim(cell))
            if (word in trueWords) return "true"
            if (word in falseWords) return "false"
        }
        return jsonString(cell)
    }

    /** Own-property order: array-index keys ascending, then the rest in insertion order. */
    private fun orderKeys(keys: List<String>): List<String> {
        val (indexKeys, others) = keys.partition { isArrayIndex(it) }
        return indexKeys.sortedBy { it.toLong() } + others
    }

    private fun isArrayIndex(key: String): Boolean {
        if (key.isEmpty() || key.length > 10 || key.any { it !in '0'..'9' }) return false
        if (key.length > 1 && key[0] == '0') return false
        return key.toLong() < 4_294_967_295L
    }

    /** `JSON.stringify(string)`. */
    fun jsonString(s: String): String {
        val sb = StringBuilder(s.length + 2).append('"')
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '"' -> sb.append("\\\"")
                c == '\\' -> sb.append("\\\\")
                c == '\b' -> sb.append("\\b")
                c == '\u000C' -> sb.append("\\f")
                c == '\n' -> sb.append("\\n")
                c == '\r' -> sb.append("\\r")
                c == '\t' -> sb.append("\\t")
                c < ' ' -> sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                c.isHighSurrogate() && i + 1 < s.length && s[i + 1].isLowSurrogate() -> {
                    sb.append(c).append(s[i + 1])
                    i++
                }
                c.isSurrogate() -> sb.append("\\u").append(c.code.toString(16).padStart(4, '0'))
                else -> sb.append(c)
            }
            i++
        }
        return sb.append('"').toString()
    }
}
