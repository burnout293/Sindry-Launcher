package io.github.burnout293.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import io.github.burnout293.launcher.BuildConfig
import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.data.ItemKind
import io.github.burnout293.launcher.home.Homes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val FAINT = Color.White.copy(alpha = .6f)
private val GLASS = Color.White.copy(alpha = .2f)

/** Draws in the units of the real screen: 1 is one dp of it, whatever the size of the preview. */
private class Small(private val scope: DrawScope, width: Float) {
    private val scale = scope.size.width / width
    val height = scope.size.height / scale

    fun dot(x: Float, y: Float, radius: Float, color: Color = Color.White) = scope.drawCircle(color, radius * scale, Offset(x * scale, y * scale))

    fun box(x: Float, y: Float, w: Float, h: Float, color: Color = Color.White, corner: Float = 3f) =
        scope.drawRoundRect(color, Offset(x * scale, y * scale), Size(w * scale, h * scale), CornerRadius(corner * scale))
}

/** The home screen with [layout], in small: the user's own icons and widgets, where [Homes] puts them. */
@Composable
fun LayoutPreview(layout: HomeLayout, usual: List<String>) {
    val app = LocalApp.current
    val config = LocalConfig.current
    val density = LocalDensity.current
    val wallpaper by app.wallpaper.accent.collectAsState()
    val installed by app.apps.apps.collectAsState()
    val entries = installed.orEmpty()
    val screen = LocalWindowInfo.current.containerSize
    val width = screen.width / density.density
    val whole = screen.height / density.density
    val bar = WindowInsets.navigationBars.getBottom(density) / density.density
    // As the home screen does: only the free layout runs behind a thin bar.
    val height = if (layout == HomeLayout.FRAME && bar <= 32f) whole else whole - bar
    val placement = remember(layout, config.homes, config.hidden, entries, usual, width, height) {
        val keys = entries.map { it.key }
        val plan = config.homes[layout] ?: Homes.firstPlan(layout, usual, keys, google = entries.count { "google" in it.auto } > 1)
        Homes.place(layout, Homes.shown(layout, plan, keys, config.hidden), width, height)
    }
    val names = remember(entries, config.categories) { entries.associate { it.key to it.label } + config.categories.associate { it.id to it.name } }
    val measurer = rememberTextMeasurer()
    val hour = remember(measurer, density) { measurer.measure("12:30", Type.clock) }

    Canvas(Modifier.fillMaxWidth().aspectRatio(width / whole)) {
        waves(wallpaper)
        val small = Small(this, width)
        val dock = layout == HomeLayout.GRID || layout == HomeLayout.NO_DRAWER
        if (dock) small.box(12f, height - 78f, width - 24f, 74f, GLASS, 24f)
        if (placement.pages > 1) {
            val pages = placement.pages.coerceAtMost(12)
            repeat(pages) { small.dot(width / 2 + (it - (pages - 1) / 2f) * 14f, height - 89.5f, 3.5f, if (it == 0) Color.White else FAINT) }
        }
        placement.slots.filter { it.page == 0 }.forEach { slot ->
            val name = names[slot.item.ref].orEmpty()
            when (slot.item.kind) {
                ItemKind.CLOCK -> {
                    val scale = size.width / screen.width * if (layout == HomeLayout.GRID) .8f else 1f
                    val left = slot.x * size.width / width - if (layout == HomeLayout.MINIMAL) 0f else hour.size.width * scale / 2
                    drawContext.canvas.save()
                    drawContext.transform.translate(left, slot.y * size.width / width - hour.size.height * scale * .65f)
                    drawContext.transform.scale(scale, scale, Offset.Zero)
                    drawText(hour)
                    drawContext.canvas.restore()
                }
                ItemKind.WIDGET -> small.box(slot.x - slot.item.w / 2, slot.y - slot.item.h / 2, slot.item.w, slot.item.h, GLASS, 20f)
                ItemKind.APP, ItemKind.GROUP -> if (layout == HomeLayout.MINIMAL) {
                    small.box(slot.x, slot.y - 7f, (name.length * 11.5f).coerceIn(24f, width - 2 * slot.x), 14f, corner = 5f)
                } else {
                    if (slot.item.kind == ItemKind.APP) small.dot(slot.x, slot.y, 18f) else {
                        small.box(slot.x - 22f, slot.y - 22f, 44f, 44f, GLASS, 13f)
                        for (dx in listOf(-9f, 9f)) for (dy in listOf(-9f, 9f)) small.dot(slot.x + dx, slot.y + dy, 6.5f)
                    }
                    if (dock && !slot.docked) small.box(slot.x - 20f, slot.y + 32f, 40f, 7f, FAINT)
                }
            }
        }
    }
}

/** The apps that a new home screen starts with, for the layouts that were never used. */
@Composable
fun usualApps(): List<String> {
    val app = LocalApp.current
    val installed by app.apps.apps.collectAsState()
    val usual by produceState(emptyList(), installed) { value = withContext(Dispatchers.IO) { app.apps.usual() } }
    return usual
}

private const val WIDTH = 400f

/** Behind a page of the launcher: its own colour, or the wallpaper under its veil. */
private fun DrawScope.behind(look: Look, wallpaper: Int?) {
    if (look.page == Color.Transparent) {
        waves(wallpaper)
        drawRect(look.veil)
    } else {
        drawRect(look.page)
    }
}

/** The list of apps with the colours of [look], in small. */
@Composable
fun LookPreview(look: Look) {
    val wallpaper by LocalApp.current.wallpaper.accent.collectAsState()
    Canvas(Modifier.fillMaxWidth().aspectRatio(.5f)) {
        behind(look, wallpaper)
        val small = Small(this, WIDTH)
        val rail = WIDTH - 88f
        small.box(rail, 0f, 88f, small.height, look.card, 0f)
        repeat(8) { i ->
            val y = 74f + i * 92f
            if (i == 0) small.box(rail + 10f, y - 32f, 68f, 64f, look.accent, 16f)
            small.dot(rail + 44f, y - 8f, 12f, if (i == 0) look.onAccent else Color.White)
            small.box(rail + 24f, y + 14f, 40f, 7f, if (i == 0) look.onAccent else look.dim)
        }
        small.box(22f, 46f, 130f, 24f, corner = 6f)
        for (row in 0..6) for (column in 0..2) {
            val x = 56f + column * 100f
            val y = 136f + row * 100f
            small.dot(x, y, 22f)
            small.box(x - 24f, y + 34f, 48f, 8f, look.dim)
        }
    }
}

/** The page of news, in small. */
@Composable
fun NewsPreview(modifier: Modifier = Modifier) {
    val look = LocalLook.current
    val wallpaper by LocalApp.current.wallpaper.accent.collectAsState()
    val screen = LocalWindowInfo.current.containerSize
    Canvas(modifier.fillMaxWidth().aspectRatio(screen.width.toFloat() / screen.height)) {
        behind(look, wallpaper)
        val small = Small(this, WIDTH)
        small.box(22f, 46f, 150f, 24f, corner = 6f)
        small.box(22f, 96f, 356f, 200f, look.card, 12f)
        small.box(22f, 314f, 330f, 16f)
        small.box(22f, 340f, 170f, 11f, look.dim)
        repeat(((small.height - 384f) / 112f).toInt().coerceAtLeast(0) + 1) { i ->
            val y = 384f + i * 112f
            small.box(22f, y, 356f, 1.5f, look.rule, 0f)
            small.box(22f, y + 20f, 220f, 15f)
            small.box(22f, y + 44f, 180f, 15f)
            small.box(22f, y + 72f, 120f, 11f, look.dim)
            small.box(276f, y + 16f, 102f, 80f, look.card, 10f)
        }
    }
}

/** Some of the user's apps as the launcher draws them now, two of them with a badge where there are any. */
@Composable
fun IconsPreview() {
    val app = LocalApp.current
    val config = LocalConfig.current
    val wallpaper by app.wallpaper.accent.collectAsState()
    val installed by app.apps.apps.collectAsState()
    val usual = usualApps()
    val shown = remember(installed, usual, config.hidden, config.iconOverrides) {
        val byKey = installed.orEmpty().associateBy { it.key }
        // An icon chosen by hand does not follow the settings of this page.
        (usual + byKey.keys).distinct().mapNotNull(byKey::get).filter { it.key !in config.hidden && it.key !in config.iconOverrides }.distinctBy { it.pkg }.take(5)
    }
    val badges = remember(shown) {
        if (BuildConfig.SERVICES) listOfNotNull(shown.getOrNull(1)?.let { it.pkg to 1 }, shown.getOrNull(3)?.let { it.pkg to 3 }).toMap() else emptyMap()
    }
    CompositionLocalProvider(LocalBadges provides badges) {
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).drawBehind { waves(wallpaper) }.padding(vertical = 18.dp, horizontal = 6.dp).clearAndSetSemantics {},
            horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
        ) {
            if (shown.isEmpty()) Box(Modifier.padding(26.dp))
            shown.forEach { AppIcon(it) }
        }
    }
}
