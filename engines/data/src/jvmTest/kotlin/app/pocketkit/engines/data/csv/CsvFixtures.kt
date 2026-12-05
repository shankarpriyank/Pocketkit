package app.pocketkit.engines.data.csv

import app.pocketkit.engine.JsNumbers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.test.fail

/** Reads parity/fixtures/csv-studio, written by parity/harness/csv-studio/harness.mjs. */
internal object CsvFixtures {
    private val dir: File by lazy {
        val root = System.getProperty("pocketkit.fixtures") ?: error("Set the pocketkit.fixtures system property")
        File(root, "csv-studio")
    }

    fun cases(name: String): List<JsonObject> = Json.parseToJsonElement(File(dir, name).readText()).jsonArray.map { it.jsonObject }

    val corpus: Map<String, String> by lazy {
        Json.parseToJsonElement(File(dir, "corpus.json").readText()).jsonObject.mapValues { it.value.jsonPrimitive.content }
    }

    /** Loaded datasets the way the site's worker loads them. */
    val loads: Map<String, Pair<Parsed, Profile>> by lazy {
        corpus.mapValues { (_, text) ->
            val parsed = CsvData.parse(text, true)
            parsed to CsvData.profile(parsed.dataset, parsed.delimiter)
        }
    }
}

/** How the harness writes numbers: `String(x)`, or "-0". */
internal fun num(x: Double): String = if (x == 0.0 && 1.0 / x < 0) "-0" else JsNumbers.jsToString(x)

internal val JsonElement?.str: String? get() = if (this == null || this is JsonNull) null else jsonPrimitive.content
internal val JsonElement.strings: List<String> get() = jsonArray.map { it.jsonPrimitive.content }
internal val JsonElement.rows: List<List<String>> get() = jsonArray.map { it.strings }
internal val JsonElement.ints: List<Int> get() = jsonArray.map { it.jsonPrimitive.int }
internal val JsonElement.bool: Boolean get() = jsonPrimitive.booleanOrNull ?: false

internal fun JsonObject.q(): Query {
    val q = this["q"]?.jsonObject ?: return Query()
    val filters = q["filters"]?.jsonArray?.map {
        val f = it.jsonObject
        Filter(f["col"]!!.jsonPrimitive.int, FilterOp.of(f["op"].str!!)!!, f["value"].str ?: "")
    } ?: emptyList()
    val sort = (q["sort"] as? JsonObject)?.let { Sort(it["col"]!!.jsonPrimitive.int, it["dir"].str == "desc") }
    return Query(q["search"].str ?: "", filters, sort)
}

/** Collects mismatches and fails once with the first few, so one run shows the whole picture. */
internal class Mismatches(private val what: String) {
    private val items = ArrayList<String>()
    var checked = 0
        private set

    fun check(label: String, expected: Any?, actual: Any?) {
        checked++
        if (expected != actual) items.add("$label\n    expected: ${show(expected)}\n    actual:   ${show(actual)}")
    }

    private fun show(v: Any?): String = v.toString().replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t").take(600)

    fun assertNone() {
        if (items.isNotEmpty()) fail("$what: ${items.size} of $checked differ\n" + items.take(12).joinToString("\n"))
    }
}
