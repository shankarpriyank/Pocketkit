package app.pocketkit.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.pocketkit.ui.icons.PkIcons
import app.pocketkit.ui.theme.Pk

/** The home search bar: a tappable pill that opens Search. */
@Composable
fun SearchPill(placeholder: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(999.dp)
    Row(
        modifier = modifier.fillMaxWidth().height(56.dp)
            .warmShadow(shape, 6.dp, Pk.colors.shadow)
            .clip(shape).background(Pk.colors.surface).border(1.dp, Pk.colors.line, shape)
            .clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = placeholder }
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(PkIcons.Search, contentDescription = null, tint = Pk.colors.ink, modifier = Modifier.size(22.dp))
        Text(placeholder, style = Pk.type.body15.copy(fontSize = Pk.type.rowTitle.fontSize), color = Pk.colors.ink3)
    }
}

/** The live search field on the Search screen: 52 px, 16 px corners, terracotta ring when focused. */
@Composable
fun SearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = Pk.type.body15.copy(color = Pk.colors.ink),
        cursorBrush = SolidColor(Pk.colors.accent),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
        modifier = modifier.fillMaxWidth().focusRequester(focusRequester).onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = placeholder },
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().height(52.dp).clip(shape).background(Pk.colors.field)
                    .border(2.dp, if (focused) Pk.colors.accent else Pk.colors.line2, shape).padding(start = 16.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Text(placeholder, style = Pk.type.body15, color = Pk.colors.ink3)
                    inner()
                }
                if (value.isNotEmpty()) PkIconButton(PkIcons.Close, "Clear search", onClear, tint = Pk.colors.ink2, size = 44.dp, iconSize = 20.dp)
            }
        },
    )
}

/** A labelled single-line field: file names, option text, passwords. */
@Composable
fun PkTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String?,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    suffix: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
    singleLine: Boolean = true,
    minHeight: Dp = 52.dp,
    mono: Boolean = false,
    trailing: (@Composable () -> Unit)? = null,
) {
    var focused by remember { mutableStateOf(false) }
    var reveal by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(16.dp)
    val style = (if (mono) Pk.type.mono14 else Pk.type.body15.copy(fontSize = Pk.type.rowTitle.fontSize)).copy(color = Pk.colors.ink)
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (label != null) Text(label, style = Pk.type.label, color = Pk.colors.ink)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = singleLine,
            textStyle = style,
            cursorBrush = SolidColor(Pk.colors.accent),
            visualTransformation = if (password && !reveal) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType),
            modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.semantics { if (label != null) contentDescription = label },
            decorationBox = { inner ->
                Row(
                    Modifier.fillMaxWidth().defaultMinSize(minHeight = minHeight).clip(shape).background(Pk.colors.field)
                        .border(if (focused) 2.dp else 1.dp, if (focused) Pk.colors.accent else Pk.colors.line2, shape)
                        .padding(start = 16.dp, end = if (password || trailing != null) 4.dp else 16.dp, top = if (singleLine) 0.dp else 14.dp, bottom = if (singleLine) 0.dp else 14.dp),
                    verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
                ) {
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, style = style.copy(color = Pk.colors.ink3))
                        inner()
                    }
                    if (suffix != null) Text(suffix, style = style.copy(color = Pk.colors.ink3), modifier = Modifier.padding(start = 6.dp))
                    if (password) PkIconButton(PkIcons.Eye, if (reveal) "Hide password" else "Show password", { reveal = !reveal }, tint = Pk.colors.ink2, size = 44.dp, iconSize = 20.dp)
                    trailing?.invoke()
                }
            },
        )
    }
}

/** The big text box for text tools: 18 px corners, comfortable line height, grows with content. */
@Composable
fun TextArea(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    mono: Boolean = false,
    minHeight: Dp = 140.dp,
    maxHeight: Dp = 320.dp,
    readOnly: Boolean = false,
) {
    var focused by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(18.dp)
    val style: TextStyle = (if (mono) Pk.type.mono14 else Pk.type.body15.copy(lineHeight = Pk.type.body15.fontSize * 1.55)).copy(color = Pk.colors.ink)
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        readOnly = readOnly,
        textStyle = style,
        cursorBrush = SolidColor(Pk.colors.accent),
        modifier = modifier.fillMaxWidth().heightIn(min = minHeight, max = maxHeight).onFocusChanged { focused = it.isFocused }
            .semantics { contentDescription = placeholder },
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().heightIn(min = minHeight).clip(shape).background(Pk.colors.field)
                    .border(if (focused) 2.dp else 1.dp, if (focused) Pk.colors.accent else Pk.colors.line2, shape)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
            ) {
                if (value.isEmpty()) Text(placeholder, style = style.copy(color = Pk.colors.ink3))
                inner()
            }
        },
    )
}

/** A field-looking button that opens a picker (units, folders). */
@Composable
fun PickerField(label: String?, value: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector = PkIcons.ChevronDown) {
    val shape = RoundedCornerShape(16.dp)
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (label != null) Text(label, style = Pk.type.label, color = Pk.colors.ink)
        Row(
            Modifier.fillMaxWidth().height(52.dp).clip(shape).background(Pk.colors.field).border(1.dp, Pk.colors.line2, shape)
                .clickable(role = Role.DropdownList, onClick = onClick).padding(start = 16.dp, end = 12.dp)
                .semantics { contentDescription = (label?.let { "$it: " } ?: "") + value },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(value, style = Pk.type.rowTitle, color = Pk.colors.ink, modifier = Modifier.weight(1f), maxLines = 1)
            Icon(icon, contentDescription = null, tint = Pk.colors.ink2, modifier = Modifier.size(20.dp))
        }
    }
}
