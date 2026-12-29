package com.acwindows

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal val CardShape = RoundedCornerShape(10.dp)
internal val ControlShape = RoundedCornerShape(8.dp)

/** Dp that grows with the text beside it, for a column that has to hold a line of type. */
@Composable
internal fun textDp(value: Float): Dp = (value * LocalDensity.current.fontScale.coerceAtLeast(1f)).dp

@Composable
internal fun Title(text: String, modifier: Modifier = Modifier, size: TextUnit = 19.sp, face: FontFamily = Ui) = Text(
    text, modifier.semantics { heading() }, fontFamily = face, fontWeight = FontWeight.SemiBold, fontSize = size,
    lineHeight = size * 1.2f, color = Color(Skin.palette.ink), maxLines = 1, overflow = TextOverflow.Ellipsis,
)

/** Rows, buttons and settings labels. */
@Composable
internal fun Body(
    text: String, modifier: Modifier = Modifier, color: Color = Color(Skin.palette.ink), weight: FontWeight = FontWeight.Normal,
    size: TextUnit = 14.sp, maxLines: Int = Int.MAX_VALUE,
) = Text(
    text, modifier, fontSize = size, lineHeight = size * 1.28f, fontWeight = weight, color = color,
    maxLines = maxLines, overflow = TextOverflow.Ellipsis,
)

/** Data and small print, in the condensed face. */
@Composable
internal fun Data(
    text: String, modifier: Modifier = Modifier, color: Color = Color(Skin.palette.ink), weight: FontWeight = FontWeight.SemiBold,
    size: TextUnit = 14.sp, align: TextAlign? = null, maxLines: Int = 1,
) = Text(
    text, modifier, fontFamily = Condensed, fontSize = size, lineHeight = size * 1.22f, fontWeight = weight, color = color,
    textAlign = align, maxLines = maxLines, softWrap = maxLines > 1, overflow = TextOverflow.Ellipsis,
)

@Composable
internal fun Caption(
    text: String, modifier: Modifier = Modifier, color: Color = Color(Skin.palette.muted), align: TextAlign? = null, maxLines: Int = 1,
) = Data(text, modifier, color, FontWeight.Normal, 12.5.sp, align, maxLines)

@Composable
internal fun Glyph(res: Int, label: String?, size: Dp, tint: Color, modifier: Modifier = Modifier) =
    Icon(painterResource(res), contentDescription = label, tint = tint, modifier = modifier.size(size))

@Composable
internal fun IconAction(
    res: Int, label: String, modifier: Modifier = Modifier, tint: Color = Color(Skin.palette.muted), onClick: () -> Unit,
) = Box(
    modifier.size(40.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Glyph(res, label, 19.dp, tint) }

/** [height] is the visible button; the tappable box around it is never under 40 dp. */
@Composable
private fun ButtonFrame(
    text: String, modifier: Modifier, fill: Color, ink: Color, size: TextUnit, height: Dp, icon: Int?, enabled: Boolean, onClick: () -> Unit,
) = Row(
    modifier.heightIn(min = 40.dp).clip(ControlShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(vertical = ((40.dp - height) / 2).coerceAtLeast(0.dp))
        .clip(ControlShape).background(fill).heightIn(min = height).padding(horizontal = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
) {
    icon?.let { Glyph(it, null, 15.dp, ink) }
    Body(text, color = ink, weight = FontWeight.SemiBold, size = size, maxLines = 1)
}

@Composable
internal fun PrimaryButton(text: String, modifier: Modifier = Modifier, height: Dp = 40.dp, icon: Int? = null, enabled: Boolean = true, onClick: () -> Unit) =
    ButtonFrame(
        text, modifier, Color(if (enabled) Skin.palette.accent else Skin.palette.alt),
        Color(if (enabled) Skin.palette.onAccent else Skin.palette.muted), 14.sp, height, icon, enabled, onClick,
    )

@Composable
internal fun SecondaryButton(text: String, modifier: Modifier = Modifier, height: Dp = 40.dp, icon: Int? = null, ink: Color = Color(Skin.palette.ink), onClick: () -> Unit) =
    ButtonFrame(text, modifier, Color(Skin.palette.alt), ink, 13.sp, height, icon, true, onClick)

@Composable
internal fun TextAction(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.heightIn(min = 40.dp).clip(ControlShape).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
    contentAlignment = Alignment.Center,
) { Body(text, color = Color(Skin.palette.accentInk), weight = FontWeight.SemiBold, maxLines = 1) }

@Composable
internal fun ScreenHeader(title: String, onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(start = 2.dp), verticalAlignment = Alignment.CenterVertically,
) {
    IconAction(R.drawable.ic_back, "Back", tint = Color(Skin.palette.ink), onClick = onBack)
    Title(title, Modifier.weight(1f))
    actions()
}

@Composable
internal fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(CardShape).background(Color(Skin.palette.panel)), content = content)

@Composable
internal fun Section(title: String, note: String = "", content: @Composable ColumnScope.() -> Unit) = Column {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 24.dp).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
    ) {
        Title(title, size = 16.sp)
        Caption(note)
    }
    Card(content = content)
}

@Composable
internal fun RowScope.Spring() = Box(Modifier.weight(1f))

/** A line along the top edge, between rows of one card; [strong] where the open day meets its neighbours. */
@Composable
internal fun Modifier.topRule(strong: Boolean = false): Modifier {
    val color = Color(if (strong) Skin.palette.faint else Skin.palette.line)
    val thickness = if (strong) 1.5.dp else 1.dp
    return drawBehind { drawRect(color, size = Size(size.width, thickness.toPx())) }
}

@Composable
internal fun SettingRow(label: String, modifier: Modifier = Modifier, rule: Boolean = true, control: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().then(if (rule) Modifier.topRule() else Modifier).heightIn(min = 44.dp).padding(horizontal = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Body(label, Modifier.weight(1f).padding(vertical = 4.dp))
    control()
}

/** One of a few choices, all in view. */
@Composable
internal fun <T> Segments(options: List<T>, selected: T, label: String, name: (T) -> String, onSelect: (T) -> Unit) = Row(
    Modifier.semantics { contentDescription = label }.height(textDp(40f)).padding(vertical = 4.dp)
        .clip(ControlShape).background(Color(Skin.palette.alt)).padding(2.dp),
) {
    options.forEach { option ->
        val on = option == selected
        Box(
            Modifier.fillMaxHeight().clip(RoundedCornerShape(6.dp))
                .background(if (on) Color(Skin.palette.accent) else Color.Transparent)
                .selectable(on, role = Role.RadioButton) { onSelect(option) }.padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Body(
                name(option), color = Color(if (on) Skin.palette.onAccent else Skin.palette.muted),
                weight = FontWeight.SemiBold, size = 13.sp, maxLines = 1,
            )
        }
    }
}

/** Drawn state only; the row around it is what toggles. */
@Composable
internal fun SwitchMark(on: Boolean) {
    val track = Color(if (on) Skin.palette.accent else Skin.palette.alt)
    val rim = Color(if (on) Skin.palette.accent else Skin.palette.faint)
    val knob = Color(if (on) Skin.palette.onAccent else Skin.palette.muted)
    Box(
        Modifier.size(40.dp, 22.dp).drawBehind {
            drawRoundRect(rim, cornerRadius = CornerRadius(size.height / 2))
            val inset = 1.dp.toPx()
            drawRoundRect(track, Offset(inset, inset), Size(size.width - 2 * inset, size.height - 2 * inset), CornerRadius(size.height / 2))
            drawCircle(knob, 8.dp.toPx(), Offset(if (on) size.width - 11.dp.toPx() else 11.dp.toPx(), size.height / 2))
        },
    )
}

@Composable
internal fun ToggleRow(
    label: String, on: Boolean, modifier: Modifier = Modifier, dot: Color? = null, rule: Boolean = true, onChange: (Boolean) -> Unit,
) = Row(
    modifier.then(if (rule) Modifier.topRule() else Modifier).toggleable(on, role = Role.Switch, onValueChange = onChange)
        .heightIn(min = 42.dp).padding(horizontal = 12.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    dot?.let { Box(Modifier.size(9.dp).clip(RoundedCornerShape(3.dp)).background(it)) }
    Body(label, Modifier.weight(1f))
    SwitchMark(on)
}

/** A thin slider with its value beside it. Material's is 48 dp of thumb and ripple in a 42 dp row. */
@Composable
internal fun ValueSlider(
    value: Int, range: IntRange, label: String, text: String, step: Int = 1, width: Dp = 130.dp, valueWidth: Float = 44f, onChange: (Int) -> Unit,
) {
    val track = Color(Skin.palette.alt)
    val filled = Color(Skin.palette.accent)
    val knob = Color(Skin.palette.ink)
    val change by rememberUpdatedState(onChange)
    fun snap(v: Float) = ((v - range.first) / step).roundToInt() * step + range.first
    Box(
        Modifier.size(width, 40.dp)
            .semantics {
                contentDescription = label
                stateDescription = text
                progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), range.first.toFloat()..range.last.toFloat(), (range.last - range.first) / step - 1)
                setProgress { change(snap(it).coerceIn(range)); true }
            }
            .pointerInput(range, step) {
                fun at(x: Float) {
                    val r = 8.dp.toPx()
                    val f = ((x - r) / (size.width - 2 * r)).coerceIn(0f, 1f)
                    change(snap(range.first + f * (range.last - range.first)).coerceIn(range))
                }
                detectHorizontalDragGestures(onDragStart = { at(it.x) }) { c, _ -> at(c.position.x); c.consume() }
            }
            .pointerInput(range, step) {
                detectTapGestures { o ->
                    val r = 8.dp.toPx()
                    val f = ((o.x - r) / (size.width - 2 * r)).coerceIn(0f, 1f)
                    change(snap(range.first + f * (range.last - range.first)).coerceIn(range))
                }
            }
            .drawBehind {
                val r = 8.dp.toPx()
                val thick = 4.dp.toPx()
                val x = r + (value - range.first).toFloat() / (range.last - range.first) * (size.width - 2 * r)
                val top = (size.height - thick) / 2
                drawRoundRect(track, Offset(0f, top), Size(size.width, thick), CornerRadius(thick / 2))
                drawRoundRect(filled, Offset(0f, top), Size(x, thick), CornerRadius(thick / 2))
                drawCircle(knob, r, Offset(x, size.height / 2))
            },
    )
    Data(text, Modifier.width(textDp(valueWidth)), align = TextAlign.End)
}

/** A bordered box to type in. [focusFirst] is for a dialog that exists only to be typed in. */
@Composable
internal fun Field(
    value: String, onValue: (String) -> Unit, label: String, modifier: Modifier = Modifier, hint: String = "",
    keyboard: KeyboardOptions = KeyboardOptions.Default, actions: KeyboardActions = KeyboardActions.Default,
    transform: VisualTransformation = VisualTransformation.None, leading: Int? = null, enabled: Boolean = true,
    focusFirst: Boolean = false, trailing: @Composable () -> Unit = {},
) {
    var focused by remember { mutableStateOf(false) }
    // Holds the cursor, which starts after what is already there.
    var edit by remember { mutableStateOf(TextFieldValue(value, TextRange(value.length))) }
    if (edit.text != value) edit = TextFieldValue(value, TextRange(value.length))
    val focus = remember { FocusRequester() }
    if (focusFirst) LaunchedEffect(Unit) { focus.requestFocus() }
    val p = Skin.palette
    BasicTextField(
        edit, { edit = it; if (it.text != value) onValue(it.text) }, modifier.focusRequester(focus).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
        enabled = enabled, singleLine = true, keyboardOptions = keyboard, keyboardActions = actions, visualTransformation = transform,
        textStyle = LocalTextStyle.current.merge(TextStyle(color = Color(p.ink), fontSize = 15.sp, lineHeight = 20.sp)),
        cursorBrush = SolidColor(Color(p.accent)),
        decorationBox = { inner ->
            Row(
                Modifier.heightIn(min = 42.dp).clip(ControlShape).background(Color(p.alt))
                    .border(1.5.dp, Color(if (focused) p.accent else p.alt), ControlShape).padding(start = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                leading?.let { Glyph(it, null, 16.dp, Color(p.muted)) }
                Box(Modifier.weight(1f).padding(end = 6.dp)) {
                    if (value.isEmpty()) Body(hint, color = Color(p.muted), maxLines = 1)
                    inner()
                }
                trailing()
            }
        },
    )
}

/** A number typed in place, in a table of them. */
@Composable
internal fun NumberBox(value: String, onValue: (String) -> Unit, label: String, modifier: Modifier = Modifier, signed: Boolean = true) {
    var focused by remember { mutableStateOf(false) }
    val p = Skin.palette
    BasicTextField(
        value, { next -> if (next.length <= 6) onValue(next) },
        modifier.onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
        singleLine = true,
        // The decimal keypad has no minus key on many keyboards, and a cold place needs one.
        keyboardOptions = KeyboardOptions(keyboardType = if (signed) KeyboardType.Number else KeyboardType.Decimal),
        textStyle = LocalTextStyle.current.merge(
            TextStyle(color = Color(p.ink), fontFamily = Condensed, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 18.sp, textAlign = TextAlign.Center),
        ),
        cursorBrush = SolidColor(Color(p.accent)),
        decorationBox = { inner ->
            Box(
                Modifier.defaultMinSize(minHeight = 40.dp).clip(RoundedCornerShape(6.dp)).background(Color(p.alt))
                    .border(1.5.dp, Color(if (focused) p.accent else p.alt), RoundedCornerShape(6.dp)).padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) { inner() }
        },
    )
}

/** Something that needs attention: what, the detail, and what to do about it. */
@Composable
internal fun Notice(icon: Int, tint: Color, message: String, detail: String = "", action: String? = null, onAction: () -> Unit = {}) = Row(
    Modifier.fillMaxWidth().clip(CardShape).background(Color(Skin.palette.panel)).heightIn(min = 46.dp).padding(start = 12.dp, end = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Glyph(icon, null, 17.dp, tint)
    Column(Modifier.weight(1f).padding(vertical = 6.dp)) {
        Text(
            message, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp, color = Color(Skin.palette.ink),
        )
        if (detail.isNotEmpty()) Caption(detail, maxLines = 3)
    }
    action?.let { SecondaryButton(it, height = 32.dp, onClick = onAction) }
}

/** Its children in order, for as many as fit on one line; the rest are left out rather than cut short. */
@Composable
internal fun FitRow(modifier: Modifier = Modifier, gap: Dp = 6.dp, alignEnd: Boolean = false, content: @Composable () -> Unit) =
    Layout(content, modifier) { measurables, constraints ->
        val space = gap.roundToPx()
        var used = 0
        val placed = mutableListOf<Placeable>()
        for (m in measurables) {
            val lead = if (placed.isEmpty()) 0 else space
            val child = m.measure(constraints.copy(minWidth = 0, minHeight = 0, maxWidth = Constraints.Infinity))
            if (placed.isNotEmpty() && used + lead + child.width > constraints.maxWidth) break
            used += lead + child.width
            placed += child
        }
        val height = (placed.maxOfOrNull { it.height } ?: 0).coerceAtLeast(constraints.minHeight)
        val width = if (constraints.hasBoundedWidth) constraints.maxWidth else used
        layout(width, height) {
            var x = if (alignEnd) width - used else 0
            placed.forEach { it.placeRelative(x, (height - it.height) / 2); x += it.width + space }
        }
    }
