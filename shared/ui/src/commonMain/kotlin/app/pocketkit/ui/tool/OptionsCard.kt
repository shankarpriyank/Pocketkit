package app.pocketkit.ui.tool

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.pocketkit.engine.ChoiceStyle
import app.pocketkit.engine.JsNumbers
import app.pocketkit.engine.Keyboard
import app.pocketkit.engine.OptionSpec
import app.pocketkit.engine.Options
import app.pocketkit.engine.isVisible
import app.pocketkit.ui.components.CardDivider
import app.pocketkit.ui.components.Overline
import app.pocketkit.ui.components.PickerField
import app.pocketkit.ui.components.PkCard
import app.pocketkit.ui.components.PkChip
import app.pocketkit.ui.components.PkIconButton
import app.pocketkit.ui.components.PkSheet
import app.pocketkit.ui.components.PkSlider
import app.pocketkit.ui.components.PkTextField
import app.pocketkit.ui.components.RadioDot
import app.pocketkit.ui.components.SwitchRow
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.theme.CategoryColors
import app.pocketkit.ui.theme.Pk

/**
 * Draws any engine's options from its spec. Every tool's options look and behave the same:
 * sliders, chips, dropdowns, switches, fields and colours, in the tool's category colours.
 */
@Composable
fun OptionsCard(
    options: List<OptionSpec>,
    values: Options,
    onChange: (String, Any?) -> Unit,
    colors: CategoryColors,
    title: String? = "Options",
    modifier: Modifier = Modifier,
) {
    val visible = options.filter { values.isVisible(it) }
    if (visible.isEmpty()) return
    PkCard(modifier = modifier, spacing = 16.dp) {
        if (title != null) Overline(title)
        var i = 0
        var previous: OptionSpec? = null
        while (i < visible.size) {
            val option = visible[i]
            val next = visible.getOrNull(i + 1)
            // Switches sit in their own group under a rule, as in the design.
            if (option is OptionSpec.Toggle && previous != null && previous !is OptionSpec.Toggle) CardDivider()
            if (isFromTo(option, next)) {
                FromToPickers(option as OptionSpec.Choice, next as OptionSpec.Choice, values, onChange)
                previous = next
                i += 2
                continue
            }
            OptionControl(option, values, onChange, colors)
            previous = option
            i++
        }
    }
}

private fun isFromTo(a: OptionSpec, b: OptionSpec?): Boolean =
    a is OptionSpec.Choice && b is OptionSpec.Choice && a.style == ChoiceStyle.Dropdown && b.style == ChoiceStyle.Dropdown &&
        a.key.startsWith("from") && b.key.startsWith("to")

@Composable
fun OptionControl(option: OptionSpec, values: Options, onChange: (String, Any?) -> Unit, colors: CategoryColors) {
    when (option) {
        is OptionSpec.Slider -> {
            val v = values.double(option.key, option.default)
            PkSlider(
                label = option.label,
                value = v,
                onValueChange = { onChange(option.key, it) },
                min = option.min,
                max = option.max,
                step = option.step,
                tone = colors.tone,
                valueText = JsNumbers.jsToString(v) + option.unit,
                subtitle = option.subtitle,
            )
        }
        is OptionSpec.Choice -> when (option.style) {
            ChoiceStyle.Chips -> ChoiceChips(option, values.string(option.key, option.default), { onChange(option.key, it) }, colors)
            ChoiceStyle.Dropdown -> ChoiceDropdown(option, values.string(option.key, option.default)) { onChange(option.key, it) }
        }
        is OptionSpec.Toggle -> SwitchRow(option.label, option.subtitle, values.bool(option.key, option.default), { onChange(option.key, it) })
        is OptionSpec.TextField -> PkTextField(
            value = values.string(option.key, option.default),
            onValueChange = { onChange(option.key, it) },
            label = option.label,
            placeholder = option.placeholder,
            suffix = option.suffix,
            keyboardType = option.keyboard.toKeyboardType(),
            password = option.keyboard == Keyboard.Password,
            singleLine = !option.multiline,
            minHeight = if (option.multiline) 96.dp else 52.dp,
        )
        is OptionSpec.ColorOption -> ColorPicker(option, values.string(option.key, option.default)) { onChange(option.key, it) }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChoiceChips(option: OptionSpec.Choice, selected: String, onSelect: (String) -> Unit, colors: CategoryColors) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (option.label.isNotEmpty()) Text(option.label, style = Pk.type.label, color = Pk.colors.ink)
        val chips = @Composable {
            option.choices.forEach { item ->
                PkChip(
                    label = item.label,
                    selected = item.value == selected,
                    onClick = { onSelect(item.value) },
                    selectedBg = colors.tint,
                    selectedFg = colors.tone,
                )
            }
        }
        if (option.choices.size > 6) {
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { chips() }
        }
    }
}

@Composable
private fun ChoiceDropdown(option: OptionSpec.Choice, selected: String, onSelect: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val label = option.choices.firstOrNull { it.value == selected }?.label ?: selected
    PickerField(option.label.ifEmpty { null }, label, onClick = { open = true })
    if (open) ChoiceSheet(option.label, option.choices.map { it.value to it.label }, selected, { onSelect(it); open = false }, { open = false })
}

@Composable
fun ChoiceSheet(title: String, items: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit, onDismiss: () -> Unit) {
    PkSheet(onDismiss = onDismiss, skipPartiallyExpanded = false) {
        Text(title, style = Pk.type.sheetTitle, color = Pk.colors.ink)
        Column {
            items.forEach { (value, label) ->
                val isSelected = value == selected
                Row(
                    Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp).clip(RoundedCornerShape(12.dp))
                        .clickable(role = Role.RadioButton) { onSelect(value) }.semantics { this.selected = isSelected }.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    RadioDot(isSelected)
                    Text(label, style = Pk.type.rowTitle, color = Pk.colors.ink)
                }
            }
        }
    }
}

@Composable
private fun FromToPickers(from: OptionSpec.Choice, to: OptionSpec.Choice, values: Options, onChange: (String, Any?) -> Unit) {
    val fromValue = values.string(from.key, from.default)
    val toValue = values.string(to.key, to.default)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ChoiceDropdown(from, fromValue) { onChange(from.key, it) }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(Pk.colors.surface2)
                    .clickable(role = Role.Button) {
                        onChange(from.key, toValue)
                        onChange(to.key, fromValue)
                    }
                    .semantics { contentDescription = "Swap units" },
                contentAlignment = Alignment.Center,
            ) { Icon(PkIcons.Swap, contentDescription = null, tint = Pk.colors.ink, modifier = Modifier.size(22.dp)) }
        }
        ChoiceDropdown(to, toValue) { onChange(to.key, it) }
    }
}

private val defaultPalette = listOf("#2a211c", "#000000", "#3b5bdb", "#c92a2a", "#237032", "#6741d9", "#bf4520", "#0b7285")

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColorPicker(option: OptionSpec.ColorOption, selected: String, onSelect: (String) -> Unit) {
    val palette = (option.palette.ifEmpty { defaultPalette } + option.default).distinctBy { it.lowercase() }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(option.label, style = Pk.type.label, color = Pk.colors.ink)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            palette.forEach { hex ->
                val isSelected = hex.equals(selected, ignoreCase = true)
                Box(
                    Modifier.size(40.dp).clip(CircleShape)
                        .border(if (isSelected) 3.dp else 1.dp, if (isSelected) Pk.colors.accent else Pk.colors.line2, CircleShape)
                        .padding(if (isSelected) 5.dp else 3.dp).clip(CircleShape).background(parseHex(hex))
                        .clickable(role = Role.RadioButton) { onSelect(hex) }
                        .semantics { contentDescription = "Colour $hex"; this.selected = isSelected },
                )
            }
        }
    }
}

fun parseHex(hex: String): Color {
    val clean = hex.removePrefix("#")
    val full = when (clean.length) {
        3 -> clean.map { "$it$it" }.joinToString("")
        else -> clean.take(6)
    }
    val v = full.toLongOrNull(16) ?: 0L
    return Color(0xFF000000 or v)
}

private fun Keyboard.toKeyboardType(): KeyboardType = when (this) {
    Keyboard.Text -> KeyboardType.Text
    Keyboard.Number -> KeyboardType.Number
    Keyboard.Decimal -> KeyboardType.Decimal
    Keyboard.Password -> KeyboardType.Password
    Keyboard.Url -> KeyboardType.Uri
    Keyboard.Email -> KeyboardType.Email
    Keyboard.Phone -> KeyboardType.Phone
}
