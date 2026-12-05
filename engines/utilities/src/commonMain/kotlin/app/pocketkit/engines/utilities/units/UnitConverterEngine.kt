package app.pocketkit.engines.utilities.units

import app.pocketkit.engine.ChoiceItem
import app.pocketkit.engine.ChoiceStyle
import app.pocketkit.engine.Condition
import app.pocketkit.engine.InputSpec
import app.pocketkit.engine.Keyboard
import app.pocketkit.engine.Notice
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.OutputSpec
import app.pocketkit.engine.Preset
import app.pocketkit.engine.ReportItem
import app.pocketkit.engine.ReportSection
import app.pocketkit.engine.RunMode
import app.pocketkit.engine.SectionStyle
import app.pocketkit.engine.Summary
import app.pocketkit.engine.Tone
import app.pocketkit.engine.ToolEngine
import app.pocketkit.engine.ToolError
import app.pocketkit.engine.ToolInput
import app.pocketkit.engine.ToolLayout
import app.pocketkit.engine.ToolResult
import app.pocketkit.engine.ToolSpec
import app.pocketkit.engine.fail

/**
 * Jellykit's `unit-converter`: eleven categories (length, area, volume, mass, temperature, speed,
 * time, data, pressure, energy, angle), a value, from and to units, and the value in every unit
 * of the category.
 *
 * The site builds seven tools from it with a `category` preset (length-converter, weight-converter...).
 * Opened with such a preset, the category is fixed and its chips are hidden. Each of those tools also
 * gets its own engine keyed by its tool id ([fixedCategory] set), so it works whichever impl id the
 * registry gives it.
 *
 * Options: `category` (chips), then a From and a To dropdown per category (`from_<category>`,
 * `to_<category>`, shown only while that category is selected, so each category remembers its own
 * units), then `value` (text, read like the site's `Number()` after dropping commas).
 */
class UnitConverterEngine private constructor(
    override val implId: String,
    private val fixedCategory: String?,
) : ToolEngine {

    constructor() : this(IMPL_ID, null)

    override fun spec(preset: Preset): ToolSpec {
        val fixed = fixedCategory?.let(UnitCatalog::category) ?: presetCategory(preset)
        val options = buildList {
            if (fixed == null) {
                add(
                    OptionSpec.Choice(
                        key = CATEGORY,
                        label = "Category",
                        choices = UnitCatalog.categories.map { ChoiceItem(it.id, it.name) },
                        default = UnitCatalog.categories.first().id,
                        style = ChoiceStyle.Chips,
                    ),
                )
                UnitCatalog.categories.forEach { addAll(unitChoices(it, visibleWhen = Condition(CATEGORY, setOf(it.id)))) }
            } else {
                addAll(unitChoices(fixed, visibleWhen = null))
            }
            add(
                OptionSpec.TextField(
                    key = VALUE,
                    label = "Value",
                    default = "1",
                    keyboard = Keyboard.Decimal,
                ),
            )
        }
        return ToolSpec(
            implId = implId,
            input = InputSpec.None,
            options = options,
            layout = ToolLayout.Calculator,
            runMode = RunMode.Live,
            output = OutputSpec(canCopy = true, canSave = false, canShare = true),
        )
    }

    override suspend fun run(input: ToolInput, options: Options, progress: (Float) -> Unit): ToolResult {
        val category = fixedCategory?.let(UnitCatalog::category)
            ?: UnitCatalog.category(options.string(CATEGORY))
            ?: UnitCatalog.categories.first()
        val units = category.units
        // Unknown unit ids fall back the way the site's component does.
        val from = category.unit(options.string(fromKey(category))) ?: units[0]
        val to = category.unit(options.string(toKey(category))) ?: units.getOrNull(1) ?: units[0]
        val value = UnitText.readValue(options.string(VALUE))
            ?: fail(ToolError.InvalidInput("Enter a number"))

        val shownValue = UnitText.format(value)
        val result = UnitText.format(convert(value, from, to))
        val heading = "$shownValue ${from.symbol} in every ${category.name.lowercase()} unit"
        val rows = units.map { unit ->
            ReportItem(
                label = unit.name,
                value = "${UnitText.format(convert(value, from, unit))} ${unit.symbol}",
                // The site highlights the row of the unit being converted from.
                tone = if (unit.id == from.id) Tone.Accent else Tone.Neutral,
            )
        }
        val status = "$shownValue ${from.symbol} = $result ${to.symbol}"
        return ToolResult.Report(
            sections = listOf(ReportSection(title = heading, items = rows, style = SectionStyle.Rows)),
            summary = Summary(
                headline = result,
                detail = to.name,
                notice = if (category.id == "data") Notice(DATA_NOTE, Tone.Neutral) else null,
            ),
            plainText = buildString {
                appendLine(status)
                appendLine()
                appendLine(heading)
                rows.forEach { appendLine("${it.label}: ${it.value}") }
            }.trimEnd(),
        )
    }

    private fun unitChoices(category: UnitCategory, visibleWhen: Condition?): List<OptionSpec> {
        val choices = category.units.map { ChoiceItem(it.id, it.label) }
        val (from, to) = openingUnits(category)
        return listOf(
            OptionSpec.Choice(fromKey(category), "From", choices, from, ChoiceStyle.Dropdown, visibleWhen),
            OptionSpec.Choice(toKey(category), "To", choices, to, ChoiceStyle.Dropdown, visibleWhen),
        )
    }

    companion object {
        const val IMPL_ID = "unit-converter"
        internal const val CATEGORY = "category"
        internal const val VALUE = "value"
        private const val DATA_NOTE = "KB/MB/GB are decimal (1000); KiB/MiB/GiB are binary (1024)."

        internal fun fromKey(category: UnitCategory) = "from_${category.id}"
        internal fun toKey(category: UnitCategory) = "to_${category.id}"

        /** The registry tools built from this implementation with a `category` preset. */
        internal val presetTools: List<Pair<String, String>> = listOf(
            "length-converter" to "length",
            "weight-converter" to "mass",
            "temperature-converter" to "temperature",
            "speed-converter" to "speed",
            "area-converter" to "area",
            "volume-converter" to "volume",
            "bytes-converter" to "data",
        )

        /** One preset tool's own engine: the same converter with its category fixed. */
        internal fun forTool(toolId: String, categoryId: String): UnitConverterEngine {
            requireNotNull(UnitCatalog.category(categoryId)) { "Unknown unit category $categoryId" }
            return UnitConverterEngine(toolId, categoryId)
        }

        /** Like the site's `presetString(preset, "category")`: only a string naming a known category counts. */
        private fun presetCategory(preset: Preset): UnitCategory? =
            (preset["category"] as? String)?.let(UnitCatalog::category)

        /**
         * The units the site selects when it opens on [category]: metre to foot for length,
         * otherwise the first and second unit of the list.
         */
        private fun openingUnits(category: UnitCategory): Pair<String, String> =
            if (category.id == "length") {
                "m" to "ft"
            } else {
                category.units[0].id to (category.units.getOrNull(1) ?: category.units[0]).id
            }
    }
}
