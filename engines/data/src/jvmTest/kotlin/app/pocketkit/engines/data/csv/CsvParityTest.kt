package app.pocketkit.engines.data.csv

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test

/** Every helper of the site's csv worker against the fixtures written from the site's own code. */
class CsvParityTest {

    @Test fun parseMatchesPapaParseAndParseCsv() {
        val m = Mismatches("parseCsv")
        for (c in CsvFixtures.cases("parse.json")) {
            val input = c["input"].str!!
            val header = c["header"]!!.bool
            val label = "parse(${input.take(80)}, header=$header)"
            val p = CsvData.parse(input, header)
            m.check("$label columns", c["columns"]!!.strings, p.dataset.columns)
            m.check("$label rows", c["rows"]!!.rows, p.dataset.rows)
            m.check("$label delimiter", c["delimiter"].str, p.delimiter)
            m.check("$label warnings", c["warnings"]!!.strings, p.warnings)
        }
        m.assertNone()
    }

    @Test fun profileMatches() {
        val m = Mismatches("profileDataset")
        for (c in CsvFixtures.cases("profile.json")) {
            val header = c["header"]!!.bool
            val text = CsvFixtures.corpus.getValue(c["name"].str!!)
            val parsed = CsvData.parse(text, header)
            val p = CsvData.profile(parsed.dataset, parsed.delimiter)
            val e = c["profile"]!!.jsonObject
            val label = "${c["name"].str} header=$header"
            m.check("$label rowCount", e["rowCount"]!!.jsonPrimitive.int, p.rowCount)
            m.check("$label columnCount", e["columnCount"]!!.jsonPrimitive.int, p.columnCount)
            m.check("$label missingCells", e["missingCells"]!!.jsonPrimitive.int, p.missingCells)
            m.check("$label missingRatio", e["missingRatio"].str, num(p.missingRatio))
            m.check("$label duplicateRows", e["duplicateRows"]!!.jsonPrimitive.int, p.duplicateRows)
            m.check("$label delimiter", e["delimiter"].str, p.delimiter)
            val cols = e["columns"]!!.jsonArray.map { it.jsonObject }
            m.check("$label columns", cols.map { listOf(it["name"].str, it["type"].str, it["missing"].str, it["unique"].str) },
                p.columns.map { listOf(it.name, it.type.id, it.missing.toString(), it.unique.toString()) })
        }
        m.assertNone()
    }

    @Test fun columnStatsMatch() {
        val m = Mismatches("columnStats")
        for (c in CsvFixtures.cases("stats.json")) {
            val text = CsvFixtures.corpus.getValue(c["name"].str!!)
            val parsed = CsvData.parse(text, c["header"]!!.bool)
            val col = c["col"]!!.jsonPrimitive.int
            val type = ColumnType.entries.first { it.id == c["type"].str }
            val s = CsvData.columnStats(parsed.dataset, col, type)
            val e = c["stats"]!!.jsonObject
            val label = "${c["name"].str} col=$col type=${type.id}"
            m.check("$label counts", listOf(e["name"].str, e["count"].str, e["missing"].str, e["unique"].str),
                listOf(s.name, s.count.toString(), s.missing.toString(), s.unique.toString()))
            m.check("$label top", e["top"]!!.jsonArray.map { it.jsonArray.let { p -> p[0].str to p[1].jsonPrimitive.int } }, s.top)
            m.check("$label lengths", listOf(e["minLength"].str, e["maxLength"].str), listOf(s.minLength?.toString(), s.maxLength?.toString()))
            val n = s.numbers
            m.check("$label min/max", listOf(e["min"].str, e["max"].str, e["minIsNumber"]!!.bool.toString()),
                if (n != null) listOf(num(n.min), num(n.max), "true") else listOf(s.minText, s.maxText, "false"))
            m.check("$label sum/mean/median/std", listOf(e["sum"].str, e["mean"].str, e["median"].str, e["std"].str),
                listOf(n?.sum?.let(::num), n?.mean?.let(::num), n?.median?.let(::num), n?.std?.let(::num)))
            m.check("$label histogram", e["histogram"]?.jsonArray?.map { h -> h.jsonObject.let { listOf(it["from"].str, it["to"].str, it["count"].str) } },
                n?.histogram?.map { listOf(num(it.from), num(it.to), it.count.toString()) })
        }
        m.assertNone()
    }

    @Test fun queryIndexesMatch() {
        val m = Mismatches("queryIndexes")
        for (c in CsvFixtures.cases("query.json")) {
            val (parsed, profile) = CsvFixtures.loads.getValue(c["name"].str!!)
            val idx = CsvQuery.indexes(parsed.dataset, profile.types, c.q())
            m.check("${c["name"].str} ${c["q"]}", c["indexes"]!!.ints, idx)
        }
        m.assertNone()
    }

    @Test fun cleaningMatches() {
        val m = Mismatches("applyClean")
        for (c in CsvFixtures.cases("clean.json")) {
            val (parsed, _) = CsvFixtures.loads.getValue(c["name"].str!!)
            val opJson = c["op"]!!.jsonObject
            val result = CsvClean.apply(parsed.dataset, cleanOp(opJson))
            val label = "${c["name"].str} $opJson"
            m.check("$label summary", c["summary"].str, result.summary)
            m.check("$label columns", c["columns"]!!.strings, result.dataset.columns)
            m.check("$label rows", c["rows"]!!.rows, result.dataset.rows)
        }
        m.assertNone()
    }

    private fun cleanOp(o: JsonObject): CleanOp {
        val col = o["col"]?.jsonPrimitive?.int ?: 0
        return when (o["op"].str) {
            "trim" -> CleanOp.Trim
            "dedupe" -> CleanOp.Dedupe
            "removeEmptyRows" -> CleanOp.RemoveEmptyRows
            "removeEmptyColumns" -> CleanOp.RemoveEmptyColumns
            "findReplace" -> CleanOp.FindReplace(
                cols = (o["cols"] as? kotlinx.serialization.json.JsonArray)?.ints,
                find = o["find"].str!!,
                replace = o["replace"].str!!,
                regex = o["regex"]!!.bool,
                caseSensitive = o["caseSensitive"]!!.bool,
                wholeCell = o["wholeCell"]!!.bool,
            )
            "rename" -> CleanOp.Rename(col, o["name"].str!!)
            "case" -> CleanOp.ChangeCase(col, o["mode"].str!!)
            "convert" -> CleanOp.Convert(col, o["to"].str!!)
            "fillMissing" -> CleanOp.FillMissing(col, o["value"].str!!)
            "split" -> CleanOp.Split(col, o["delimiter"].str!!, o["keep"]!!.bool)
            "merge" -> CleanOp.Merge(o["cols"]!!.ints, o["separator"].str!!, o["name"].str!!, o["keep"]!!.bool)
            "deleteColumn" -> CleanOp.DeleteColumn(col)
            else -> error("unknown op $o")
        }
    }

    @Test fun chartsMatch() {
        val m = Mismatches("chartData")
        for (c in CsvFixtures.cases("chart.json")) {
            val (parsed, profile) = CsvFixtures.loads.getValue(c["name"].str!!)
            val state = c["state"]!!.jsonObject
            val spec = CsvChart.spec(
                profile,
                ChartKind.of(state["kind"].str ?: "bar"),
                state["x"]?.jsonPrimitive?.int,
                state["y"]?.jsonPrimitive?.int,
                Aggregate.of(state["agg"].str ?: "count"),
            )
            val label = "${c["name"].str} $state ${c["q"]}"
            val es = c["spec"]!!.jsonObject
            m.check("$label spec", listOf(es["kind"].str, es["x"].str, es["y"].str, es["agg"].str), listOf(spec.kind.id, spec.x.toString(), spec.y?.toString(), spec.agg.id))
            val idx = CsvQuery.indexes(parsed.dataset, profile.types, c.q())
            val d = CsvChart.data(parsed.dataset, idx, spec)
            val e = c["result"]!!.jsonObject
            m.check("$label meta", listOf(e["kind"].str, e["xLabel"].str, e["yLabel"].str, e["truncated"].str, e["sampled"].str),
                listOf(d.kind.id, d.xLabel, d.yLabel, d.truncated.toString(), d.sampled?.toString()))
            m.check("$label points", e["points"]!!.jsonArray.map { p -> p.jsonObject.let { listOf(it["label"].str, it["x"].str, it["value"].str) } },
                d.points.map { listOf(it.label, num(it.x), num(it.value)) })
            m.check("$label labels", c["labels"]!!.strings, d.points.map { CsvChart.valueLabel(it.value) })
        }
        m.assertNone()
    }

    @Test fun exportMatches() {
        val m = Mismatches("export")
        for (c in CsvFixtures.cases("export.json")) {
            val expected = c["text"].str
            if (c["dataset"] != null) {
                val ds = c["dataset"]!!.jsonObject
                val actual = CsvExport.delimited(Dataset(ds["columns"]!!.strings, ds["rows"]!!.rows), c["delimiter"].str!!)
                m.check("tricky ${c["delimiter"]}", expected, actual)
                continue
            }
            val (parsed, profile) = CsvFixtures.loads.getValue(c["name"].str!!)
            val format = c["format"].str!!
            val idx = if (c["q"] != null) CsvQuery.indexes(parsed.dataset, profile.types, c.q()) else null
            val actual = if (format == "json") {
                CsvExport.jsonRecords(parsed.dataset, profile.types, idx)
            } else {
                CsvExport.delimited(parsed.dataset, CsvExport.delimiterFor(format, parsed.delimiter), idx)
            }
            m.check("${c["name"].str} $format ${c["q"]}", expected, actual)
        }
        m.assertNone()
    }

    @Test fun dateParseMatchesV8() {
        val m = Mismatches("Date.parse")
        for (c in CsvFixtures.cases("dates.json")) {
            val s = c["s"].str!!
            val v = JsDate.parse(s)
            m.check("Date.parse(${s.take(60)})", c["v"].str, num(v))
            if (!v.isNaN()) m.check("toISOString(${s.take(60)})", c["iso"].str, JsDate.toIsoString(v))
        }
        m.assertNone()
    }

    @Test fun numbersAndMissingMatch() {
        val m = Mismatches("toNumber / isMissing")
        for (c in CsvFixtures.cases("numbers.json")) {
            val s = c["s"].str!!
            m.check("toNumber(${s.take(60)})", c["v"].str, num(CellRules.toNumber(s)))
            m.check("isMissing(${s.take(60)})", c["missing"]!!.bool, CellRules.isMissing(s))
        }
        m.assertNone()
    }

    @Test fun collationMatchesIcu() {
        val m = Mismatches("Intl.Collator compare")
        for (c in CsvFixtures.cases("collation.json")) {
            val a = c["a"].str!!
            val b = c["b"].str!!
            m.check("compare(\"$a\", \"$b\")", c["c"]!!.jsonPrimitive.int, CsvCollator.compare(a, b))
        }
        m.assertNone()
    }

    @Test fun numberFormattingMatches() {
        val m = Mismatches("formatting")
        for (c in CsvFixtures.cases("format.json")) {
            val x = c["x"].str!!.let { if (it == "-0") -0.0 else it.toDouble() }
            val label = c["x"].str
            m.check("formatNumber($label)", c["formatNumber"].str, JsText.formatNumber(x))
            m.check("formatNumber($label, 4)", c["formatNumber4"].str, JsText.formatNumber(x, 4))
            m.check("formatPercent($label)", c["formatPercent"].str, JsText.formatPercent(x))
            if (x.isFinite()) {
                m.check("chartLabel($label)", c["chartLabel"].str, CsvChart.valueLabel(x))
                m.check("histogramLabel($label)", c["histogramLabel"].str, CsvChart.binLabel(x))
            }
            m.check("toLocaleString($label)", c["localeString"].str, JsText.locale(x))
        }
        m.assertNone()
    }
}
