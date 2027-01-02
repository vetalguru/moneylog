package org.vetalguru.moneylog.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/** What a tile lies on: white on the grey screen, grey on a white card. */
private val LocalTile = compositionLocalOf<Color?> { null }

@Composable
private fun OnCard(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalTile provides LocalPalette.current.background, content = content)

/** A word in a narrow place: smaller letters rather than a broken word. */
@Composable
fun Fitted(text: String, color: Color, size: TextUnit, weight: FontWeight, modifier: Modifier = Modifier) {
    BasicText(
        text,
        modifier,
        style = LocalTextStyle.current.copy(color = color, fontWeight = weight, textAlign = TextAlign.Center, lineHeight = 1.15.em),
        maxLines = if (' ' in text.trim()) 2 else 1,
        // With an ellipsis it would count as fitting and never shrink.
        overflow = TextOverflow.Clip,
        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = size, stepSize = 0.5.sp),
    )
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier, color: Color = LocalPalette.current.ink) {
    Text(text, modifier, color = color, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
}

/** The name of a screen; on a phone the settings open from its corner. */
@Composable
fun ScreenTitle(text: String) {
    val ui = LocalUi.current
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Title(text, Modifier.weight(1f))
        if (LocalWide.current) return@Row
        Box(
            Modifier.size(46.dp).clip(RoundedCornerShape(16.dp)).background(p.card)
                .clickable(role = Role.Button) { ui.go(Tab.SETTINGS) }.semantics { contentDescription = ui.words.settings },
            contentAlignment = Alignment.Center,
        ) { LineIcon("settings", p.ink) }
    }
}

@Composable
fun Heading(text: String, modifier: Modifier = Modifier, color: Color = LocalPalette.current.ink) {
    Text(text, modifier, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = color)
}

@Composable
fun Quiet(text: String, modifier: Modifier = Modifier, color: Color = LocalPalette.current.mute, align: TextAlign? = null) {
    Text(text, modifier, fontSize = 14.sp, lineHeight = 18.sp, color = color, textAlign = align)
}

@Composable
fun Card(modifier: Modifier = Modifier, color: Color = LocalPalette.current.card, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(color).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) { OnCard { content() } }
}

/** The one main action of a screen. */
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = LocalPalette.current.ink,
    textColor: Color = LocalPalette.current.onInk,
    enabled: Boolean = true,
    height: Dp = 56.dp,
) {
    val p = LocalPalette.current
    Box(
        modifier.fillMaxWidth().heightIn(min = height).clip(RoundedCornerShape(20.dp))
            .background(if (enabled) color else p.line)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = if (enabled) textColor else p.mute,
        )
    }
}

@Composable
fun SmallButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = LocalPalette.current.line,
    textColor: Color = LocalPalette.current.ink,
    enabled: Boolean = true,
) {
    Box(
        modifier.heightIn(min = 46.dp).clip(RoundedCornerShape(14.dp)).background(color)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            color = if (enabled) textColor else LocalPalette.current.mute,
        )
    }
}

/** A tile that is chosen or not: a category, an account. */
@Composable
fun Choice(
    text: String,
    chosen: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tone: Color = LocalPalette.current.ink,
    soft: Color = LocalPalette.current.line,
    icon: String? = null,
    below: String? = null,
    minHeight: Dp = 46.dp,
) {
    val p = LocalPalette.current
    val color = if (chosen) tone else p.ink
    Column(
        modifier.heightIn(min = minHeight).clip(RoundedCornerShape(16.dp))
            .background(if (chosen) soft else LocalTile.current ?: p.card)
            .border(BorderStroke(2.dp, if (chosen) tone else Color.Transparent), RoundedCornerShape(16.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { selected = chosen }
            .padding(horizontal = 4.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        if (icon != null) LineIcon(icon, color)
        Fitted(text, color, 13.sp, FontWeight.SemiBold)
        if (below != null) Text(below, fontSize = 12.sp, lineHeight = 14.sp, color = p.mute, maxLines = 1)
    }
}

private const val SEGMENTS_LARGE = 3

/** A few things of which one holds. */
@Composable
fun <T> Segments(
    items: List<Pair<T, String>>,
    chosen: T,
    onChoose: (T) -> Unit,
    modifier: Modifier = Modifier,
    color: (T) -> Color? = { null },
) {
    val p = LocalPalette.current
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(p.card).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for ((value, name) in items) {
            val on = value == chosen
            val own = color(value)
            Box(
                Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(14.dp))
                    .background(if (on) own ?: p.ink else Color.Transparent)
                    .clickable(role = Role.Tab) { onChoose(value) }
                    .semantics { selected = on },
                contentAlignment = Alignment.Center,
            ) {
                val text = if (!on) {
                    p.ink
                } else if (own != null) {
                    Color.White
                } else {
                    p.onInk
                }
                // Four words fit in smaller letters, all of one size.
                Fitted(
                    name,
                    text,
                    if (items.size >
                        SEGMENTS_LARGE
                    ) {
                        12.5.sp
                    } else {
                        16.sp
                    },
                    FontWeight.SemiBold,
                    Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

/** Tiles in rows of [columns], all of one width. */
@Composable
fun <T> Tiles(items: List<T>, columns: Int, modifier: Modifier = Modifier, gap: Dp = 8.dp, tile: @Composable (T, Modifier) -> Unit) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        for (row in items.chunked(columns)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                for (item in row) tile(item, Modifier.weight(1f))
                repeat(columns - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@Suppress("LongParameterList")
@Composable
fun Input(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    number: Boolean = false,
    password: Boolean = false,
    suffix: String = "",
    placeholder: String = "",
    background: Color = LocalPalette.current.background,
    fontSize: TextUnit = 16.sp,
    onDone: (() -> Unit)? = null,
) {
    val p = LocalPalette.current
    val w = LocalUi.current.words
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (label.isNotEmpty()) Quiet(label)
        Row(
            Modifier.fillMaxWidth().heightIn(
                min = 48.dp,
            ).clip(RoundedCornerShape(14.dp)).background(background).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = if (number) w.number(value) else value,
                onValueChange = { onChange(if (number) w.typed(it) else it) },
                singleLine = true,
                textStyle = TextStyle(color = p.ink, fontSize = fontSize, fontWeight = if (number) FontWeight.Bold else FontWeight.Normal),
                cursorBrush = SolidColor(p.ink),
                keyboardOptions = KeyboardOptions(
                    keyboardType = when {
                        password -> KeyboardType.Password
                        number -> KeyboardType.Decimal
                        else -> KeyboardType.Text
                    },
                    imeAction = if (onDone == null) ImeAction.Next else ImeAction.Done,
                ),
                keyboardActions = if (onDone == null) KeyboardActions.Default else KeyboardActions(onDone = { onDone() }),
                decorationBox = { field ->
                    if (value.isEmpty()) Text(placeholder, color = p.mute, fontSize = fontSize, maxLines = 1)
                    field()
                },
                visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
                modifier = Modifier.weight(1f).semantics { contentDescription = label.ifEmpty { placeholder } },
            )
            if (suffix.isNotEmpty()) Text(suffix, color = p.mute)
        }
    }
}

/** A window over the screen; on a phone nearly the whole of it. */
@Composable
fun Sheet(onClose: () -> Unit, title: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Dialog(onDismissRequest = onClose) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.card)
                .verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (title != null) Text(title, fontSize = 22.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold)
            OnCard { content() }
        }
    }
}

/** A line with something on both ends. */
@Composable
fun Line(left: String, right: String, modifier: Modifier = Modifier, below: String? = null, rightColor: Color = LocalPalette.current.ink) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(left, fontWeight = FontWeight.SemiBold)
            if (!below.isNullOrEmpty()) Quiet(below)
        }
        Text(right, fontWeight = FontWeight.SemiBold, color = rightColor, maxLines = 1)
    }
}

/** A box of a line that is ticked as a whole. */
@Composable
internal fun TickBox(on: Boolean, color: Color) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        Modifier.size(24.dp).clip(shape).background(if (on) color else Color.Transparent)
            .border(2.dp, if (on) color else LocalPalette.current.mute, shape),
        contentAlignment = Alignment.Center,
    ) { if (on) LineIcon("check", Color.White, size = 18.dp) }
}

/** A column that scrolls, with the screens' margins. */
@Composable
fun Page(
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(16.dp),
    scroll: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier.verticalScroll(scroll).padding(padding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}
