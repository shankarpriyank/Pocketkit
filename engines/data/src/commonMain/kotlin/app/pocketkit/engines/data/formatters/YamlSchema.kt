package app.pocketkit.engines.data.formatters

import kotlin.math.pow

internal const val TAG_STR = "tag:yaml.org,2002:str"
internal const val TAG_NULL = "tag:yaml.org,2002:null"
internal const val TAG_BOOL = "tag:yaml.org,2002:bool"
internal const val TAG_INT = "tag:yaml.org,2002:int"
internal const val TAG_FLOAT = "tag:yaml.org,2002:float"
internal const val TAG_SEQ = "tag:yaml.org,2002:seq"
internal const val TAG_MAP = "tag:yaml.org,2002:map"
internal const val TAG_TIMESTAMP = "tag:yaml.org,2002:timestamp"
internal const val TAG_MERGE = "tag:yaml.org,2002:merge"

/** JavaScript `parseInt(digits, radix)` for strings of valid digits, rounded the way JavaScript rounds. */
internal fun jsParseIntDigits(digits: String, radix: Int): Double {
    if (digits.isEmpty()) return Double.NaN
    if (radix == 10) return digits.toDouble()
    val bitsPerDigit = when (radix) {
        2 -> 1
        8 -> 3
        16 -> 4
        else -> error("radix $radix")
    }
    val bits = StringBuilder()
    for (c in digits) {
        val v = c.digitToInt(radix)
        for (b in bitsPerDigit - 1 downTo 0) bits.append(if ((v shr b) and 1 == 1) '1' else '0')
    }
    val s = bits.toString().trimStart('0')
    if (s.isEmpty()) return 0.0
    if (s.length <= 53) return s.toLong(2).toDouble()
    var mantissa = s.substring(0, 53).toLong(2)
    val rest = s.substring(53)
    val half = rest[0] == '1'
    val sticky = rest.indexOf('1', 1) >= 0
    if (half && (sticky || (mantissa and 1L) == 1L)) mantissa++
    return mantissa.toDouble() * 2.0.pow(rest.length)
}

/** JavaScript `parseFloat`: the longest decimal prefix, or NaN. */
internal fun jsParseFloat(text: String): Double {
    val s = text.jsTrim()
    val m = Regex("[+-]?(Infinity|([0-9]+\\.?[0-9]*|\\.[0-9]+)([eE][+-]?[0-9]+)?)").find(s)
    if (m == null || m.range.first != 0) return Double.NaN
    val v = m.value
    return when {
        v.endsWith("Infinity") -> if (v.startsWith("-")) Double.NEGATIVE_INFINITY else Double.POSITIVE_INFINITY
        else -> v.toDouble()
    }
}

/** JavaScript `Number(text)` for the plain decimal forms the schemas pass it. */
private fun jsNumberOfDecimal(text: String): Double = if (text.isEmpty()) 0.0 else text.toDouble()

private val JSON_INT = Regex("-?(?:0|[1-9][0-9]*)")
private val EXPLICIT_INT = Regex("[-+]?0b[0-1]+|[-+]?0o[0-7]+|[-+]?0x[0-9a-fA-F]+|[-+]?[0-9]+")
private val JSON_FLOAT = Regex("-?(?:0|[1-9][0-9]*)(?:\\.[0-9]*)?(?:[eE][-+]?[0-9]+)?")
private val EXPLICIT_FLOAT = Regex(
    "[-+]?[0-9]+(?:\\.[0-9]*)?(?:[eE][-+]?[0-9]+)?|[-+]?\\.[0-9]+(?:[eE][-+]?[0-9]+)?|[-+]?\\.(?:inf|Inf|INF)|\\.(?:nan|NaN|NAN)",
)
private val INF_NAN = Regex("[-+]?\\.(?:inf|Inf|INF)|\\.(?:nan|NaN|NAN)")
private val YAML11_INT = Regex(
    "[-+]?0b[0-1_]+|[-+]?0[0-7_]+|[-+]?0x[0-9a-fA-F_]+|[-+]?[0-9][0-9_]*(?::[0-5]?[0-9])+|[-+]?(?:0|[1-9][0-9_]*)",
)
private val CORE_INT = Regex("0o[0-7]+|0x[0-9a-fA-F]+|[-+]?[0-9]+")
private val YAML11_FLOAT = Regex(
    "[-+]?(?:(?:[0-9][0-9_]*)?\\.[0-9_]*)(?:[eE][-+][0-9]+)?|[-+]?[0-9][0-9_]*(?::[0-5]?[0-9])+\\.[0-9_]*|[-+]?\\.(?:inf|Inf|INF)|\\.(?:nan|NaN|NAN)",
)
private val DATE_ONLY = Regex("([0-9][0-9][0-9][0-9])-([0-9][0-9])-([0-9][0-9])")
private val DATE_TIME = Regex(
    "([0-9][0-9][0-9][0-9])-([0-9][0-9]?)-([0-9][0-9]?)(?:[Tt]|[ \\t]+)([0-9][0-9]?):([0-9][0-9]):([0-9][0-9])(?:\\.([0-9]*))?(?:[ \\t]*(Z|([-+])([0-9][0-9]?)(?::([0-9][0-9]))?))?",
)

/** Sign handling shared by the int resolvers: returns the sign and the rest. */
private fun splitSign(s: String): Pair<Double, String> = when {
    s.startsWith("-") -> -1.0 to s.substring(1)
    s.startsWith("+") -> 1.0 to s.substring(1)
    else -> 1.0 to s
}

private fun parsePrefixedInt(text: String): Double {
    val (sign, body) = splitSign(text)
    return when {
        body.startsWith("0b") -> sign * jsParseIntDigits(body.substring(2), 2)
        body.startsWith("0o") -> sign * jsParseIntDigits(body.substring(2), 8)
        body.startsWith("0x") -> sign * jsParseIntDigits(body.substring(2), 16)
        else -> sign * jsParseIntDigits(body, 10)
    }
}

private fun parseInfNanOrFloat(text: String): Double {
    var n = text.lowercase()
    val sign = if (n.startsWith("-")) -1.0 else 1.0
    if (n.startsWith("+") || n.startsWith("-")) n = n.substring(1)
    if (n == ".inf") return if (sign == 1.0) Double.POSITIVE_INFINITY else Double.NEGATIVE_INFINITY
    if (n == ".nan") return Double.NaN
    return sign * jsParseFloat(n)
}

/** Scalar resolution with the library's JSON_SCHEMA, used when loading. */
internal object JsonSchemaResolver {

    /** Implicit resolution of a plain scalar. */
    fun resolvePlain(s: String): JsValue {
        val first = s.firstOrNull()
        if (first == 'n') {
            if (s == "null") return JsNull
        } else if (first == 't' || first == 'f') {
            if (s == "true") return JsBool(true)
            if (s == "false") return JsBool(false)
        } else if (first == '-' || (first != null && first in '0'..'9')) {
            resolveInt(s, explicit = false)?.let { return it }
            resolveFloat(s, explicit = false)?.let { return it }
        }
        return JsString(s)
    }

    fun resolveNull(s: String, explicit: Boolean): JsValue? = if (s == "null" || (explicit && s == "")) JsNull else null

    fun resolveBool(s: String): JsValue? = when (s) {
        "true" -> JsBool(true)
        "false" -> JsBool(false)
        else -> null
    }

    fun resolveInt(s: String, explicit: Boolean): JsValue? {
        if (explicit) {
            if (!EXPLICIT_INT.matches(s)) return null
        } else if (!JSON_INT.matches(s)) {
            return null
        }
        val value = parsePrefixedInt(s)
        return if (value.isFinite()) JsNumber(value) else null
    }

    fun resolveFloat(s: String, explicit: Boolean): JsValue? {
        if (explicit) {
            if (!EXPLICIT_FLOAT.matches(s)) return null
            val value = parseInfNanOrFloat(s)
            val lower = s.lowercase().trimStart('+', '-')
            if (lower == ".inf" || lower == ".nan") return JsNumber(value)
            return if (value.isFinite()) JsNumber(value) else null
        }
        if (!JSON_FLOAT.matches(s)) return null
        val value = s.toDouble()
        return if (value.isFinite()) JsNumber(value) else null
    }
}

/**
 * The tag the library's default (YAML 1.1) schema would give a plain scalar. The presenter quotes
 * a string whenever this is not `str`, so `yes`, `1_000` or `2026-01-01` round-trip as strings.
 */
internal object DefaultSchemaResolver {
    private val NULLS = setOf("", "~", "null", "Null", "NULL")
    private val TRUES = setOf("true", "True", "TRUE", "y", "Y", "yes", "Yes", "YES", "on", "On", "ON")
    private val FALSES = setOf("false", "False", "FALSE", "n", "N", "no", "No", "NO", "off", "Off", "OFF")

    fun implicitTag(s: String): String {
        val first = s.firstOrNull()
        val candidates: List<String> = when {
            first == null -> listOf(TAG_NULL)
            first == '~' -> listOf(TAG_NULL)
            first == 'n' || first == 'N' -> listOf(TAG_NULL, TAG_BOOL)
            first in "yYtTfFoO" -> listOf(TAG_BOOL)
            first == '-' || first == '+' -> listOf(TAG_INT, TAG_FLOAT)
            first == '.' -> listOf(TAG_FLOAT)
            first in '0'..'9' -> listOf(TAG_INT, TAG_FLOAT, TAG_TIMESTAMP)
            first == '<' -> listOf(TAG_MERGE)
            else -> emptyList()
        }
        for (tag in candidates) {
            val resolved = when (tag) {
                TAG_NULL -> s in NULLS
                TAG_BOOL -> s in TRUES || s in FALSES
                TAG_INT -> resolvesAsInt(s)
                TAG_FLOAT -> resolvesAsFloat(s)
                TAG_TIMESTAMP -> resolvesAsTimestamp(s)
                TAG_MERGE -> s == "<<"
                else -> false
            }
            if (resolved) return tag
        }
        return TAG_STR
    }

    private fun yaml11Int(s: String): Double? {
        if (!YAML11_INT.matches(s)) return null
        var t = s.replace("_", "")
        val (sign, body) = splitSign(t)
        t = body
        val value = when {
            t.startsWith("0b") -> sign * jsParseIntDigits(t.substring(2), 2)
            t.startsWith("0x") -> sign * jsParseIntDigits(t.substring(2), 16)
            t.contains(':') -> {
                var total = 0.0
                for (part in t.split(":")) total = 60 * total + jsNumberOfDecimal(part)
                sign * total
            }
            t != "0" && t.startsWith("0") -> sign * jsParseIntDigits(t, 8)
            else -> sign * jsParseIntDigits(t, 10)
        }
        return value
    }

    private fun resolvesAsInt(s: String): Boolean {
        val v = yaml11Int(s)
        if (v != null && v.isFinite()) return true
        if (!CORE_INT.matches(s)) return false
        return parsePrefixedInt(s).isFinite()
    }

    private fun resolvesAsFloat(s: String): Boolean {
        if (YAML11_FLOAT.matches(s)) {
            var n = s.lowercase().replace("_", "")
            val sign = if (n.startsWith("-")) -1.0 else 1.0
            if (n.startsWith("+") || n.startsWith("-")) n = n.substring(1)
            if (n == ".inf" || n == ".nan") return true
            val value = if (n.contains(':')) {
                var total = 0.0
                for (part in n.split(":")) total = 60 * total + (if (part.isEmpty()) 0.0 else part.toDoubleOrNull() ?: Double.NaN)
                total * sign
            } else {
                sign * jsParseFloat(n)
            }
            if (value.isFinite() || INF_NAN.matches(s)) return true
        }
        if (!EXPLICIT_FLOAT.matches(s)) return false
        val value = parseInfNanOrFloat(s)
        return value.isFinite() || INF_NAN.matches(s)
    }

    private fun daysInMonth(year: Int, month: Int): Int = when (month) {
        2 -> if ((year % 4 == 0 && year % 100 != 0) || year % 400 == 0) 29 else 28
        4, 6, 9, 11 -> 30
        else -> 31
    }

    private fun validDate(year: Int, month: Int, day: Int): Boolean = month in 1..12 && day in 1..daysInMonth(year, month)

    private fun resolvesAsTimestamp(s: String): Boolean {
        DATE_ONLY.matchEntire(s)?.let { m ->
            val (y, mo, d) = m.destructured
            return validDate(y.toInt(), mo.toInt(), d.toInt())
        }
        val m = DATE_TIME.matchEntire(s) ?: return false
        val g = m.groupValues
        val hour = g[4].toInt()
        val minute = g[5].toInt()
        val second = g[6].toInt()
        if (hour > 23 || minute > 59 || second > 59) return false
        if (!validDate(g[1].toInt(), g[2].toInt(), g[3].toInt())) return false
        if (g[9].isNotEmpty()) {
            val tzHour = g[10].toInt()
            val tzMinute = if (g[11].isEmpty()) 0 else g[11].toInt()
            if (tzHour > 23 || tzMinute > 59) return false
        }
        return true
    }
}
