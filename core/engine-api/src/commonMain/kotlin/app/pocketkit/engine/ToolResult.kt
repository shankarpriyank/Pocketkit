package app.pocketkit.engine

sealed interface ToolResult {
    val summary: Summary?

    data class Text(
        val value: String,
        val format: TextFormat = TextFormat.Plain,
        override val summary: Summary? = null,
        /** Extra structured output shown under the text (stats, top words). */
        val sections: List<ReportSection> = emptyList(),
        /** Name used when the text is saved as a file, for example `data.json`. */
        val fileName: String? = null,
        val mimeType: String = "text/plain",
    ) : ToolResult

    data class Files(
        val files: List<LocalFile>,
        override val summary: Summary? = null,
        /** Before and after rows: Size 4.8 MB to 1.1 MB. */
        val comparison: List<Comparison> = emptyList(),
        /** Per-file outcome for batches, problems first. */
        val items: List<FileOutcome> = emptyList(),
    ) : ToolResult

    data class Report(
        val sections: List<ReportSection>,
        override val summary: Summary? = null,
        /** Plain-text version for Copy all and Share. */
        val plainText: String? = null,
    ) : ToolResult

    data class Image(
        val image: RasterImage,
        val fileName: String,
        override val summary: Summary? = null,
    ) : ToolResult
}

enum class TextFormat { Plain, Mono, Json, Xml, Yaml, Sql, Csv, Markdown, Html }

/** The headline area above a result. Every field is optional. */
data class Summary(
    /** Big line: "77% smaller", "Valid JSON", "3.107". */
    val headline: String? = null,
    /** Small line under it: "Done in 3 seconds", "129 bits · would take centuries to guess". */
    val detail: String? = null,
    val chips: List<Chip> = emptyList(),
    /** Strength meter or similar, 0 to 1. */
    val meter: Meter? = null,
    /** A warning or tip shown in a soft banner. */
    val notice: Notice? = null,
)

data class Chip(val label: String, val tone: Tone = Tone.Neutral)

data class Meter(val fraction: Float, val label: String, val tone: Tone)

data class Notice(val text: String, val tone: Tone = Tone.Warning)

enum class Tone { Neutral, Success, Warning, Danger, Accent }

data class ReportSection(
    val title: String? = null,
    val items: List<ReportItem>,
    val style: SectionStyle = SectionStyle.Rows,
)

enum class SectionStyle {
    /** Label on the left, value on the right. */
    Rows,

    /** A grid of big numbers with small labels: 248 Words. */
    Metrics,

    /** Label, a bar sized by [ReportItem.fraction], and the value. */
    Bars,

    /** Short values as chips (tags, detected types). */
    Chips,

    /** Each item is a block of monospace text (hashes, keys) with its own copy button. */
    Copyable,
}

data class ReportItem(
    val label: String,
    val value: String,
    /** For bars: 0 to 1. */
    val fraction: Float? = null,
    val tone: Tone = Tone.Neutral,
)

data class Comparison(val label: String, val before: String, val after: String)

data class FileOutcome(val name: String, val detail: String, val ok: Boolean)

/** A picture made by an engine, as ARGB pixels. The platform encodes it to PNG when saving. */
class RasterImage(val width: Int, val height: Int, val argb: IntArray) {
    init {
        require(argb.size == width * height) { "Expected ${width * height} pixels, got ${argb.size}" }
    }
}
