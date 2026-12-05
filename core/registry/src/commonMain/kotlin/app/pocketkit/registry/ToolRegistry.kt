package app.pocketkit.registry

/**
 * All 547 tools, generated from the registry decoded out of the local copy of the site
 * by `tools/registry/generate.py`. Availability is decided at runtime by the engine catalog.
 */
object ToolRegistry {
    val all: List<ToolInfo> by lazy { generatedTools() }

    private val byId: Map<String, ToolInfo> by lazy { all.associateBy { it.id } }

    operator fun get(id: String): ToolInfo? = byId[id]

    fun inCategory(category: Category): List<ToolInfo> =
        all.filter { it.category == category || category in it.alsoIn }
}
