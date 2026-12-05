package app.pocketkit.engine

/**
 * One native implementation behind one or more registry tools.
 *
 * Many of the 547 tools are presets of the same implementation (for example `json-validator` is
 * `json-studio` with a preset), so an engine is keyed by its implementation id and receives the
 * tool's preset through [spec] and through the merged [Options] passed to [run].
 *
 * Engines are pure Kotlin: no Android or iOS types, so they live in `commonMain`.
 * Cancellation comes from coroutines: long engines should call `ensureActive()` or `yield()`.
 */
interface ToolEngine {
    /** Implementation id from the registry, for example `password-generator`. */
    val implId: String

    /** How the shell presents this engine. The preset is the registry preset of the tool being opened. */
    fun spec(preset: Preset = Preset.Empty): ToolSpec

    /**
     * False for a preset whose behaviour isn't ported yet (for example a file mode of a text tool).
     * Such tools stay hidden, exactly like tools without an engine.
     */
    fun supports(preset: Preset): Boolean = true

    /**
     * Runs the tool. [options] already holds the spec defaults, then the preset, then the user's choices.
     * Throw [ToolException] for problems the person can act on (invalid JSON, damaged file, too large).
     */
    suspend fun run(
        input: ToolInput,
        options: Options,
        progress: (Float) -> Unit = {},
    ): ToolResult
}

/** A tool's registry preset, for example `{ "mode": "crop" }`. Values are String, Boolean, Long or Double. */
data class Preset(val values: Map<String, Any?>) {
    operator fun get(key: String): Any? = values[key]
    fun string(key: String): String? = values[key]?.toString()

    companion object {
        val Empty = Preset(emptyMap())
    }
}

/** A file the engine reads or writes, already copied into the job's private cache folder. */
data class LocalFile(
    /** Absolute path on the device. */
    val path: String,
    /** Display name including extension, for example `IMG_2041.jpg`. */
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
)

sealed interface ToolInput {
    data object None : ToolInput
    data class Text(val value: String) : ToolInput
    /** Copied into the job's cache folder before the engine sees them. */
    data class Files(val files: List<LocalFile>) : ToolInput
}

/** Problems the person can act on. The shell shows each with its own designed error state. */
sealed interface ToolError {
    val message: String

    /** The input text is not valid for this tool (bad JSON, bad number). Line and column are 1-based. */
    data class InvalidInput(override val message: String, val line: Int? = null, val column: Int? = null) : ToolError

    /** A file looks damaged or only partly downloaded. */
    data class Damaged(val fileName: String, override val message: String = "This file can't be opened") : ToolError

    /** A file is bigger than this tool can handle on a phone. */
    data class TooLarge(val fileName: String, val limitBytes: Long, override val message: String = "This file is too large") : ToolError

    /** A PDF or archive needs a password. */
    data class NeedsPassword(val fileName: String, override val message: String = "This file needs a password") : ToolError

    /** The file type or feature isn't supported yet. */
    data class Unsupported(override val message: String) : ToolError
}

class ToolException(val error: ToolError) : Exception(error.message)

/** Shorthand used by engines: `fail(ToolError.InvalidInput("Unexpected token"))`. */
fun fail(error: ToolError): Nothing = throw ToolException(error)
