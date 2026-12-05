package app.pocketkit.engine

/**
 * Option values for one run: the spec's defaults, then the tool's preset, then the person's choices.
 * Values are String, Boolean, Long, Int or Double; the getters convert between them leniently,
 * the way the site's JavaScript does.
 */
class Options(val values: Map<String, Any?>) {
    operator fun get(key: String): Any? = values[key]

    fun string(key: String, default: String = ""): String = values[key]?.toString() ?: default

    fun bool(key: String, default: Boolean = false): Boolean = when (val v = values[key]) {
        null -> default
        is Boolean -> v
        is Number -> v.toDouble() != 0.0
        is String -> v.equals("true", ignoreCase = true) || v == "1"
        else -> default
    }

    fun double(key: String, default: Double = 0.0): Double = when (val v = values[key]) {
        null -> default
        is Number -> v.toDouble()
        is String -> v.trim().toDoubleOrNull() ?: default
        is Boolean -> if (v) 1.0 else 0.0
        else -> default
    }

    fun int(key: String, default: Int = 0): Int = when (val v = values[key]) {
        null -> default
        is Number -> v.toInt()
        is String -> v.trim().toDoubleOrNull()?.toInt() ?: default
        is Boolean -> if (v) 1 else 0
        else -> default
    }

    fun long(key: String, default: Long = 0): Long = when (val v = values[key]) {
        null -> default
        is Number -> v.toLong()
        is String -> v.trim().toDoubleOrNull()?.toLong() ?: default
        else -> default
    }

    fun with(key: String, value: Any?): Options = Options(values + (key to value))

    override fun toString(): String = "Options($values)"

    companion object {
        val Empty = Options(emptyMap())

        /** Defaults from [spec], then [preset], then [user]. */
        fun merge(spec: ToolSpec, preset: Preset, user: Map<String, Any?>): Options {
            val defaults = spec.options.associate { it.key to it.defaultValue() }
            return Options(defaults + preset.values + user)
        }
    }
}

fun OptionSpec.defaultValue(): Any = when (this) {
    is OptionSpec.Slider -> default
    is OptionSpec.Choice -> default
    is OptionSpec.Toggle -> default
    is OptionSpec.TextField -> default
    is OptionSpec.ColorOption -> default
}

/** True when [option] should be shown for the current [options]. */
fun Options.isVisible(option: OptionSpec): Boolean {
    val condition = option.visibleWhen ?: return true
    return string(condition.key) in condition.values
}
