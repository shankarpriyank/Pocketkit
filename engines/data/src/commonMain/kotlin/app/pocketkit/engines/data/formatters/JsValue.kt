package app.pocketkit.engines.data.formatters

/**
 * A JavaScript value as the site's code sees it after `JSON.parse` or a YAML load:
 * null, boolean, number (a double), string, array or plain object.
 */
sealed interface JsValue

data object JsNull : JsValue

data class JsBool(val value: Boolean) : JsValue

data class JsNumber(val value: Double) : JsValue

data class JsString(val value: String) : JsValue

class JsArray(val items: MutableList<JsValue> = ArrayList()) : JsValue

/**
 * A plain JavaScript object. Property order follows the language rules the site depends on:
 * keys that are array indices ("0" to "4294967294", no leading zeros) come first in numeric order,
 * then every other key in insertion order. Setting an existing key keeps its position.
 */
class JsObject : JsValue {
    private val map = LinkedHashMap<String, JsValue>()
    private var hasIndexKeys = false
    private var cachedKeys: List<String>? = null

    val size: Int get() = map.size

    operator fun get(key: String): JsValue? = map[key]

    fun containsKey(key: String): Boolean = map.containsKey(key)

    operator fun set(key: String, value: JsValue) {
        if (!map.containsKey(key)) {
            cachedKeys = null
            if (isArrayIndex(key)) hasIndexKeys = true
        }
        map[key] = value
    }

    /** `Object.keys(obj)`. */
    fun keys(): List<String> {
        cachedKeys?.let { return it }
        val keys = if (!hasIndexKeys) {
            map.keys.toList()
        } else {
            val indices = map.keys.filter(::isArrayIndex).sortedBy { it.toLong() }
            indices + map.keys.filterNot(::isArrayIndex)
        }
        cachedKeys = keys
        return keys
    }

    /** `Object.entries(obj)`. */
    fun entries(): List<Pair<String, JsValue>> = keys().map { it to map.getValue(it) }

    companion object {
        /** True for canonical array-index strings, which JavaScript orders before other keys. */
        fun isArrayIndex(key: String): Boolean {
            if (key.isEmpty() || key.length > 10) return false
            if (key.length > 1 && key[0] == '0') return false
            for (c in key) if (c !in '0'..'9') return false
            return key.toLong() <= 4294967294L
        }
    }
}

/** JavaScript's `typeof x === "object"` for the values we model (true for null, arrays and objects). */
internal val JsValue.isJsObjectType: Boolean get() = this is JsNull || this is JsArray || this is JsObject

/** JavaScript's `String(x)` for primitives, and `Array.prototype.join` semantics for arrays. */
internal fun JsValue.jsString(): String = when (this) {
    JsNull -> "null"
    is JsBool -> if (value) "true" else "false"
    is JsNumber -> app.pocketkit.engine.JsNumbers.jsToString(value)
    is JsString -> value
    is JsArray -> items.joinToString(",") { if (it is JsNull) "" else it.jsString() }
    is JsObject -> "[object Object]"
}
