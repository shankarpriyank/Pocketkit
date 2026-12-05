package app.pocketkit.registry

import app.pocketkit.engine.Preset
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Checks GeneratedTools.kt (written by tools/registry/generate.py) against the site's data:
 * tools/registry/registry.json from the same run, and readable/tool-chunk-map.json in the
 * local copy of the site.
 */
class ToolRegistryTest {
    private val tools = generatedTools()

    private val projectRoot: File by lazy {
        val fixtures = System.getProperty("pocketkit.fixtures") ?: fail("pocketkit.fixtures is not set")
        File(fixtures).absoluteFile.parentFile.parentFile
    }

    private val registryJson: Map<String, JsonObject> by lazy {
        val file = File(projectRoot, "tools/registry/registry.json")
        assertTrue(file.exists(), "Missing $file: run python3 -I tools/registry/generate.py")
        Json.parseToJsonElement(file.readText()).jsonObject.getValue("tools").jsonArray
            .map { it.jsonObject }
            .associateBy { it.getValue("id").jsonPrimitive.content }
    }

    /** id -> impl from readable/tool-chunk-map.json, or the copy the generator kept if the local copy is absent. */
    private val chunkMapImpls: Map<String, String> by lazy {
        val path = System.getProperty("pocketkit.chunkMap")
            ?: "${System.getProperty("user.home")}/Projects/jellykit-local/readable/tool-chunk-map.json"
        val file = File(path)
        if (file.exists()) {
            Json.parseToJsonElement(file.readText()).jsonObject.getValue("tools").jsonObject
                .mapValues { (_, v) -> v.jsonObject.getValue("impl").jsonPrimitive.content }
        } else {
            println("ToolRegistryTest: $file not found; using chunkMapImpl from registry.json")
            registryJson.mapValues { (_, v) -> v.getValue("chunkMapImpl").jsonPrimitive.content }
        }
    }

    @Test
    fun has547ToolsWithUniqueIds() {
        assertEquals(547, tools.size)
        assertEquals(547, tools.map { it.id }.toSet().size)
        tools.forEach { assertTrue(it.id.matches(Regex("[a-z0-9]+(-[a-z0-9]+)*")), "odd id ${it.id}") }
        assertEquals(tools, ToolRegistry.all)
        assertEquals("photo-editor", ToolRegistry["image-crop"]?.impl)
    }

    @Test
    fun everyCategoryIsValid() {
        tools.forEach { t ->
            assertTrue(t.category !in t.alsoIn, "${t.id} lists its own category in alsoIn")
            assertEquals(t.alsoIn.size, t.alsoIn.toSet().size, "${t.id} repeats an alsoIn category")
            val json = registryJson.getValue(t.id)
            assertEquals(t.category, Category.fromId(json.getValue("category").jsonPrimitive.content), t.id)
            assertEquals(t.alsoIn, json.getValue("alsoIn").jsonArray.map { Category.fromId(it.jsonPrimitive.content) }, t.id)
        }
        // The counts on the site's category pages include tools listed there through alsoIn.
        val site = mapOf(
            Category.Developer to 134, Category.Images to 99, Category.Pdf to 61, Category.Text to 68,
            Category.Data to 38, Category.Media to 41, Category.Utilities to 91, Category.Design to 45,
            Category.Security to 36, Category.Files to 17, Category.Social to 33, Category.Business to 32,
        )
        Category.entries.forEach { assertEquals(site[it], ToolRegistry.inCategory(it).size, "count for $it") }
    }

    @Test
    fun everyImplIsTheOneInTheChunkMap() {
        // tool-chunk-map.json reads `impl:` from `{id: ...}` object literals and falls back to the id.
        // The 102 tools built by factory helpers (er("camel-case", ...), an(...), ...) carry their impl
        // inside the helper, so the map shows the id there; the registry's impl ?? id is the real one.
        val factoryImpls = setOf(
            "case-converter", "document-generator", "formula-calculator", "pdf-studio",
            "social-image", "text-cleaner", "unit-converter",
        )
        assertEquals(tools.map { it.id }.toSet(), chunkMapImpls.keys)
        var factoryBuilt = 0
        tools.forEach { t ->
            val mapped = chunkMapImpls.getValue(t.id)
            if (t.impl != mapped) {
                assertEquals(t.id, mapped, "${t.id}: impl ${t.impl}, chunk map $mapped")
                assertTrue(t.impl in factoryImpls, "${t.id}: ${t.impl} is not a factory helper's impl")
                factoryBuilt++
            }
        }
        assertEquals(102, factoryBuilt)
        assertEquals(445, tools.size - factoryBuilt)
    }

    @Test
    fun has161DistinctImpls() {
        assertEquals(161, tools.map { it.impl }.toSet().size)
        // The chunk map's 261 counts each factory-built tool's id as its own implementation.
        assertEquals(261, chunkMapImpls.values.toSet().size)
    }

    @Test
    fun descriptionsAreShortSingleLines() {
        tools.forEach { t ->
            assertTrue(t.description.isNotBlank(), "${t.id} has no description")
            assertTrue('\n' !in t.description, "${t.id} description has a line break")
            assertTrue(!t.description.endsWith("."), "${t.id} description ends with a period")
            assertTrue(t.description.length <= 36, "${t.id} description is long: ${t.description}")
        }
        val over = tools.filter { it.description.length > 32 }.map { it.name }
        assertEquals(listOf("Split PDF"), over, "only the design's Split PDF line may pass 32 characters")
    }

    @Test
    fun usesTheApprovedDesignLines() {
        val design = mapOf(
            "Image Compressor" to "Make photos smaller",
            "Merge PDF" to "Join PDFs into one",
            "JSON Formatter" to "Tidy and check JSON",
            "QR Code Generator" to "Text or link to QR",
            "Case Converter" to "UPPER, lower, Title and more",
            "Photo Editor" to "Crop, rotate, adjust, draw",
            "Image Converter" to "JPG, PNG, WebP, HEIC",
            "Image Resizer" to "Exact size or percentage",
            "Image Cropper" to "Free or fixed ratio",
            "Remove Metadata" to "Strip location and camera data",
            "Blur & Redact" to "Hide faces and text",
            "Image Filters" to "Looks and effects",
            "Compress PDF" to "Smaller PDFs for email",
            "Split PDF" to "Pull out pages or cut it into parts",
            "PDF to Images" to "Each page as a JPG or PNG",
            "File Inspector" to "Type, size and what's inside",
            "ZIP Creator" to "Pack files into a .zip",
            "File Hash / Checksum" to "SHA-256 to check a download",
            "Trim Video" to "Keep just the moment you want",
            "Compress Video" to "Lower the size, keep the length",
            "Screenshot Studio" to "Frames and backgrounds",
            "Images to PDF" to "One PDF, a photo per page",
            "Image Combiner" to "Side by side or stacked",
            "Word Counter" to "Words, characters, reading time",
            "Password Generator" to "Strong passwords in a tap",
            "Unit Converter" to "Length, weight, temperature…",
            "Video to GIF" to "Turn a clip into a GIF",
        )
        design.forEach { (name, line) ->
            val tool = assertNotNull(tools.singleOrNull { it.name == name }, "no single tool named $name")
            assertEquals(line, tool.description, name)
        }
    }

    @Test
    fun presetsParse() {
        tools.forEach { t ->
            t.preset.values.forEach { (k, v) ->
                assertTrue(v is String || v is Boolean || v is Long || v is Double, "${t.id}: preset $k = $v (${v?.let { it::class }})")
            }
            val json = registryJson.getValue(t.id)["preset"]?.jsonObject ?: JsonObject(emptyMap())
            val parsed = Preset(json.mapValues { (_, v) -> jsonValue(v.jsonPrimitive) })
            assertEquals(parsed, t.preset, t.id)
        }
        assertEquals(Preset(mapOf("mode" to "crop")), ToolRegistry["image-crop"]?.preset)
        assertEquals(Preset(mapOf("case" to "camel")), ToolRegistry["camel-case"]?.preset)
        assertEquals(80L, ToolRegistry["image-optimizer"]?.preset?.get("quality"))
        assertEquals(true, ToolRegistry["remove-metadata"]?.preset?.get("strip"))
        assertEquals(Preset.Empty, ToolRegistry["social-image-maker"]?.preset)
    }

    @Test
    fun matchesRegistryJson() {
        assertEquals(tools.map { it.id }, registryJson.keys.toList())
        tools.forEach { t ->
            val j = registryJson.getValue(t.id)
            fun str(key: String) = j.getValue(key).jsonPrimitive.content
            fun list(key: String) = j[key]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
            assertEquals(str("name"), t.name, t.id)
            assertEquals(str("description"), t.description, t.id)
            assertEquals(str("impl"), t.impl, t.id)
            assertEquals(str("group"), t.group, t.id)
            assertEquals(list("accepts"), t.accepts, t.id)
            assertEquals(list("keywords"), t.keywords, t.id)
            assertEquals(j.getValue("priority").jsonPrimitive.int, t.priority, t.id)
            assertEquals(100 - j.getValue("sitePriority").jsonPrimitive.int, t.priority, t.id)
            assertEquals(j.getValue("featured").jsonPrimitive.booleanOrNull, t.featured, t.id)
            assertEquals(j.getValue("quick").jsonPrimitive.booleanOrNull, t.quick, t.id)
        }
    }

    @Test
    fun registryFieldsLookRight() {
        val vocabulary = setOf(
            "any", "image", "svg", "pdf", "csv", "json", "zip", "markdown", "text",
            "sql", "yaml", "xml", "html", "font", "audio", "video",
        )
        tools.forEach { t ->
            assertTrue(t.accepts.all { it in vocabulary }, "${t.id} accepts ${t.accepts}")
            assertTrue(t.priority in 0..100, "${t.id} priority ${t.priority}")
            assertTrue(t.keywords.isNotEmpty(), "${t.id} has no keywords")
            assertEquals(t.keywords.size, t.keywords.map { it.lowercase() }.toSet().size, "${t.id} repeats keywords")
        }
        assertEquals(0, ToolRegistry["pdf-studio"]?.priority) // the site's highest, 100
        assertEquals(100, ToolRegistry["regex-library"]?.priority) // the site's default, 0
        assertEquals(34, tools.count { it.featured })
        assertEquals(15, tools.count { it.quick })
    }

    @Test
    fun everyToolHasAGroup() {
        val groups = tools.groupBy { it.category }.mapValues { (_, list) ->
            list.map { assertNotNull(it.group, "${it.id} has no group") }.toSet()
        }
        groups.forEach { (category, set) -> assertTrue(set.size in 3..6, "$category has groups $set") }
        val images = groups.getValue(Category.Images)
        assertTrue(images.containsAll(setOf("Edit", "Convert", "Effects", "Inspect")), "images groups $images")
        assertTrue(images.size <= 5, "images groups $images")
    }

    @Test
    fun everydaySearchesFindTheRightTool() {
        fun finds(query: String, id: String) {
            val words = query.lowercase().split(' ')
            val tool = ToolRegistry[id] ?: fail("no tool $id")
            val haystack = (listOf(tool.name) + tool.keywords).map { it.lowercase() }
            assertTrue(haystack.any { it.contains(query.lowercase()) }, "\"$query\" is not a keyword of $id")
            assertTrue(words.all { w -> haystack.any { it.contains(w) } }, "\"$query\" doesn't match $id word by word")
        }
        finds("shrink a photo", "image-compress")
        finds("remove location from photo", "remove-metadata")
        finds("join two PDFs", "pdf-merge")
        finds("compress files", "zip-create")
        listOf("image-compress", "image-optimizer", "batch-compress", "pdf-compress", "video-compress", "zip-create")
            .forEach { finds("smaller", it); finds("reduce", it) }
    }

    private fun jsonValue(p: JsonPrimitive): Any = when {
        p.isString -> p.content
        p.booleanOrNull != null -> p.booleanOrNull!!
        p.longOrNull != null -> p.longOrNull!!
        else -> p.doubleOrNull ?: fail("unparsable preset value $p")
    }
}
