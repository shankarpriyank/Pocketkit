package app.pocketkit.engines.data.csv

import app.pocketkit.engine.JsNumbers

internal enum class ChartKind(val id: String, val label: String) {
    Bar("bar", "Bar"), Line("line", "Line"), Area("area", "Area"), Histogram("histogram", "Histogram"),
    Scatter("scatter", "Scatter"), Pie("pie", "Pie");

    companion object {
        fun of(id: String): ChartKind = entries.firstOrNull { it.id == id } ?: Bar
    }
}

internal enum class Aggregate(val id: String, val label: String) {
    Count("count", "Count"), Sum("sum", "Sum"), Mean("mean", "Average"), Min("min", "Min"), Max("max", "Max");

    companion object {
        fun of(id: String): Aggregate = entries.firstOrNull { it.id == id } ?: Count
    }
}

/** What the chart tab asks the worker for: `{ kind, x, y, agg }`. */
internal class ChartSpec(val kind: ChartKind, val x: Int, val y: Int?, val agg: Aggregate)

internal class ChartPoint(val label: String, val x: Double, val value: Double)

internal class ChartData(
    val kind: ChartKind,
    val points: List<ChartPoint>,
    val xLabel: String,
    val yLabel: String,
    val truncated: Int,
    val sampled: Boolean? = null,
)

internal object CsvChart {
    /**
     * The chart tab's choices, as the site makes them: X defaults to the first text or yes/no column
     * (else column 0), Y to the first number column; histograms and scatter plots need a number X.
     */
    fun spec(profile: Profile, kind: ChartKind, x: Int?, y: Int?, agg: Aggregate): ChartSpec {
        val numeric = profile.columns.filter { it.type.isNumeric }
        val usable = profile.columns.filter { it.type != ColumnType.Empty }
        val xState = x ?: usable.firstOrNull { it.type == ColumnType.Text || it.type == ColumnType.Boolean }?.index ?: 0
        val yState = y ?: numeric.firstOrNull()?.index
        val xEffective = if (kind == ChartKind.Histogram || kind == ChartKind.Scatter) {
            if (numeric.any { it.index == xState }) xState else numeric.firstOrNull()?.index ?: xState
        } else {
            xState
        }
        val yEffective = if (kind == ChartKind.Histogram || (agg == Aggregate.Count && kind != ChartKind.Scatter)) null else yState
        return ChartSpec(kind, xEffective, yEffective, agg)
    }

    /** `chartData(dataset, indexes, spec)`. */
    fun data(dataset: Dataset, indexes: List<Int>, spec: ChartSpec): ChartData {
        val xName = dataset.columns[spec.x]
        val yName = if (spec.y == null) "" else dataset.columns[spec.y]
        when (spec.kind) {
            ChartKind.Histogram -> {
                val values = ArrayList<Double>()
                for (r in indexes) {
                    val v = CellRules.toNumber(dataset.rows[r][spec.x])
                    if (v.isFinite()) values.add(v)
                }
                val bins = CsvData.histogram(values, 24)
                return ChartData(
                    kind = ChartKind.Histogram,
                    points = bins.map { ChartPoint("${binLabel(it.from)}–${binLabel(it.to)}", it.from, it.count.toDouble()) },
                    xLabel = xName,
                    yLabel = "Count",
                    truncated = 0,
                )
            }
            ChartKind.Scatter -> {
                if (spec.y == null) return ChartData(ChartKind.Scatter, emptyList(), xName, "", 0)
                val points = ArrayList<ChartPoint>()
                val step = maxOf(1, indexes.size / 3000)
                var i = 0
                while (i < indexes.size) {
                    val row = dataset.rows[indexes[i]]
                    val x = CellRules.toNumber(row[spec.x])
                    val y = CellRules.toNumber(row[spec.y])
                    if (x.isFinite() && y.isFinite()) points.add(ChartPoint("", x, y))
                    i += step
                }
                return ChartData(ChartKind.Scatter, points, xName, yName, 0, sampled = step > 1)
            }
            else -> Unit
        }

        class Group(var sum: Double = 0.0, var count: Int = 0, var min: Double = Double.POSITIVE_INFINITY, var max: Double = Double.NEGATIVE_INFINITY)

        val counting = spec.agg == Aggregate.Count || spec.y == null
        val groups = LinkedHashMap<String, Group>()
        for (r in indexes) {
            val row = dataset.rows[r]
            val label = if (CellRules.isMissing(row[spec.x])) "(empty)" else row[spec.x]
            val g = groups.getOrPut(label) { Group() }
            if (counting) {
                g.count++
            } else {
                val v = CellRules.toNumber(row[spec.y!!])
                if (v.isFinite()) {
                    g.sum += v
                    g.count++
                    if (v < g.min) g.min = v
                    if (v > g.max) g.max = v
                }
            }
        }
        var points = groups.map { (label, g) ->
            val value = when {
                counting -> g.count.toDouble()
                spec.agg == Aggregate.Sum -> g.sum
                spec.agg == Aggregate.Mean -> if (g.count != 0) g.sum / g.count else 0.0
                spec.agg == Aggregate.Min -> g.min
                else -> g.max
            }
            ChartPoint(label, CellRules.toNumber(label), value)
        }.filter { it.value.isFinite() }
        val yLabel = if (counting) "Count" else "${spec.agg.id} of $yName"

        if (spec.kind == ChartKind.Line || spec.kind == ChartKind.Area) {
            val numericX = points.all { it.x.isFinite() }
            val dates = !numericX && points.all { !JsDate.parse(it.label).isNaN() }
            points = when {
                numericX -> points.sortedWith { a, b -> sign(a.x - b.x) }
                dates -> {
                    val keys = points.associateWith { JsDate.parse(it.label) }
                    points.sortedWith { a, b -> sign(keys.getValue(a) - keys.getValue(b)) }
                }
                else -> {
                    val keys = points.associateWith { CsvCollator.sortKey(it.label) }
                    points.sortedWith { a, b -> keys.getValue(a).compareTo(keys.getValue(b)) }
                }
            }
            val limit = 2000
            return ChartData(spec.kind, points.take(limit), xName, yLabel, maxOf(0, points.size - limit))
        }

        points = points.sortedWith { a, b -> sign(b.value - a.value) }
        val limit = if (spec.kind == ChartKind.Pie) 8 else 30
        var truncated = 0
        if (points.size > limit) {
            truncated = points.size - limit
            points = if (spec.kind == ChartKind.Pie) {
                var other = 0.0
                for (p in points.subList(limit - 1, points.size)) other += p.value
                points.subList(0, limit - 1) + ChartPoint("Other", Double.NaN, other)
            } else {
                points.subList(0, limit)
            }
        }
        return ChartData(spec.kind, points, xName, yLabel, truncated)
    }

    private fun sign(d: Double): Int = if (d < 0) -1 else if (d > 0) 1 else 0

    /** `Number(x.toPrecision(4)).toLocaleString()`. */
    fun binLabel(x: Double): String = JsNumbers.jsToLocaleString(JsNumbers.jsToPrecision(x, 4).toDouble())

    /** The chart's number label (`R`): 1.2B, 3.4M, 56k, or four significant digits. */
    fun valueLabel(e: Double): String {
        val t = kotlin.math.abs(e)
        return when {
            t >= 1e9 -> JsNumbers.jsToFixed(e / 1e9, 1) + "B"
            t >= 1e6 -> JsNumbers.jsToFixed(e / 1e6, 1) + "M"
            t >= 1e4 -> JsNumbers.jsToFixed(e / 1e3, 0) + "k"
            else -> JsNumbers.jsToLocaleString(JsNumbers.jsToPrecision(e, 4).toDouble())
        }
    }
}
