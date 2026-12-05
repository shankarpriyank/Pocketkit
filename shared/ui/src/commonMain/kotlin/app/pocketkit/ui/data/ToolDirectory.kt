package app.pocketkit.ui.data

import app.pocketkit.engine.EngineCatalog
import app.pocketkit.engine.InputSpec
import app.pocketkit.registry.Category
import app.pocketkit.registry.ToolInfo

/**
 * The tools the app can actually run: registry tools whose implementation has an engine.
 * Everything that lists, counts, searches or matches tools goes through here, so unported tools
 * never show up anywhere (counts grow as engines land).
 */
class ToolDirectory(allTools: List<ToolInfo>, private val catalog: EngineCatalog) {

    val available: List<ToolInfo> = allTools.filter { catalog.supports(it.impl, it.preset) }.sortedWith(byImportance)
    private val byId = available.associateBy { it.id }

    operator fun get(id: String): ToolInfo? = byId[id]

    val totalCount: Int get() = available.size

    fun inCategory(category: Category): List<ToolInfo> =
        available.filter { it.category == category || category in it.alsoIn }

    fun count(category: Category): Int = inCategory(category).size

    /** Categories that have at least one available tool, in the design's order. */
    val categories: List<Category> get() = Category.entries.filter { count(it) > 0 }

    /** Sub-groups of a category for its filter chips, with counts, in first-seen order. */
    fun groups(category: Category): List<Pair<String, Int>> =
        inCategory(category).mapNotNull { it.group }.groupingBy { it }.eachCount().toList()

    /** Featured tools for "Popular to start with" on first launch. */
    fun popular(limit: Int = 4): List<ToolInfo> {
        val featured = available.filter { it.featured }
        return (featured + available.filterNot { it.featured }).take(limit)
    }

    // ---- search ----

    data class Hit(val tool: ToolInfo, val score: Int, val matchedTokens: List<String>, val viaKeyword: String?)

    fun search(query: String): List<Hit> {
        val tokens = tokenize(query)
        if (tokens.isEmpty()) return emptyList()
        val phrase = normalize(query)
        return available.mapNotNull { tool -> score(tool, tokens, phrase) }
            .sortedWith(compareByDescending<Hit> { it.score }.thenBy { it.tool.priority }.thenBy { it.tool.name })
    }

    private fun score(tool: ToolInfo, tokens: List<String>, phrase: String): Hit? {
        val name = normalize(tool.name)
        val nameWords = name.split(' ')
        val keywords = tool.keywords.map(::normalize)
        val keywordWords = keywords.flatMap { it.split(' ') }
        val descWords = normalize(tool.description).split(' ')
        val idWords = tool.id.split('-')
        var total = 0
        var viaKeyword: String? = null
        for (token in tokens) {
            val s = when {
                nameWords.any { it == token } -> 60
                nameWords.any { it.startsWith(token) } -> 45
                idWords.any { it.startsWith(token) } -> 30
                keywordWords.any { it == token } -> 35
                keywordWords.any { it.startsWith(token) } -> 25
                descWords.any { it.startsWith(token) } -> 18
                tool.category.label.lowercase().startsWith(token) -> 10
                else -> 0
            }
            if (s == 0) return null // every word must match somewhere
            if (s in 18..35 && viaKeyword == null) viaKeyword = keywords.firstOrNull { k -> k.split(' ').any { it.startsWith(token) } }
            total += s
        }
        if (name == phrase) total += 400
        else if (name.startsWith(phrase)) total += 200
        else if (name.contains(phrase)) total += 100
        if (keywords.any { it == phrase }) total += 120
        if (tool.featured) total += 5
        val nameHit = tokens.all { t -> nameWords.any { it.startsWith(t) } }
        return Hit(tool, total, tokens, if (nameHit) null else viaKeyword)
    }

    /** Closest names for "You might mean", when nothing matches. */
    fun closest(query: String, limit: Int = 3): List<ToolInfo> {
        val tokens = tokenize(query)
        if (tokens.isEmpty()) return emptyList()
        val scored = available.map { tool ->
            val words = (normalize(tool.name).split(' ') + tool.keywords.flatMap { normalize(it).split(' ') }).filter { it.length > 1 }
            val best = tokens.sumOf { token ->
                words.maxOfOrNull { word -> similarity(token, word) } ?: 0.0
            } / tokens.size
            tool to best
        }
        return scored.filter { it.second >= 0.45 }
            .sortedWith(compareByDescending<Pair<ToolInfo, Double>> { it.second }.thenBy { it.first.priority })
            .take(limit).map { it.first }
    }

    // ---- files ----

    /** Tools that open files of this type, best match first. */
    fun forFiles(mimeTypes: List<String>, extensions: List<String>, inputSpecOf: (ToolInfo) -> InputSpec?): List<ToolInfo> {
        val kinds = mimeTypes.zip(extensions).flatMap { (mime, ext) -> acceptKinds(mime, ext) }.toSet()
        if (kinds.isEmpty()) return emptyList()
        return available.filter { tool ->
            tool.accepts.any { it in kinds } || inputSpecOf(tool).acceptsAny(mimeTypes, extensions)
        }.sortedWith(compareBy<ToolInfo> { tool ->
            // Tools made for this exact type before generic ones (e.g. CSV tools before text tools for a .csv).
            val specific = tool.accepts.indexOfFirst { it in kinds && it != "text" && it != "any" && it != "file" }
            if (specific >= 0) 0 else 1
        }.thenByDescending { it.featured }.thenBy { it.priority })
    }

    /** Tools that work with any file (inspector, hash, zip, base64), for unsupported types. */
    fun forAnyFile(): List<ToolInfo> = available.filter { "any" in it.accepts || "file" in it.accepts }

    companion object {
        private val byImportance = compareBy<ToolInfo> { it.priority }.thenByDescending { it.featured }.thenBy { it.name }

        private val stopWords = setOf("a", "an", "the", "to", "from", "my", "into", "of", "for", "and", "with", "on", "in", "two", "some", "i", "want", "how", "do")

        fun normalize(s: String): String =
            s.lowercase().replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

        fun tokenize(s: String): List<String> =
            normalize(s).split(' ').filter { it.isNotEmpty() && it !in stopWords }
                .map { singular(it) }.ifEmpty { normalize(s).split(' ').filter { it.isNotEmpty() } }

        private fun singular(w: String): String = when {
            w.length > 4 && w.endsWith("ies") -> w.dropLast(3) + "y"
            w.length > 3 && w.endsWith("s") && !w.endsWith("ss") -> w.dropLast(1)
            else -> w
        }

        /** 0..1, from edit distance, with a bonus when one word starts the other. */
        fun similarity(a: String, b: String): Double {
            if (a == b) return 1.0
            if (b.startsWith(a) || a.startsWith(b)) return 0.8 * minOf(a.length, b.length) / maxOf(a.length, b.length) + 0.2
            if (a.length >= 4 && b.length >= 4 && (a.contains(b) || b.contains(a))) return 0.7
            val d = levenshtein(a, b)
            return 1.0 - d.toDouble() / maxOf(a.length, b.length)
        }

        private fun levenshtein(a: String, b: String): Int {
            val prev = IntArray(b.length + 1) { it }
            val cur = IntArray(b.length + 1)
            for (i in 1..a.length) {
                cur[0] = i
                for (j in 1..b.length) {
                    cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                }
                cur.copyInto(prev)
            }
            return prev[b.length]
        }

        /** The registry's `accepts` words a file of this type satisfies. */
        fun acceptKinds(mime: String, ext: String): List<String> {
            val m = mime.lowercase()
            val e = ext.lowercase()
            val kinds = mutableListOf<String>()
            when {
                m.startsWith("image/") -> kinds += listOf("image", "images")
                m == "application/pdf" || e == "pdf" -> kinds += "pdf"
                m.startsWith("video/") -> kinds += listOf("video", "media")
                m.startsWith("audio/") -> kinds += listOf("audio", "media")
                m.contains("zip") || e == "zip" -> kinds += listOf("zip", "archive")
            }
            when (e) {
                "csv", "tsv" -> kinds += listOf("csv", "text")
                "json" -> kinds += listOf("json", "text")
                "md", "markdown" -> kinds += listOf("markdown", "text")
                "yaml", "yml" -> kinds += listOf("yaml", "text")
                "xml" -> kinds += listOf("xml", "text")
                "sql" -> kinds += listOf("sql", "text")
                "html", "htm" -> kinds += listOf("html", "text")
                "txt", "log" -> kinds += "text"
                "svg" -> kinds += listOf("svg", "image")
            }
            if (m == "text/csv") kinds += "csv"
            if (m == "application/json") kinds += "json"
            if (m.startsWith("text/") && "text" !in kinds) kinds += "text"
            return kinds.distinct()
        }

        private fun InputSpec?.acceptsAny(mimes: List<String>, exts: List<String>): Boolean {
            val accepts = when (this) {
                is InputSpec.Text -> acceptsFiles
                is InputSpec.Files -> accepts
                else -> return false
            }
            return mimes.zip(exts).any { (mime, ext) ->
                accepts.any { a ->
                    when {
                        a.startsWith(".") -> a.substring(1).equals(ext, ignoreCase = true)
                        a.endsWith("/*") -> mime.startsWith(a.dropLast(1))
                        else -> a.equals(mime, ignoreCase = true)
                    }
                }
            }
        }
    }
}
