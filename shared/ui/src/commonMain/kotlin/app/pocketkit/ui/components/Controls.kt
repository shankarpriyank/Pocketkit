package app.pocketkit.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.pocketkit.ui.theme.Pk
import kotlin.math.roundToInt

/** Filter chip: 36 px, 12 px corners. Selected is ink on paper, or a category's tint and tone. */
@Composable
fun PkChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    count: Int? = null,
    icon: ImageVector? = null,
    selectedBg: Color = Pk.colors.ink,
    selectedFg: Color = Pk.colors.paper,
) {
    val shape = RoundedCornerShape(12.dp)
    val bg = if (selected) selectedBg else Pk.colors.surface
    val fg = if (selected) selectedFg else Pk.colors.ink2
    Row(
        modifier = modifier
            .height(36.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, if (selected) Color.Transparent else Pk.colors.line, shape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
        Text(label, style = Pk.type.chip, color = fg, maxLines = 1)
        if (count != null) Text(count.toString(), style = Pk.type.chip.copy(fontWeight = FontWeight.Medium), color = fg.copy(alpha = 0.8f))
    }
}

/** Segmented control: a well with a raised white segment in the tool's tone. */
@Composable
fun <T> SegmentedControl(
    items: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
    tone: Color,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Pk.colors.surface2).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        items.forEach { (value, label) ->
            val isSelected = value == selected
            val shape = RoundedCornerShape(12.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(40.dp)
                    .then(if (isSelected) Modifier.warmShadow(shape, 3.dp, Pk.colors.shadow) else Modifier)
                    .clip(shape)
                    .background(if (isSelected) Pk.colors.surface else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(value) }
                    .semantics { this.selected = isSelected },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = Pk.type.chip.copy(fontWeight = FontWeight.Bold), color = if (isSelected) tone else Pk.colors.ink2, maxLines = 1)
            }
        }
    }
}

/** The design's switch: 52 × 32, terracotta when on. */
@Composable
fun PkSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, contentDescription: String, modifier: Modifier = Modifier) {
    val bg by animateColorAsState(if (checked) Pk.colors.accent else Pk.colors.surface2)
    val knob by animateDpAsState(if (checked) 22.dp else 16.dp)
    val offset by animateDpAsState(if (checked) 26.dp else 7.dp)
    Box(
        modifier = modifier
            .size(width = 52.dp, height = 32.dp)
            .clip(CircleShape)
            .background(bg)
            .then(if (!checked) Modifier.border(2.dp, Pk.colors.line2, CircleShape) else Modifier)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }
            .semantics {
                this.contentDescription = contentDescription
                toggleableState = ToggleableState(checked)
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier.offset(x = offset)
                .size(knob)
                .clip(CircleShape)
                .background(if (checked) (if (Pk.colors.isDark) Pk.colors.paper else Color.White) else Pk.colors.ink3),
        )
    }
}

/** An option row: title, optional subtitle, and a switch on the right. The whole row toggles. */
@Composable
fun SwitchRow(title: String, subtitle: String?, checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().defaultMinSize(minHeight = 60.dp)
            .clickable(role = Role.Switch) { onCheckedChange(!checked) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = Pk.type.rowTitle, color = Pk.colors.ink)
            if (subtitle != null) Text(subtitle, style = Pk.type.caption, color = Pk.colors.ink3)
        }
        PkSwitch(checked, onCheckedChange, contentDescription = title)
    }
}

/** The design's slider: an 8 px track and a 28 px white thumb ringed in the tool's tone. */
@Composable
fun PkSlider(
    label: String,
    value: Double,
    onValueChange: (Double) -> Unit,
    min: Double,
    max: Double,
    step: Double,
    tone: Color,
    valueText: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
) {
    val currentValue by rememberUpdatedState(value)
    fun snap(raw: Double): Double {
        val clamped = raw.coerceIn(min, max)
        if (step <= 0) return clamped
        val steps = ((clamped - min) / step).roundToInt()
        return (min + steps * step).coerceIn(min, max)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(label, style = Pk.type.label, color = Pk.colors.ink)
                if (subtitle != null) Text(subtitle, style = Pk.type.caption, color = Pk.colors.ink3)
            }
            Text(valueText, style = Pk.type.bodyStrong, color = tone)
        }
        BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .semantics {
                    contentDescription = label
                    stateDescription = valueText
                    progressBarRangeInfo = ProgressBarRangeInfo(currentValue.toFloat(), min.toFloat()..max.toFloat(), if (step > 0) ((max - min) / step).toInt() - 1 else 0)
                    setProgress { target -> onValueChange(snap(target.toDouble())); true }
                },
        ) {
            val trackWidth = maxWidth
            val widthPx = with(LocalDensity.current) { trackWidth.toPx() }
            val fraction = if (max > min) ((value - min) / (max - min)).toFloat().coerceIn(0f, 1f) else 0f
            val animated by animateFloatAsState(fraction, label = "slider")
            fun valueAt(x: Float): Double = snap(min + (x / widthPx).coerceIn(0f, 1f) * (max - min))
            Box(
                Modifier.fillMaxWidth().fillMaxHeight()
                    .pointerInput(min, max, step) { detectTapGestures { onValueChange(valueAt(it.x)) } }
                    .pointerInput(min, max, step) { detectHorizontalDragGestures { change, _ -> onValueChange(valueAt(change.position.x)) } },
                contentAlignment = Alignment.CenterStart,
            ) {
                Box(Modifier.fillMaxWidth().height(8.dp).clip(CircleShape).background(Pk.colors.surface2))
                Box(Modifier.fillMaxWidth(animated).height(8.dp).clip(CircleShape).background(tone))
                val thumbOffset = (trackWidth - 28.dp) * animated
                Box(
                    Modifier.offset(x = thumbOffset).size(28.dp)
                        .warmShadow(CircleShape, 4.dp, Pk.colors.shadow)
                        .clip(CircleShape).background(Pk.colors.surface).border(3.dp, tone, CircleShape),
                )
            }
        }
    }
}

/** A rounded progress bar: 10 px by default, in the tool's tone. */
@Composable
fun PkProgressBar(fraction: Float, tone: Color, modifier: Modifier = Modifier, height: androidx.compose.ui.unit.Dp = 10.dp) {
    val animated by animateFloatAsState(fraction.coerceIn(0f, 1f), label = "progress")
    Box(modifier.fillMaxWidth().height(height).clip(CircleShape).background(Pk.colors.surface2)) {
        Box(Modifier.fillMaxWidth(animated).fillMaxHeight().clip(CircleShape).background(tone))
    }
}

/** A radio dot: 22 px. */
@Composable
fun RadioDot(selected: Boolean, tone: Color = Pk.colors.accent) {
    Box(
        Modifier.size(22.dp).clip(CircleShape).border(2.dp, if (selected) tone else Pk.colors.line2, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(tone))
    }
}

/** A checkbox square: 22 px, 7 px corners. */
@Composable
fun CheckSquare(checked: Boolean, tone: Color = Pk.colors.accent) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        Modifier.size(22.dp).clip(shape).background(if (checked) tone else Color.Transparent).border(2.dp, if (checked) tone else Pk.colors.line2, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) Icon(app.pocketkit.ui.icons.PkIcons.Check, contentDescription = null, tint = if (Pk.colors.isDark) Pk.colors.paper else Color.White, modifier = Modifier.size(16.dp))
    }
}

@Composable
internal fun Spacer8() = Box(Modifier.width(8.dp))
