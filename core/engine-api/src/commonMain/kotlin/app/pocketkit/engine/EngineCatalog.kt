package app.pocketkit.engine

/**
 * Every engine the app ships, keyed by implementation id.
 * A registry tool is available only when its implementation has an engine here.
 */
class EngineCatalog(engines: List<ToolEngine>) {
    private val byImpl: Map<String, ToolEngine> = engines.associateBy { it.implId }

    init {
        val duplicates = engines.groupBy { it.implId }.filterValues { it.size > 1 }.keys
        require(duplicates.isEmpty()) { "Duplicate engines for $duplicates" }
    }

    operator fun get(implId: String): ToolEngine? = byImpl[implId]
    fun has(implId: String): Boolean = implId in byImpl

    /** True when an engine exists for [implId] and handles [preset]. */
    fun supports(implId: String, preset: Preset): Boolean = byImpl[implId]?.supports(preset) == true
    val implIds: Set<String> get() = byImpl.keys
}
