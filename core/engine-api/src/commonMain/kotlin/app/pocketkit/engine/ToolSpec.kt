package app.pocketkit.engine

/**
 * Everything the shell needs to draw a tool. Every tool uses the same pattern
 * (input, options, result, then Save, Share or Copy), and [layout] picks which of the
 * designed variations of that pattern fits.
 */
data class ToolSpec(
    val implId: String,
    val input: InputSpec,
    val options: List<OptionSpec> = emptyList(),
    val layout: ToolLayout,
    val runMode: RunMode,
    /** What the result can be turned into. */
    val output: OutputSpec = OutputSpec(),
    /** True for jobs that can take more than a few seconds; the shell runs them in a foreground service. */
    val longRunning: Boolean = false,
    /** Optional one-line help shown under the input, for example "Uses Kotlin (Java) regex rules". */
    val note: String? = null,
)

/** Which designed variation of the tool screen to use. */
enum class ToolLayout {
    /** Text in, live results under it. Word Counter. */
    Text,

    /** No input; the result sits on top and options below it. Password Generator. */
    Generator,

    /** Text in, formatted code out, with an "Edit input" switch. JSON Formatter. */
    Code,

    /** A file in, a report of fields out. Image Metadata. */
    Report,

    /** Files in, files out, with before and after. Image Compressor, Merge PDF. */
    Files,

    /** Fields in, a big result and a table out. Unit Converter and every calculator. */
    Calculator,

    /** Options in, a picture out. QR Code Generator. */
    Image,
}

sealed interface RunMode {
    /** Runs again whenever input or options change (debounced). */
    data object Live : RunMode

    /** Runs when the main button is pressed. [label] is the verb on the button, for example "Compress". */
    data class OnAction(val label: String) : RunMode
}

sealed interface InputSpec {
    data object None : InputSpec

    data class Text(
        val placeholder: String,
        /** File types that can be opened into the text box, as MIME types or `.ext`. Empty means text only. */
        val acceptsFiles: List<String> = emptyList(),
        val mono: Boolean = false,
        /** Largest text the tool accepts, in characters. */
        val maxChars: Int = 5_000_000,
    ) : InputSpec

    data class Files(
        /** MIME types or patterns such as `image/` + `*`, or `.ext`. */
        val accepts: List<String>,
        val multiple: Boolean,
        /** Shown in the empty state: "Choose photos to compress". */
        val chooseTitle: String,
        /** Shown under the title: "JPG, PNG, WebP or HEIC". */
        val typesLabel: String,
        val maxBytesEach: Long? = null,
        /** True when the input is photos or video, so the system Photo Picker is offered first. */
        val media: Boolean = false,
    ) : InputSpec
}

data class OutputSpec(
    val canCopy: Boolean = true,
    val canSave: Boolean = true,
    val canShare: Boolean = true,
)

/** A control in the Options card. Keys match the site's preset keys so presets apply directly. */
sealed interface OptionSpec {
    val key: String
    val label: String
    /** Show only when another option has one of these values. */
    val visibleWhen: Condition?

    data class Slider(
        override val key: String,
        override val label: String,
        val min: Double,
        val max: Double,
        val step: Double,
        val default: Double,
        /** Shown after the value: "%", " px", " fps". */
        val unit: String = "",
        val subtitle: String? = null,
        override val visibleWhen: Condition? = null,
    ) : OptionSpec

    data class Choice(
        override val key: String,
        override val label: String,
        val choices: List<ChoiceItem>,
        val default: String,
        /** Chips for a handful of short choices, a dropdown for long lists (units, languages). */
        val style: ChoiceStyle = ChoiceStyle.Chips,
        override val visibleWhen: Condition? = null,
    ) : OptionSpec

    data class Toggle(
        override val key: String,
        override val label: String,
        val default: Boolean,
        val subtitle: String? = null,
        override val visibleWhen: Condition? = null,
    ) : OptionSpec

    data class TextField(
        override val key: String,
        override val label: String,
        val default: String = "",
        val placeholder: String = "",
        val keyboard: Keyboard = Keyboard.Text,
        /** Fixed suffix shown in the field, for example `.pdf`. */
        val suffix: String? = null,
        val multiline: Boolean = false,
        override val visibleWhen: Condition? = null,
    ) : OptionSpec

    data class ColorOption(
        override val key: String,
        override val label: String,
        /** `#rrggbb`. */
        val default: String,
        val palette: List<String> = emptyList(),
        override val visibleWhen: Condition? = null,
    ) : OptionSpec
}

data class ChoiceItem(val value: String, val label: String)

enum class ChoiceStyle { Chips, Dropdown }

enum class Keyboard { Text, Number, Decimal, Password, Url, Email, Phone }

data class Condition(val key: String, val values: Set<String>)
