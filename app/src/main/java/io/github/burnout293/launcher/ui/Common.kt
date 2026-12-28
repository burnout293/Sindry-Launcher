package io.github.burnout293.launcher.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.indication
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.data.BadgeMode
import kotlin.math.roundToInt

@Composable
fun Glyph(@DrawableRes id: Int, label: String?, modifier: Modifier = Modifier, size: Dp = 22.dp, tint: Color = Color.White) =
    Icon(painterResource(id), label, modifier.size(size), tint)

@Composable
fun GlyphButton(@DrawableRes id: Int, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Box(
    modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Glyph(id, label) }

@Composable
fun PillButton(text: String, modifier: Modifier = Modifier, @DrawableRes glyph: Int? = null, main: Boolean = false, onClick: () -> Unit) {
    val look = LocalLook.current
    val ink = if (main) look.onAccent else Color.White
    Row(
        modifier.heightIn(min = 46.dp).clip(RoundedCornerShape(9.dp)).background(if (main) look.accent else look.card)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyph != null) Glyph(glyph, null, size = 19.dp, tint = ink)
        Text(text, style = Type.label, color = ink)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Flow(modifier: Modifier = Modifier, content: @Composable () -> Unit) =
    FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }

@Composable
fun Chip(text: String, on: Boolean, role: Role = Role.RadioButton, onClick: () -> Unit) {
    val look = LocalLook.current
    val shape = RoundedCornerShape(22.dp)
    Box(
        Modifier.heightIn(min = 44.dp).clip(shape)
            .then(if (on) Modifier.background(look.accent) else Modifier.border(1.dp, look.rule, shape))
            .selectable(on, role = role, onClick = onClick).padding(horizontal = 15.dp, vertical = 11.dp),
        contentAlignment = Alignment.Center,
    ) { Text(text, style = Type.small, color = if (on) look.onAccent else Color.White) }
}

@Composable
fun <T> Choices(options: List<Pair<T, String>>, chosen: T, onChoose: (T) -> Unit) = Flow {
    options.forEach { (value, text) -> Chip(text, value == chosen) { onChoose(value) } }
}

@Composable
fun SwitchLine(text: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val look = LocalLook.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).toggleable(on, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(text, Modifier.weight(1f), style = Type.body)
        Box(Modifier.size(48.dp, 28.dp).clip(CircleShape).background(if (on) look.accent else look.rule).padding(3.dp)) {
            Box(Modifier.size(22.dp).align(if (on) Alignment.CenterEnd else Alignment.CenterStart).background(if (on) look.onAccent else Color.White, CircleShape))
        }
    }
}

/** A number to slide between two ends. [onMove] follows the finger, [onChange] is what it chose. */
@Composable
fun Slide(
    text: String, value: Float, range: ClosedFloatingPointRange<Float>, step: Float, say: (Float) -> String, enabled: Boolean = true, track: Brush? = null, onMove: (Float) -> Unit = {}, onChange: (Float) -> Unit,
) {
    val look = LocalLook.current
    var held by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(value) { held = null }
    val shown = held ?: value
    val now by rememberUpdatedState(value)
    val move by rememberUpdatedState(onMove)
    val change by rememberUpdatedState(onChange)
    var width by remember { mutableFloatStateOf(1f) }
    val button = with(LocalDensity.current) { 22.dp.toPx() }
    fun at(x: Float) = stepped(range.start + (x - button / 2) / (width - button) * (range.endInclusive - range.start), range, step)
    fun hold(next: Float) {
        if (next != (held ?: now)) move(next)
        held = next
    }
    fun release(next: Float) {
        held = next.takeIf { it != now }
        change(next)
    }
    var x by remember { mutableFloatStateOf(0f) }
    Column(Modifier.fillMaxWidth().padding(top = 6.dp).alpha(if (enabled) 1f else .4f)) {
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.spacedBy(12.dp)) {
            Text(text, Modifier.weight(1f), style = Type.body)
            Text(say(shown), style = Type.label)
        }
        Box(
            Modifier.fillMaxWidth().height(44.dp).onSizeChanged { width = it.width.toFloat() }
                // A thing of its own for screen readers, even in a sheet that gathers what it holds.
                .semantics(mergeDescendants = true) {
                    contentDescription = text
                    stateDescription = say(shown)
                    progressBarRangeInfo = ProgressBarRangeInfo(shown, range, ((range.endInclusive - range.start) / step).roundToInt() - 1)
                    if (enabled) setProgress { asked -> stepped(asked, range, step).let { if (it == now) false else { change(it); true } } } else disabled()
                }
                .then(
                    if (!enabled) Modifier else Modifier.pointerInput(range, step) { detectTapGestures { release(at(it.x)) } }.draggable(
                        rememberDraggableState { x += it; hold(at(x)) }, Orientation.Horizontal, onDragStarted = { x = it.x; hold(at(x)) }, onDragStopped = { held?.let(::release) },
                    ),
                )
                .drawBehind {
                    val middle = size.height / 2
                    val part = ((shown - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f)
                    val spot = button / 2 + part * (size.width - button)
                    fun rail(brush: Brush, to: Float, thick: Float) = drawLine(brush, Offset(button / 2, middle), Offset(to, middle), thick, StrokeCap.Round)
                    if (track != null) rail(track, size.width - button / 2, 8.dp.toPx()) else {
                        rail(SolidColor(look.rule), size.width - button / 2, 4.dp.toPx())
                        rail(SolidColor(Color.White), spot, 4.dp.toPx())
                    }
                    if (track != null) drawCircle(Color(0xFF10151D), button / 2 + 2.dp.toPx(), Offset(spot, middle))
                    drawCircle(look.accent, button / 2, Offset(spot, middle))
                },
        )
    }
}

/** A setting whose value opens a list. */
@Composable
fun ValueLine(text: String, value: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(vertical = 3.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Text(text, Modifier.weight(1f), style = Type.body)
    Box(
        Modifier.weight(1.25f).heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).background(LocalLook.current.card)
            .clickable(role = Role.DropdownList, onClick = onClick).padding(horizontal = 12.dp, vertical = 11.dp),
    ) { Text(value, style = Type.body, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

/** [lines]: how much of [detail] is shown. An explanation is never cut. */
@Composable
fun ListLine(
    title: String, detail: String? = null, onClick: (() -> Unit)? = null, leading: @Composable () -> Unit, lines: Int = 2, trailing: @Composable RowScope.() -> Unit = {},
) = Row(
    Modifier.fillMaxWidth().heightIn(min = 58.dp).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
) {
    // Icons and tiles have different sizes: the texts must still line up.
    Box(Modifier.width(52.dp), Alignment.Center) { leading() }
    Column(Modifier.weight(1f)) {
        Text(title, style = Type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, style = Type.small, color = LocalLook.current.dim, maxLines = lines, overflow = TextOverflow.Ellipsis)
    }
    trailing()
}

@Composable
fun Tile(content: @Composable () -> Unit) =
    Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(LocalLook.current.card), contentAlignment = Alignment.Center) { content() }

@Composable
fun Field(
    value: String, onChange: (String) -> Unit, hint: String, modifier: Modifier = Modifier, @DrawableRes glyph: Int? = null,
    options: KeyboardOptions = KeyboardOptions.Default, actions: KeyboardActions = KeyboardActions.Default, trailing: @Composable () -> Unit = {},
) {
    val look = LocalLook.current
    Row(
        Modifier.fillMaxWidth().heightIn(min = 50.dp).background(look.card, CircleShape).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (glyph != null) Glyph(glyph, null, size = 20.dp)
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(hint, style = Type.body, color = look.dim, maxLines = 1, overflow = TextOverflow.Ellipsis)
            BasicTextField(
                value, onChange, modifier.fillMaxWidth(), textStyle = Type.body, singleLine = true, cursorBrush = SolidColor(look.accent),
                keyboardOptions = options, keyboardActions = actions,
            )
        }
        trailing()
    }
}

@Composable
fun Badge(count: Int, modifier: Modifier = Modifier) {
    val look = LocalLook.current
    if (count <= 0) return
    when (LocalConfig.current.badges) {
        BadgeMode.NONE -> Unit
        BadgeMode.DOT -> Box(modifier.offset((-1).dp, 3.dp).size(11.dp).background(look.accent, CircleShape))
        BadgeMode.COUNT -> Box(
            modifier.offset(2.dp, (-1).dp).defaultMinSize(18.dp, 18.dp).background(look.accent, CircleShape).padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center,
        ) { Text(if (count > 99) "99+" else count.toString(), style = Type.badge, color = look.onAccent) }
    }
}

/** An app in a list: icon and name. [movable] in [AppsGrid], which reads long presses itself. */
@Composable
fun AppCell(entry: AppEntry, modifier: Modifier = Modifier, onLongClick: () -> Unit, movable: Boolean = false, most: Float = Float.MAX_VALUE, onClick: () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    Box(modifier.then(if (movable) Modifier.held(entry.label, onLongClick, touches, onClick, null) else Modifier.pressable(entry.label, onClick, onLongClick, touches, null))) {
        // Only the ripple keeps to the cell: a halo or a jump goes past it.
        Box(Modifier.matchParentSize().clip(RoundedCornerShape(12.dp)).indication(touches, LocalIndication.current))
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
            AppIcon(entry, Modifier.bounce(touches), most = most)
            Text(entry.label, Modifier.padding(horizontal = 2.dp), style = Type.caption, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Something to do, in a menu. */
@Composable
fun ActionLine(@DrawableRes glyph: Int, text: String, detail: String? = null, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 4.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
) {
    Glyph(glyph, null)
    Column(Modifier.weight(1f)) {
        Text(text, style = Type.body)
        if (detail != null) Text(detail, style = Type.small, color = LocalLook.current.dim)
    }
}

/** A page of the settings, in their list: its name, and what is chosen there now. */
@Composable
fun TopicLine(@DrawableRes glyph: Int, title: String, detail: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 66.dp).clickable(role = Role.Button, onClick = onClick).padding(vertical = 9.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
) {
    Glyph(glyph, null)
    Column(Modifier.weight(1f)) {
        Text(title, style = Type.strong)
        Text(detail, style = Type.small, color = LocalLook.current.dim)
    }
    Glyph(R.drawable.g_chevron_up, null, Modifier.graphicsLayer { rotationZ = 90f }, 18.dp, LocalLook.current.dim)
}

/** Looks like a [Field], and opens the page where one can type. */
@Composable
fun SearchButton(hint: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 50.dp).clip(CircleShape).background(LocalLook.current.card)
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
) {
    Glyph(R.drawable.g_search, null, size = 20.dp)
    Text(hint, style = Type.body, color = LocalLook.current.dim)
}

/** A choice with a sentence of its own, and a drawing of what it gives for [PreviewChoices]. */
class Option<T>(val value: T, val name: String, val why: String, val preview: @Composable () -> Unit = {})

/** Choices side by side, each with its drawing. The sentence is the one of the choice made. */
@Composable
fun <T> PreviewChoices(options: List<Option<T>>, chosen: T, columns: Int = 3, onChoose: (T) -> Unit) {
    val look = LocalLook.current
    // Very large text: names need more room than a third of the screen.
    val across = if (LocalDensity.current.fontScale > 1.3f) minOf(2, columns) else columns
    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.chunked(across).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { option ->
                    val on = option.value == chosen
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).selectable(on, role = Role.RadioButton) { onChoose(option.value) }.padding(bottom = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Box(
                            Modifier.fillMaxWidth().border(if (on) 2.dp else 1.dp, if (on) look.accent else Color.Transparent, RoundedCornerShape(16.dp)).padding(4.dp)
                                .clip(RoundedCornerShape(12.dp)).border(1.dp, look.rule, RoundedCornerShape(12.dp)).clearAndSetSemantics {},
                        ) { option.preview() }
                        Text(option.name, style = if (on) Type.label else Type.small, textAlign = TextAlign.Center)
                    }
                }
                repeat(across - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
    options.firstOrNull { it.value == chosen }?.let {
        Text(it.why, Modifier.padding(top = 8.dp, bottom = 6.dp).semantics { liveRegion = LiveRegionMode.Polite }, style = Type.small, color = look.dim)
    }
}

/** Choices one under the other, each explained. */
@Composable
fun <T> ExplainedChoices(options: List<Option<T>>, chosen: T, onChoose: (T) -> Unit) = Column(Modifier.selectableGroup()) {
    val look = LocalLook.current
    options.forEach { option ->
        val on = option.value == chosen
        Row(
            Modifier.fillMaxWidth().selectable(on, role = Role.RadioButton) { onChoose(option.value) }.padding(vertical = 11.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(Modifier.padding(top = 1.dp).size(22.dp).border(if (on) 7.dp else 1.5.dp, if (on) look.accent else look.dim, CircleShape))
            Column(Modifier.weight(1f)) {
                Text(option.name, style = if (on) Type.strong else Type.body)
                Text(option.why, style = Type.small, color = look.dim)
            }
        }
    }
}

/** What something does or holds, then what it does not. */
@Composable
fun Facts(yes: List<String>, no: List<String> = emptyList()) = Column(Modifier.padding(top = 2.dp, bottom = 6.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
    val dim = LocalLook.current.dim
    (yes.map { it to true } + no.map { it to false }).forEach { (text, on) ->
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Glyph(if (on) R.drawable.g_check else R.drawable.g_x, null, size = 20.dp, tint = if (on) Color.White else dim)
            Text(text, Modifier.weight(1f), style = Type.small, color = if (on) Color.White else dim)
        }
    }
}

/** A sentence that explains what is around it. */
@Composable
fun Hint(text: String) = Text(text, Modifier.padding(vertical = 8.dp), style = Type.small, color = LocalLook.current.dim)

/** Stands for the wallpaper in a preview: apps may not read the real one, only its main colour. */
fun DrawScope.waves(wallpaper: Int?) {
    val w = size.width
    val h = size.height
    val (hue, strength) = wallpaper?.let(Look::tint) ?: (219f to 1f)
    fun tone(turn: Float, saturation: Float, lightness: Float) = Color.hsl((hue + turn).mod(360f), saturation * strength, lightness)
    fun wave(color: Color, a: Float, b: Float, c: Float, d: Float, e: Float, f: Float, middle: Float) = drawPath(
        Path().apply {
            moveTo(0f, h * a)
            cubicTo(w * .18f, h * b, w * .35f, h * c, w * middle, h * d)
            cubicTo(w * (2 * middle - .35f), h * (2 * d - c), w * .85f, h * e, w, h * f)
            lineTo(w, h)
            lineTo(0f, h)
            close()
        },
        color,
    )
    drawRect(tone(0f, .45f, .24f))
    wave(tone(17f, .39f, .47f), .40f, .28f, .46f, .38f, .23f, .31f, .52f)
    wave(tone(-32f, .55f, .37f), .56f, .44f, .64f, .54f, .44f, .51f, .56f)
    wave(tone(-23f, .51f, .18f), .72f, .61f, .80f, .70f, .61f, .68f, .59f)
}
