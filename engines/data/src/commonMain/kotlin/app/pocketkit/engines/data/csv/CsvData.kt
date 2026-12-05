package app.pocketkit.engines.data.csv

/** A table: column names and rows of cells. Every row has one cell per column after parsing. */
internal data class Dataset(val columns: List<String>, val rows: List<List<String>>)

internal enum class ColumnType(val id: String) {
    Integer("integer"), Number("number"), Boolean("boolean"), Date("date"), Text("text"), Empty("empty");

    val isNumeric get() = this == Integer || this == Number
}

internal class Parsed(val dataset: Dataset, val delimiter: String, val warnings: List<String>)

internal class ColumnProfile(val index: Int, val name: String, val type: ColumnType, val missing: Int, val unique: Int)

internal class Profile(
    val rowCount: Int,
    val columnCount: Int,
    val columns: List<ColumnProfile>,
    val missingCells: Int,
    val missingRatio: Double,
    val duplicateRows: Int,
    val delimiter: String,
) {
    val types: List<ColumnType> get() = columns.map { it.type }
}

internal class HistogramBin(val from: Double, val to: Double, var count: Int)

internal class ColumnStats(
    val name: String,
    val type: ColumnType,
    val count: Int,
    val missing: Int,
    val unique: Int,
    /** Up to 10 most common values with their counts, most common first. */
    val top: List<Pair<String, Int>>,
    val minLength: Int?,
    val maxLength: Int?,
    /** For number columns with at least one number. */
    val numbers: NumberStats?,
    /** For date and text columns: the smallest and largest value as strings. */
    val minText: String?,
    val maxText: String?,
)

internal class NumberStats(
    val min: Double,
    val max: Double,
    val sum: Double,
    val mean: Double,
    val median: Double,
    val std: Double,
    val histogram: List<HistogramBin>,
)

/** The site's CSV helpers: parse, profile and column statistics. */
internal object CsvData {
    private val delimitersToGuess = listOf(",", "\t", ";", "|")

    /** `parseCsv(text, { header })`. */
    fun parse(text: String, header: Boolean = true): Parsed {
        val input = if (text.isNotEmpty() && text[0] == Papa.BOM) text.substring(1) else text
        val result = Papa.parse(input, delimitersToGuess)
        val rows = ArrayList<MutableList<String>>(result.rows.size)
        val warnings = ArrayList<String>()
        for (row in result.rows) {
            rows.add(row.fields)
            if (row.errors.isNotEmpty() && warnings.size < 5) warnings.add("Row ${rows.size}: ${row.errors[0]}")
        }
        if (rows.isEmpty()) return Parsed(Dataset(emptyList(), emptyList()), ",", listOf("The file contains no rows."))
        val widest = rows.asSequence().take(1000).maxOf { it.size }
        val headerRow: List<String> = if (header) rows.removeAt(0) else List(widest) { "Column ${it + 1}" }
        val width = maxOf(headerRow.size, widest)
        val columns = dedupeNames(List(width) { i -> JsText.trim(headerRow.getOrElse(i) { "" }).ifEmpty { "Column ${i + 1}" } })
        var ragged = 0
        for (i in rows.indices) {
            val row = rows[i]
            if (row.size != width) {
                ragged++
                if (row.size < width) {
                    while (row.size < width) row.add("")
                } else {
                    rows[i] = row.subList(0, width).toMutableList()
                }
            }
        }
        if (ragged > 0) {
            val one = ragged == 1
            warnings.add(
                "${JsText.locale(ragged)} row${if (one) " had" else "s had"} a different number of fields and " +
                    "${if (one) "was" else "were"} padded or trimmed.",
            )
        }
        return Parsed(Dataset(columns, rows), result.delimiter, warnings)
    }

    /** Adds " (2)", " (3)"... to repeated names. */
    fun dedupeNames(names: List<String>): List<String> {
        val seen = HashMap<String, Int>()
        return names.map { name ->
            val count = seen[name] ?: 0
            seen[name] = count + 1
            if (count != 0) "$name (${count + 1})" else name
        }
    }

    // ---- type detection ----

    private val integerRe = Regex("[-+]?[0-9]{1,3}(,[0-9]{3})+|[-+]?[0-9]+")
    private val numberRe = Regex("[-+]?([0-9]{1,3}(,[0-9]{3})+|[0-9]*)(\\.[0-9]+)?([eE][-+]?[0-9]+)?")
    private val dateRe = Regex(
        "[0-9]{4}-[0-9]{2}-[0-9]{2}([T ][0-9]{2}:[0-9]{2}(:[0-9]{2}(\\.[0-9]+)?)?(Z|[+-][0-9]{2}:?[0-9]{2})?)?" +
            "|[0-9]{1,2}[/.-][0-9]{1,2}[/.-][0-9]{2,4}",
    )
    private val dayMonthYearRe = Regex("([0-9]{1,2})[/.]([0-9]{1,2})[/.]([0-9]{4})")

    /** The kind of one cell. */
    fun cellKind(cell: String): ColumnType {
        val t = JsText.trim(cell)
        return when {
            CellRules.isMissing(t) -> ColumnType.Empty
            integerRe.matches(t) -> ColumnType.Integer
            numberRe.matches(t) && t.any { JsText.isAsciiDigit(it) } -> ColumnType.Number
            CellRules.isBooleanWord(t) -> ColumnType.Boolean
            dateRe.matches(t) && !JsDate.parse(dayMonthYearToIso(t)).isNaN() -> ColumnType.Date
            else -> ColumnType.Text
        }
    }

    private fun dayMonthYearToIso(t: String): String {
        val m = dayMonthYearRe.matchEntire(t) ?: return t
        val (d, mo, y) = m.destructured
        return "$y-$mo-$d"
    }

    /** A column's type: what at least 90% of up to 5,000 sampled non-empty cells look like. */
    fun inferType(rows: List<List<String>>, column: Int, sample: Int = 5000): ColumnType {
        val counts = IntArray(ColumnType.entries.size)
        val step = maxOf(1, rows.size / sample)
        var sampled = 0
        var r = 0
        while (r < rows.size) {
            counts[cellKind(rows[r].getOrElse(column) { "" }).ordinal]++
            sampled++
            r += step
        }
        val nonEmpty = sampled - counts[ColumnType.Empty.ordinal]
        if (nonEmpty == 0) return ColumnType.Empty
        val integer = counts[ColumnType.Integer.ordinal].toDouble()
        val number = counts[ColumnType.Number.ordinal].toDouble()
        return when {
            integer / nonEmpty >= 0.9 -> ColumnType.Integer
            (integer + number) / nonEmpty >= 0.9 -> ColumnType.Number
            counts[ColumnType.Boolean.ordinal].toDouble() / nonEmpty >= 0.9 -> ColumnType.Boolean
            counts[ColumnType.Date.ordinal].toDouble() / nonEmpty >= 0.9 -> ColumnType.Date
            else -> ColumnType.Text
        }
    }

    /** `profileDataset(dataset, delimiter)`. */
    fun profile(dataset: Dataset, delimiter: String = ","): Profile {
        var missingCells = 0
        val columns = dataset.columns.mapIndexed { index, name ->
            var missing = 0
            val unique = HashSet<String>()
            for (row in dataset.rows) {
                val cell = row[index]
                if (CellRules.isMissing(cell)) missing++ else if (unique.size < 100_001) unique.add(cell)
            }
            missingCells += missing
            ColumnProfile(index, name, inferType(dataset.rows, index), missing, unique.size)
        }
        val cells = dataset.rows.size * dataset.columns.size
        return Profile(
            rowCount = dataset.rows.size,
            columnCount = dataset.columns.size,
            columns = columns,
            missingCells = missingCells,
            missingRatio = if (cells != 0) missingCells.toDouble() / cells else 0.0,
            duplicateRows = countDuplicates(dataset.rows),
            delimiter = delimiter,
        )
    }

    fun rowKey(row: List<String>): String = row.joinToString("\u0001")

    private fun countDuplicates(rows: List<List<String>>): Int {
        val seen = HashSet<String>()
        var duplicates = 0
        for (row in rows) if (!seen.add(rowKey(row))) duplicates++
        return duplicates
    }

    /** `histogram(values, bins)`: equal-width bins from min to max. */
    fun histogram(values: List<Double>, bins: Int = 20): List<HistogramBin> {
        if (values.isEmpty()) return emptyList()
        var min = Double.POSITIVE_INFINITY
        var max = Double.NEGATIVE_INFINITY
        for (v in values) {
            if (v < min) min = v
            if (v > max) max = v
        }
        if (min == max) return listOf(HistogramBin(min, max, values.size))
        val width = (max - min) / bins
        val result = List(bins) { HistogramBin(min + it * width, min + (it + 1) * width, 0) }
        for (v in values) result[minOf(bins - 1, kotlin.math.floor((v - min) / width).toInt())].count++
        return result
    }

    /** `columnStats(dataset, col, type)`. */
    fun columnStats(dataset: Dataset, col: Int, type: ColumnType): ColumnStats {
        val counts = LinkedHashMap<String, Int>()
        val numbers = ArrayList<Double>()
        var missing = 0
        var minLength = Int.MAX_VALUE
        var maxLength = 0
        var minText: String? = null
        var maxText: String? = null
        for (row in dataset.rows) {
            val cell = row.getOrElse(col) { "" }
            if (CellRules.isMissing(cell)) {
                missing++
                continue
            }
            counts[cell] = (counts[cell] ?: 0) + 1
            if (cell.length < minLength) minLength = cell.length
            if (cell.length > maxLength) maxLength = cell.length
            if (type.isNumeric) {
                val v = CellRules.toNumber(cell)
                if (v.isFinite()) numbers.add(v)
            } else if (type == ColumnType.Date || type == ColumnType.Text) {
                if (minText == null || cell < minText) minText = cell
                if (maxText == null || cell > maxText) maxText = cell
            }
        }
        val top = counts.entries.sortedByDescending { it.value }.take(10).map { it.key to it.value }
        var numberStats: NumberStats? = null
        if (numbers.isNotEmpty()) {
            val sorted = numbers.toDoubleArray().also { it.sort() }
            var sum = 0.0
            for (v in numbers) sum += v
            val mean = sum / numbers.size
            var squares = 0.0
            for (v in numbers) squares += (v - mean) * (v - mean)
            val mid = (sorted.size - 1) * 0.5
            val lo = kotlin.math.floor(mid).toInt()
            val hi = kotlin.math.ceil(mid).toInt()
            numberStats = NumberStats(
                min = sorted[0],
                max = sorted[sorted.size - 1],
                sum = sum,
                mean = mean,
                median = sorted[lo] + (sorted[hi] - sorted[lo]) * (mid - lo),
                std = if (numbers.size > 1) kotlin.math.sqrt(squares / (numbers.size - 1)) else 0.0,
                histogram = histogram(numbers),
            )
            minText = null
            maxText = null
        }
        return ColumnStats(
            name = dataset.columns[col],
            type = type,
            count = dataset.rows.size - missing,
            missing = missing,
            unique = counts.size,
            top = top,
            minLength = if (minLength != Int.MAX_VALUE) minLength else null,
            maxLength = if (maxLength != 0) maxLength else null,
            numbers = numberStats,
            minText = minText,
            maxText = maxText,
        )
    }
}
