package io.github.burnout293.launcher.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.data.BadgeMode
import io.github.burnout293.launcher.data.Direction
import io.github.burnout293.launcher.data.IconShape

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

@Composable
fun ListLine(title: String, detail: String? = null, onClick: (() -> Unit)? = null, leading: @Composable () -> Unit, trailing: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().heightIn(min = 58.dp).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier).padding(vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
) {
    // Icons and tiles have different sizes: the texts must still line up.
    Box(Modifier.width(52.dp), Alignment.Center) { leading() }
    Column(Modifier.weight(1f)) {
        Text(title, style = Type.body, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (detail != null) Text(detail, style = Type.small, color = LocalLook.current.dim, maxLines = 2, overflow = TextOverflow.Ellipsis)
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

private val DROP = RoundedCornerShape(topStartPercent = 50, topEndPercent = 50, bottomEndPercent = 50, bottomStartPercent = 18)

/** The icon of an app, with its shape, its badge and the marks of its swipes. */
@Composable
fun AppIcon(entry: AppEntry, modifier: Modifier = Modifier, marks: Set<Direction> = emptySet(), badge: Boolean = true) {
    val icons = LocalApp.current.icons
    val config = LocalConfig.current
    val version by icons.version.collectAsState()
    val picture by produceState(icons.cached(entry, config), entry.key, entry.source, version, config.iconPack, config.uncovered, config.iconOverrides[entry.key]) {
        value = icons.load(entry, config)
    }
    val shape: Shape? = when (config.shape) {
        IconShape.NONE -> null
        IconShape.ROUND -> CircleShape
        IconShape.SQUIRCLE -> RoundedCornerShape(30)
        IconShape.DROP -> DROP
    }
    Box(modifier.size(52.dp), contentAlignment = Alignment.Center) {
        if (shape != null) Box(Modifier.size(50.dp).background(Color(0x990E1420), shape))
        picture?.let { Image(it, null, Modifier.size(if (shape == null) 46.dp else 35.dp)) }
        if (marks.isNotEmpty() && config.swipeMarks) SwipeMarks(marks)
        if (badge) Badge(LocalBadges.current[entry.pkg] ?: 0, Modifier.align(Alignment.TopEnd))
    }
}

/** Small arrows on the sides where a swipe does something. */
@Composable
private fun SwipeMarks(marks: Set<Direction>) = Canvas(Modifier.size(60.dp)) {
    val half = size.width / 2
    val wing = 2.6.dp.toPx()
    marks.forEach { mark ->
        val (dx, dy) = when (mark) {
            Direction.UP -> 0f to -1f
            Direction.DOWN -> 0f to 1f
            Direction.LEFT -> -1f to 0f
            Direction.RIGHT -> 1f to 0f
        }
        val tip = Offset(half + dx * (half - 1.dp.toPx()), half + dy * (half - 1.dp.toPx()))
        for (side in intArrayOf(-1, 1)) {
            drawLine(
                Color.White.copy(alpha = .8f), tip, Offset(tip.x - dx * wing + dy * side * wing, tip.y - dy * wing + dx * side * wing),
                strokeWidth = 1.3.dp.toPx(), cap = StrokeCap.Round,
            )
        }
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
fun AppCell(entry: AppEntry, modifier: Modifier = Modifier, onLongClick: () -> Unit, movable: Boolean = false, onClick: () -> Unit) = Column(
    modifier.clip(RoundedCornerShape(12.dp)).then(if (movable) Modifier.held(entry.label, onLongClick, onClick) else Modifier.pressable(entry.label, onClick, onLongClick)).padding(vertical = 4.dp),
    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
) {
    AppIcon(entry)
    Text(entry.label, Modifier.padding(horizontal = 2.dp), style = Type.caption, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
}

/** What is inside a group or a folder, in small. */
@Composable
fun FourIcons(apps: List<AppEntry>) = Column {
    apps.chunked(2).forEach { row -> Row { row.forEach { Box(Modifier.size(22.dp), Alignment.Center) { AppIcon(it, Modifier.requiredSize(52.dp).graphicsLayer { scaleX = .42f; scaleY = .42f }, badge = false) } } } }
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
