package io.github.burnout293.launcher.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import io.github.burnout293.launcher.BuildConfig
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.data.Colored
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.Fill
import io.github.burnout293.launcher.data.IconShape
import io.github.burnout293.launcher.data.IconStyle
import io.github.burnout293.launcher.data.Ink
import io.github.burnout293.launcher.data.ReadyStyle
import io.github.burnout293.launcher.data.keepStyle
import io.github.burnout293.launcher.data.renameStyle
import io.github.burnout293.launcher.data.withStyle
import io.github.burnout293.launcher.icons.SindryPack
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

private val ReadyStyle.title: Int
    get() = when (this) {
        ReadyStyle.ORIGINAL -> R.string.ready_original
        ReadyStyle.PURE -> R.string.ready_pure
        ReadyStyle.NEON -> R.string.ready_neon
        ReadyStyle.GLASS -> R.string.ready_glass
        ReadyStyle.GOLD -> R.string.ready_gold
        ReadyStyle.WALLPAPER -> R.string.ready_wallpaper
        ReadyStyle.BRANDS -> R.string.ready_brands
        ReadyStyle.SOLID -> R.string.ready_solid
        ReadyStyle.DISCREET -> R.string.ready_discreet
    }

private val ReadyStyle.why: Int
    get() = when (this) {
        ReadyStyle.ORIGINAL -> R.string.ready_original_why
        ReadyStyle.PURE -> R.string.ready_pure_why
        ReadyStyle.NEON -> R.string.ready_neon_why
        ReadyStyle.GLASS -> R.string.ready_glass_why
        ReadyStyle.GOLD -> R.string.ready_gold_why
        ReadyStyle.WALLPAPER -> R.string.ready_wallpaper_why
        ReadyStyle.BRANDS -> R.string.ready_brands_why
        ReadyStyle.SOLID -> R.string.ready_solid_why
        ReadyStyle.DISCREET -> R.string.ready_discreet_why
    }

private val INKS = listOf(
    Triple(Ink.AS_IS, R.string.ink_as_is, R.string.ink_as_is_why), Triple(Ink.ONE, R.string.ink_one, R.string.ink_one_why), Triple(Ink.GRADIENT, R.string.ink_gradient, R.string.ink_gradient_why),
    Triple(Ink.WALLPAPER, R.string.ink_wallpaper, R.string.ink_wallpaper_why), Triple(Ink.APP, R.string.ink_app, R.string.ink_app_why),
)

private val COLORED = listOf(
    Triple(Colored.KEEP, R.string.colored_keep, R.string.colored_keep_why), Triple(Colored.TINT, R.string.colored_tint, R.string.colored_tint_why),
    Triple(Colored.FLAT, R.string.colored_flat, R.string.colored_flat_why), Triple(Colored.OUTLINE, R.string.colored_outline, R.string.colored_outline_why),
)

private val PALETTE = listOf(
    0xFFFFFFFF to R.string.paint_white, 0xFFFFC42E to R.string.paint_gold, 0xFF7BE7FF to R.string.paint_sky, 0xFF5FE3A1 to R.string.paint_green,
    0xFFFF8F78 to R.string.paint_coral, 0xFFC4A8FF to R.string.paint_purple, 0xFF16202B to R.string.paint_dark,
).map { (color, name) -> color.toInt() to name }

/** Some of the user's apps, those of the home first. */
@Composable
private fun someApps(count: Int): List<AppEntry> {
    val config = LocalConfig.current
    val installed by LocalApp.current.apps.apps.collectAsState()
    val usual = usualApps()
    return remember(installed, usual, config.hidden, count) {
        val byKey = installed.orEmpty().associateBy { it.key }
        (usual + byKey.keys).distinct().mapNotNull(byKey::get).filter { it.key !in config.hidden }.distinctBy { it.pkg }.take(count)
    }
}

private enum class Behind(val title: Int) { MINE(R.string.behind_mine), LIGHT(R.string.behind_light), DARK(R.string.behind_dark) }

/** Some of the user's apps as the launcher draws them now, two of them with a badge where there are any. */
@Composable
fun IconsPreview(modifier: Modifier = Modifier, backgrounds: Boolean = true) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    val wallpaper by app.wallpaper.accent.collectAsState()
    val style = shell.trying ?: config.iconStyle
    val shown = someApps(if (style.size > 130) 4 else 5)
    val badges = remember(shown) {
        if (BuildConfig.SERVICES) listOfNotNull(shown.getOrNull(1)?.let { it.pkg to 1 }, shown.getOrNull(3)?.let { it.pkg to 3 }).toMap() else emptyMap()
    }
    var behind by remember { mutableStateOf(Behind.MINE) }
    // What is saved now is what was tried.
    LaunchedEffect(config.iconStyle) { shell.trying = null }
    // The movements are shown for a moment when they change, then rest: only the home keeps them going.
    var moving by remember { mutableStateOf(false) }
    LaunchedEffect(style.breathes, style.flows) {
        moving = true
        delay(9_000)
        moving = false
    }
    CompositionLocalProvider(LocalBadges provides badges, LocalConfig provides config.copy(iconStyle = style), LocalIconMotion provides rememberIconMotion(style, moving)) {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).drawBehind {
                    when (behind) {
                        Behind.MINE -> waves(wallpaper)
                        Behind.LIGHT -> drawRect(Brush.linearGradient(listOf(Color(0xFFF4EDE1), Color(0xFFCFE3EE))))
                        Behind.DARK -> drawRect(Color(0xFF0B0F16))
                    }
                }.height(114.dp).padding(horizontal = 6.dp).clearAndSetSemantics {},
                horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
            ) { shown.forEach { AppIcon(it, most = Float.MAX_VALUE) } }
            if (backgrounds) Choices(Behind.entries.map { it to stringResource(it.title) }, behind) { behind = it }
        }
    }
}

/** One icon, drawn as [config] says, in the place of the drawing of a choice. */
@Composable
private fun Sample(entry: AppEntry?, config: Config) {
    val wallpaper by LocalApp.current.wallpaper.accent.collectAsState()
    Box(Modifier.fillMaxWidth().height(84.dp).drawBehind { waves(wallpaper) }, Alignment.Center) {
        if (entry != null) CompositionLocalProvider(LocalConfig provides config) { AppIcon(entry, badge = false, most = 1.3f) }
    }
}

@Composable
fun StylesPart() {
    val store = LocalApp.current.store
    val shell = LocalShell.current
    val config = LocalConfig.current
    val sample = someApps(1).firstOrNull()
    PreviewChoices(ReadyStyle.entries.map { Option<ReadyStyle?>(it, stringResource(it.title), stringResource(it.why)) { Sample(sample, it.on(config)) } }, ReadyStyle.of(config)) { ready ->
        if (ready != null) store.edit(ready::on)
    }
    val removed = stringResource(R.string.style_removed)
    config.myStyles.forEach { mine ->
        val on = mine.style == config.iconStyle && mine.shape == config.shape
        ListLine(
            mine.name, if (on) stringResource(R.string.style_in_use) else null, { store.edit { it.copy(iconStyle = mine.style, shape = mine.shape) } },
            { if (sample != null) CompositionLocalProvider(LocalConfig provides config.copy(iconStyle = mine.style, shape = mine.shape)) { AppIcon(sample, badge = false) } },
        ) {
            GlyphButton(R.drawable.g_pencil, stringResource(R.string.style_rename, mine.name)) { shell.show(Sheet.StyleName(mine.id)) }
            GlyphButton(R.drawable.g_trash_2, stringResource(R.string.style_remove, mine.name)) {
                store.edit { c -> c.copy(myStyles = c.myStyles.filter { it.id != mine.id }) }
                shell.say(removed) { store.edit { c -> if (c.myStyles.any { it.id == mine.id }) c else c.copy(myStyles = c.myStyles + mine) } }
            }
        }
    }
    PillButton(stringResource(R.string.style_keep), Modifier.padding(top = 8.dp), R.drawable.g_plus) { shell.show(Sheet.StyleName(null)) }
}

/** Gives a name to the style in use, or another one to the style [id]. */
@Composable
fun StyleNameSheet(id: String?) {
    val store = LocalApp.current.store
    val shell = LocalShell.current
    val look = LocalLook.current
    val config = LocalConfig.current
    val old = remember { config.myStyles.firstOrNull { it.id == id }?.name.orEmpty() }
    var name by remember { mutableStateOf(TextFieldValue(old, TextRange(0, old.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun save() {
        if (name.text.isBlank()) return
        store.edit { if (id == null) it.keepStyle("s${System.currentTimeMillis()}", name.text) else it.renameStyle(id, name.text) }
        shell.closeSheet()
    }
    Scrolling {
        Head(stringResource(if (id == null) R.string.style_keep else R.string.rename), if (id == null) stringResource(R.string.style_keep_why) else null)
        Box(Modifier.padding(vertical = 14.dp).fillMaxWidth().heightIn(min = 50.dp).background(look.card, CircleShape).padding(horizontal = 18.dp), Alignment.CenterStart) {
            if (name.text.isEmpty()) Text(stringResource(R.string.style_name), style = Type.body, color = look.dim)
            BasicTextField(
                name, { name = it }, Modifier.fillMaxWidth().focusRequester(focus), textStyle = Type.body, singleLine = true, cursorBrush = SolidColor(look.accent),
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { save() },
            )
        }
        PillButton(stringResource(R.string.save), main = true) { save() }
    }
}

/** Shows [change] in the preview at once, and keeps it when the finger leaves. */
@Composable
private fun StyleSlide(
    @StringRes title: Int, value: Float, range: ClosedFloatingPointRange<Float>, step: Float, enabled: Boolean = true, track: Brush? = null, say: (Float) -> String, change: (IconStyle, Float) -> IconStyle,
) {
    val store = LocalApp.current.store
    val shell = LocalShell.current
    val now = LocalConfig.current.iconStyle
    Slide(stringResource(title), value, range, step, say, enabled, track, onMove = { shell.trying = change(now, it) }) { v ->
        // The same as before: nothing will come from the settings to end the trial.
        if (change(now, v) == now) shell.trying = null
        store.edit { it.withStyle { style -> change(style, v) } }
    }
}

@Composable
fun SizePart() {
    val resources = LocalResources.current
    val config = LocalConfig.current
    val style = config.iconStyle
    val drawn = config.iconPack == SindryPack.PACKAGE
    StyleSlide(R.string.icon_size, style.size.toFloat(), 60f..160f, 5f, say = { resources.getString(R.string.percent, it.roundToInt()) }) { s, v -> s.copy(size = v.roundToInt()) }
    Hint(stringResource(R.string.icon_size_why))
    StyleSlide(R.string.icon_stroke, style.stroke, .75f..3f, .25f, drawn, say = { String.format(Locale.FRENCH, "%.2f", it).trimEnd('0').trimEnd(',') }) { s, v -> s.copy(stroke = v) }
    if (!drawn) Hint(stringResource(R.string.icon_stroke_off))
}

@Composable
fun InkPart() {
    val store = LocalApp.current.store
    val style = LocalConfig.current.iconStyle
    Choices(INKS.map { it.first to stringResource(it.second) }, style.ink) { v -> store.edit { it.withStyle { s -> s.copy(ink = v) } } }
    Hint(stringResource(INKS.first { it.first == style.ink }.third))
    if (style.ink == Ink.ONE) Swatches(null, second = false)
    if (style.ink == Ink.GRADIENT) {
        Swatches(R.string.ink_first, second = false)
        Swatches(R.string.ink_second, second = true)
    }
}

@Composable
private fun Swatches(title: Int?, second: Boolean) {
    val store = LocalApp.current.store
    val shell = LocalShell.current
    val look = LocalLook.current
    val style = LocalConfig.current.iconStyle
    val now = if (second) style.second else style.color
    if (title != null) Text(stringResource(title), Modifier.padding(top = 8.dp), style = Type.label)
    Flow(Modifier.selectableGroup().padding(top = 4.dp)) {
        for ((color, name) in PALETTE) {
            val said = stringResource(name)
            Box(
                Modifier.size(44.dp).clip(CircleShape).selectable(color == now, role = Role.RadioButton) { store.edit { it.withStyle { s -> if (second) s.copy(second = color) else s.copy(color = color) } } }
                    .border(2.dp, if (color == now) look.accent else Color.Transparent, CircleShape).padding(5.dp).background(Color(color), CircleShape).border(1.dp, look.rule, CircleShape)
                    .semantics { contentDescription = said },
            )
        }
        val free = PALETTE.none { it.first == now }
        Row(
            Modifier.heightIn(min = 44.dp).clip(CircleShape).selectable(free, role = Role.Button) { shell.show(Sheet.Paint(second)) }
                .border(if (free) 2.dp else 1.dp, if (free) look.accent else look.rule, CircleShape).padding(horizontal = 14.dp),
            Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
        ) {
            if (free) Box(Modifier.size(20.dp).background(Color(now), CircleShape).border(1.dp, look.rule, CircleShape)) else Glyph(R.drawable.g_palette, null, size = 19.dp)
            Text(stringResource(R.string.paint_free), style = Type.small)
        }
    }
}

/** Any colour, by its hue, its strength and its lightness. */
@Composable
fun PaintSheet(second: Boolean) {
    val resources = LocalResources.current
    val style = LocalConfig.current.iconStyle
    val shell = LocalShell.current
    val now = if (second) style.second else style.color
    // Kept apart: white and black have no hue to give back.
    var hsv by remember { mutableStateOf(FloatArray(3).also { android.graphics.Color.colorToHSV(now, it) }) }
    fun IconStyle.with(part: Int, value: Float): IconStyle {
        val next = hsv.copyOf().also { it[part] = value }
        val color = android.graphics.Color.HSVToColor(next)
        return if (second) copy(second = color) else copy(color = color)
    }
    fun tone(h: Float = hsv[0], s: Float = hsv[1], v: Float = hsv[2]) = Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s, v)))
    val percent = { v: Float -> resources.getString(R.string.percent, (v * 100).roundToInt()) }
    Scrolling {
        Head(stringResource(R.string.paint_free))
        IconsPreview(Modifier.padding(vertical = 10.dp), backgrounds = false)
        StyleSlide(R.string.paint_hue, hsv[0], 0f..360f, 1f, track = Brush.horizontalGradient((0..6).map { tone(it * 60f, 1f, 1f) }), say = { resources.getString(R.string.degrees, it.roundToInt()) }) { s, v ->
            s.with(0, v).also { hsv = hsv.copyOf().also { it[0] = v } }
        }
        StyleSlide(R.string.paint_strength, hsv[1], 0f..1f, .01f, track = Brush.horizontalGradient(listOf(tone(s = 0f), tone(s = 1f))), say = percent) { s, v -> s.with(1, v).also { hsv = hsv.copyOf().also { it[1] = v } } }
        StyleSlide(R.string.paint_light, hsv[2], 0f..1f, .01f, track = Brush.horizontalGradient(listOf(tone(v = 0f), tone(v = 1f))), say = percent) { s, v -> s.with(2, v).also { hsv = hsv.copyOf().also { it[2] = v } } }
        PillButton(stringResource(R.string.done), Modifier.padding(top = 10.dp), main = true) { shell.closeSheet() }
    }
}

@Composable
fun ColoredPart() {
    val store = LocalApp.current.store
    val config = LocalConfig.current
    val style = config.iconStyle
    val sample = someApps(1).firstOrNull()
    // Nothing would show without a colour: this one shows what the choices do.
    val shown = if (style.ink == Ink.AS_IS) style.copy(ink = Ink.ONE, color = style.second) else style
    PreviewChoices(
        COLORED.map { (value, name, why) ->
            Option(value, stringResource(name), stringResource(why)) {
                // The icon of the app itself, that the pack would hide.
                val own = if (sample == null || value == Colored.OUTLINE) config.iconOverrides else config.iconOverrides + (sample.key to "original")
                Sample(sample, config.copy(iconStyle = shown.copy(colored = value), iconOverrides = own))
            }
        },
        style.colored, columns = 4,
    ) { v -> store.edit { it.withStyle { s -> s.copy(colored = v) } } }
    if (style.ink == Ink.AS_IS) Hint(stringResource(R.string.colored_needs_ink))
    if (style.colored == Colored.OUTLINE && config.iconPack != SindryPack.PACKAGE) Hint(stringResource(R.string.colored_outline_off))
}

@Composable
fun ShapePart() {
    val store = LocalApp.current.store
    val config = LocalConfig.current
    Choices(
        listOf(
            IconShape.NONE to stringResource(R.string.shape_none), IconShape.ROUND to stringResource(R.string.shape_round),
            IconShape.SQUIRCLE to stringResource(R.string.shape_squircle), IconShape.DROP to stringResource(R.string.shape_drop),
        ),
        config.shape,
    ) { v -> store.edit { it.copy(shape = v) } }
    if (config.shape == IconShape.NONE) return
    Text(stringResource(R.string.fill), Modifier.padding(top = 14.dp, bottom = 8.dp), style = Type.label)
    Choices(
        listOf(Fill.GLASS to stringResource(R.string.fill_glass), Fill.DARK to stringResource(R.string.fill_dark), Fill.SOLID to stringResource(R.string.fill_solid), Fill.LINE to stringResource(R.string.fill_line)),
        config.iconStyle.fill,
    ) { v -> store.edit { it.withStyle { s -> s.copy(fill = v) } } }
}

@Composable
fun EffectsPart() {
    val store = LocalApp.current.store
    val resources = LocalResources.current
    val style = LocalConfig.current.iconStyle
    fun set(change: (IconStyle) -> IconStyle) = store.edit { it.withStyle(change) }
    SwitchLine(stringResource(R.string.effect_shadow), style.shadow) { v -> set { it.copy(shadow = v) } }
    SwitchLine(stringResource(R.string.effect_halo), style.halo) { v -> set { it.copy(halo = v) } }
    if (style.halo) StyleSlide(R.string.effect_glow, style.glow.toFloat(), 1f..10f, 1f, say = { it.roundToInt().toString() }) { s, v -> s.copy(glow = v.roundToInt()) }
    SwitchLine(stringResource(R.string.effect_relief), style.relief) { v -> set { it.copy(relief = v) } }
    StyleSlide(R.string.effect_opacity, style.opacity.toFloat(), 30f..100f, 5f, say = { resources.getString(R.string.percent, it.roundToInt()) }) { s, v -> s.copy(opacity = v.roundToInt()) }
}

@Composable
fun MotionPart() {
    val store = LocalApp.current.store
    val style = LocalConfig.current.iconStyle
    fun set(change: (IconStyle) -> IconStyle) = store.edit { it.withStyle(change) }
    SwitchLine(stringResource(R.string.motion_bounce), style.bounce) { v -> set { it.copy(bounce = v) } }
    SwitchLine(stringResource(R.string.motion_breathe), style.breathes) { v -> set { it.copy(breathe = v, halo = it.halo || v) } }
    SwitchLine(stringResource(R.string.motion_flow), style.flows) { v -> set { it.copy(flow = v, ink = if (v) Ink.GRADIENT else it.ink) } }
}

/** The nearest value of [range] that is a whole number of [step] from its start. */
internal fun stepped(value: Float, range: ClosedFloatingPointRange<Float>, step: Float): Float =
    (range.start + ((value - range.start) / step).roundToInt() * step).coerceIn(range).let { if (abs(it - it.roundToInt()) < .0001f) it.roundToInt().toFloat() else it }
