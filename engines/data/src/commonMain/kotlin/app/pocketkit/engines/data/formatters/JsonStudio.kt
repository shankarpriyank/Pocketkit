package app.pocketkit.engines.data.formatters

import app.pocketkit.engine.JsNumbers

/** The json worker's `analyze` statistics. */
data class JsonStats(
    val depth: Int,
    val objects: Int,
    val arrays: Int,
    val keys: Int,
    val uniqueKeys: Int,
    val strings: Int,
    val numbers: Int,
    val booleans: Int,
    val nulls: Int,
)

/** The pure parts of the site's JSON Studio: statistics, schema inference, table/CSV, and its size helpers. */
object JsonStudio {

    fun stats(root: JsValue): JsonStats {
        var depth = 0
        var objects = 0
        var arrays = 0
        var keys = 0
        var strings = 0
        var numbers = 0
        var booleans = 0
        var nulls = 0
        val unique = HashSet<String>()
        val stack = ArrayList<Pair<JsValue, Int>>()
        stack.add(root to 1)
        while (stack.isNotEmpty()) {
            val (value, level) = stack.removeAt(stack.size - 1)
            if (level > depth) depth = level
            when (value) {
                is JsArray -> {
                    arrays++
                    for (i in value.items.indices.reversed()) stack.add(value.items[i] to level + 1)
                }
                is JsObject -> {
                    objects++
                    for (k in value.keys()) {
                        keys++
                        unique.add(k)
                        stack.add(value[k]!! to level + 1)
                    }
                }
                is JsString -> strings++
                is JsNumber -> numbers++
                is JsBool -> booleans++
                JsNull -> nulls++
            }
        }
        return JsonStats(depth, objects, arrays, keys, unique.size, strings, numbers, booleans, nulls)
    }

    // ------------------------------------------------------------ schema

    private val DATE_TIME = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}[T ][0-9]{2}:[0-9]{2}(:[0-9]{2}(\\.[0-9]+)?)?(Z|[+-][0-9]{2}:?[0-9]{2})?")
    private val DATE = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")
    private val UUID = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    private val IPV4 = Regex("([0-9]{1,3}\\.){3}[0-9]{1,3}")

    private fun isEmail(s: String): Boolean {
        if (s.any { it.isJsWhitespace() }) return false
        val at = s.indexOf('@')
        if (at <= 0 || s.indexOf('@', at + 1) != -1) return false
        val domain = s.substring(at + 1)
        for (i in 1 until domain.length - 1) if (domain[i] == '.') return true
        return false
    }

    private fun isUri(s: String): Boolean {
        val colon = s.indexOf(':')
        if (colon < 1) return false
        val first = s[0]
        if (!(first in 'a'..'z' || first in 'A'..'Z')) return false
        for (i in 1 until colon) {
            val c = s[i]
            if (!(c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '+' || c == '.' || c == '-')) return false
        }
        if (!s.startsWith("//", colon + 1)) return false
        val rest = s.substring(colon + 3)
        return rest.isNotEmpty() && rest.none { it.isJsWhitespace() }
    }

    private fun stringFormat(s: String): String? = when {
        DATE_TIME.matches(s) -> "date-time"
        DATE.matches(s) -> "date"
        isEmail(s) -> "email"
        isUri(s) -> "uri"
        UUID.matches(s) -> "uuid"
        IPV4.matches(s) -> "ipv4"
        else -> null
    }

    private fun obj(vararg pairs: Pair<String, JsValue>): JsObject = JsObject().also { o -> pairs.forEach { (k, v) -> o[k] = v } }

    private fun typesOf(schema: JsObject): List<String> = when (val t = schema["type"]) {
        null -> emptyList()
        is JsArray -> t.items.map { (it as JsString).value }
        is JsString -> listOf(t.value)
        else -> emptyList()
    }

    private fun mergeSchemas(t: JsObject, r: JsObject): JsObject {
        val n = typesOf(t)
        val s = typesOf(r)
        if (n.isEmpty()) return r
        if (s.isEmpty()) return t
        if (n.size == 1 && s.size == 1 && n[0] == s[0]) {
            return when (n[0]) {
                "object" -> {
                    val props = JsObject()
                    (t["properties"] as? JsObject)?.entries()?.forEach { (k, v) -> props[k] = v }
                    (r["properties"] as? JsObject)?.entries()?.forEach { (k, v) ->
                        val existing = props[k]
                        props[k] = if (existing != null) mergeSchemas(existing as JsObject, v as JsObject) else v
                    }
                    val rRequired = (r["required"] as? JsArray)?.items?.map { (it as JsString).value }
                    val required = (t["required"] as? JsArray)?.items.orEmpty().filter { rRequired?.contains((it as JsString).value) == true }
                    obj("type" to JsString("object"), "properties" to props, "required" to JsArray(required.toMutableList()))
                }
                "array" -> obj(
                    "type" to JsString("array"),
                    "items" to mergeSchemas((t["items"] as? JsObject) ?: JsObject(), (r["items"] as? JsObject) ?: JsObject()),
                )
                "string" -> {
                    val tf = (t["format"] as? JsString)?.value
                    val rf = (r["format"] as? JsString)?.value
                    if (tf == rf) t else obj("type" to JsString("string"))
                }
                else -> t
            }
        }
        val union = LinkedHashSet<String>().apply {
            addAll(n)
            addAll(s)
        }
        if ("integer" in union && "number" in union) union.remove("integer")
        if (listOf(t, r).any { schema -> typesOf(schema).any { it == "object" || it == "array" } }) {
            return obj("anyOf" to JsArray(mutableListOf(t, r)))
        }
        val list = union.toList()
        return obj("type" to if (list.size == 1) JsString(list[0]) else JsArray(list.map { JsString(it) as JsValue }.toMutableList()))
    }

    private fun inferSchema(value: JsValue): JsObject = when (value) {
        JsNull -> obj("type" to JsString("null"))
        is JsBool -> obj("type" to JsString("boolean"))
        is JsNumber -> {
            val x = value.value
            obj("type" to JsString(if (x.isFinite() && kotlin.math.floor(x) == x) "integer" else "number"))
        }
        is JsString -> {
            val format = stringFormat(value.value)
            if (format != null) obj("type" to JsString("string"), "format" to JsString(format)) else obj("type" to JsString("string"))
        }
        is JsObject -> {
            val props = JsObject()
            val keys = value.keys()
            // `r[key] = schema` on a plain object: "__proto__" sets the prototype instead of a property.
            for (k in keys) if (k != "__proto__") props[k] = inferSchema(value[k]!!)
            obj("type" to JsString("object"), "properties" to props, "required" to JsArray(keys.map { JsString(it) as JsValue }.toMutableList()))
        }
        is JsArray -> if (value.items.isEmpty()) {
            obj("type" to JsString("array"), "items" to JsObject())
        } else {
            obj("type" to JsString("array"), "items" to value.items.map(::inferSchema).reduce(::mergeSchemas))
        }
    }

    /** The worker's `schema`: a draft 2020-12 schema, printed with two spaces. */
    fun schemaText(value: JsValue): String {
        val schema = JsObject()
        schema["\$schema"] = JsString("https://json-schema.org/draft/2020-12/schema")
        for ((k, v) in inferSchema(value).entries()) schema[k] = v
        return JsonPrinter.stringify(schema, "  ")
    }

    // ------------------------------------------------------------ table / CSV

    class Records(val path: String, val records: List<JsValue>)

    /** `findRecords`: the array the table view shows. */
    fun findRecords(value: JsValue): Records? = when (value) {
        is JsArray -> Records("$", value.items)
        is JsObject -> {
            val hit = value.entries().firstOrNull { (_, v) -> v is JsArray && v.items.isNotEmpty() && v.items[0].isJsObjectType }
            if (hit != null) Records("$.${hit.first}", (hit.second as JsArray).items) else Records("$", listOf(value))
        }
        else -> null
    }

    class Table(val columns: List<String>, val rows: List<JsObject>)

    /** JavaScript `obj[key] = value`: assigning "__proto__" changes the prototype, so no property appears. */
    private fun JsObject.assign(key: String, value: JsValue) {
        if (key != "__proto__") this[key] = value
    }

    private fun flatten(t: JsValue, prefix: String, out: JsObject, depth: Int) {
        if (t is JsNull || !t.isJsObjectType || depth > 32) {
            out.assign(prefix.ifEmpty { "value" }, t)
            return
        }
        if (t is JsArray) {
            if (t.items.all { it is JsNull || !it.isJsObjectType }) {
                out.assign(prefix.ifEmpty { "value" }, JsString(t.items.joinToString("; ") { if (it is JsNull) "" else it.jsString() }))
            } else {
                t.items.forEachIndexed { i, item -> flatten(item, if (prefix.isNotEmpty()) "$prefix.$i" else i.toString(), out, depth + 1) }
            }
            return
        }
        val entries = (t as JsObject).entries()
        if (entries.isEmpty() && prefix.isNotEmpty()) out.assign(prefix, JsString(""))
        for ((k, v) in entries) flatten(v, if (prefix.isNotEmpty()) "$prefix.$k" else k, out, depth + 1)
    }

    /** `toTable` with `flat: true`: nested keys flattened with dots. */
    fun toTable(records: List<JsValue>): Table {
        val columns = ArrayList<String>()
        val seen = HashSet<String>()
        val rows = records.map { record ->
            val row = JsObject()
            flatten(record, "", row, 0)
            for (k in row.keys()) if (seen.add(k)) columns.add(k)
            row
        }
        return Table(columns, rows)
    }

    private fun cellText(value: JsValue?): String = when (value) {
        null, JsNull -> ""
        is JsArray, is JsObject -> JsonPrinter.stringify(value)
        else -> value.jsString()
    }

    /** PapaParse `unparse` as `jsonToCsv` calls it: delimiter ",", newline "\n", quotes only when needed. */
    private fun csvField(value: String): String {
        val escaped = value.replace("\"", "\"\"")
        val needsQuotes = escaped.contains('\r') || escaped.contains('\n') || escaped.contains('"') || escaped.contains('﻿') ||
            escaped.contains(',') || escaped.startsWith(" ") || escaped.endsWith(" ")
        return if (needsQuotes) "\"$escaped\"" else escaped
    }

    class NotTabular : Exception("This JSON value is not an object or array, so it can't be turned into rows.")

    /** The worker's `csv`. Throws [NotTabular] for a lone string, number, boolean or null. */
    fun toCsv(value: JsValue): String {
        val found = findRecords(value) ?: throw NotTabular()
        val table = toTable(found.records)
        val sb = StringBuilder()
        val hasHeader = table.columns.isNotEmpty()
        if (hasHeader) {
            sb.append(table.columns.joinToString(",") { csvField(it) })
            if (table.rows.isNotEmpty()) sb.append('\n')
        }
        for ((i, row) in table.rows.withIndex()) {
            val width = if (hasHeader) table.columns.size else 0
            val emptyRow = hasHeader && width == 0
            for (b in 0 until width) {
                if (b > 0 && !emptyRow) sb.append(',')
                sb.append(csvField(cellText(row[table.columns[b]])))
            }
            if (i < table.rows.size - 1) sb.append('\n')
        }
        return sb.toString()
    }

    // ------------------------------------------------------------ helpers from the site's format module

    /** `formatBytes(n, 1)`. */
    fun formatBytes(bytes: Double): String {
        if (!bytes.isFinite()) return "-"
        if (bytes < 1024) return "${JsNumbers.jsToString(bytes)} B"
        val units = listOf("B", "KB", "MB", "GB", "TB")
        var unit = 0
        var a = bytes
        while (a >= 1024 && unit < units.size - 1) {
            a /= 1024
            unit++
        }
        return "${JsNumbers.jsToFixed(a, if (a >= 100) 0 else 1)} ${units[unit]}"
    }

    /** `formatNumber(n)` in en-US. */
    fun formatNumber(x: Double): String = if (x.isFinite()) JsNumbers.jsToLocaleString(x, 0, 2) else "-"
}
