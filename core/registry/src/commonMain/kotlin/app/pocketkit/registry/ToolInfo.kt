package app.pocketkit.registry

import app.pocketkit.engine.Preset

/** One of the 547 tools. Many tools share an implementation and differ only by [preset]. */
data class ToolInfo(
    /** Stable id from the site, for example `json-validator`. Used in routes, favourites and shortcuts. */
    val id: String,
    /** Display name, for example "JSON Validator". */
    val name: String,
    /** One short line under the name, for example "Tidy and check JSON". */
    val description: String,
    val category: Category,
    /** Other categories the site also lists this tool in. */
    val alsoIn: List<Category> = emptyList(),
    /** Implementation id; the tool is available when an engine exists for it. */
    val impl: String,
    val preset: Preset = Preset.Empty,
    /** Input kinds the tool accepts, from the site: text, json, csv, image, pdf, video, audio, zip... */
    val accepts: List<String> = emptyList(),
    /** Lower is more important; the site sorts by it. */
    val priority: Int = 100,
    val featured: Boolean = false,
    val quick: Boolean = false,
    /** Extra words people search with: "shrink", "smaller", "reduce". */
    val keywords: List<String> = emptyList(),
    /** Sub-group inside the category for the filter chips on a category page: "Edit", "Convert". */
    val group: String? = null,
)

enum class Category(
    val id: String,
    val label: String,
    /** Under the name on Browse: "Compress, resize, crop, convert". */
    val blurb: String,
    /** Under the title on the category page: "photos, screenshots and graphics". */
    val tagline: String,
) {
    Images("images", "Images", "Compress, resize, crop, convert", "photos, screenshots and graphics"),
    Pdf("pdf", "PDF", "Merge, split, compress, sign", "documents, scans and forms"),
    Developer("developer", "Developer", "JSON, Base64, JWT, regex", "formatters, encoders and checkers"),
    Text("text", "Text", "Count, change case, clean up", "words, lines and writing"),
    Data("data", "Data", "CSV, JSON, YAML, charts", "tables, files and charts"),
    Media("media", "Media", "Trim, GIF, frames, audio", "video, audio and GIFs"),
    Utilities("utilities", "Utilities", "Units, QR codes, calculators", "everyday converters and calculators"),
    Design("design", "Design", "Colours, gradients, SVG", "colours, icons and graphics"),
    Security("security", "Security", "Passwords, hashes, encryption", "passwords, hashes and secrets"),
    Files("files", "Files", "ZIP, checksums, file info", "archives, checksums and file info"),
    Social("social", "Social", "Posts, captions, images", "posts, captions and profile images"),
    Business("business", "Business", "Invoices, margins, calculators", "invoices, prices and margins");

    companion object {
        fun fromId(id: String): Category? = entries.firstOrNull { it.id == id }
    }
}
