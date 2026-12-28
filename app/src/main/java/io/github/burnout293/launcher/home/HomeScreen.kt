package io.github.burnout293.launcher.home

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.zIndex
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.Runner
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.HomeItem
import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.data.ItemKind
import io.github.burnout293.launcher.ui.AppIcon
import io.github.burnout293.launcher.ui.BoxOfIcons
import io.github.burnout293.launcher.ui.Glyph
import io.github.burnout293.launcher.ui.ICON_BOX
import io.github.burnout293.launcher.ui.LocalApp
import io.github.burnout293.launcher.ui.LocalConfig
import io.github.burnout293.launcher.ui.LocalIconMotion
import io.github.burnout293.launcher.ui.LocalLook
import io.github.burnout293.launcher.ui.LocalShell
import io.github.burnout293.launcher.ui.PillButton
import io.github.burnout293.launcher.ui.Type
import io.github.burnout293.launcher.ui.bounce
import io.github.burnout293.launcher.ui.rememberIconMotion
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val GOOGLE = "google"

@Composable
fun HomeScreen(runner: Runner) {
    val app = LocalApp.current
    val config = LocalConfig.current
    val shell = LocalShell.current
    val look = LocalLook.current
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val installed by app.apps.apps.collectAsState()
    val entries = installed ?: return
    val byKey = remember(entries) { entries.associateBy { it.key } }

    LaunchedEffect(config.layout, entries) {
        if (config.layout in config.homes || entries.isEmpty()) return@LaunchedEffect
        val usual = withContext(Dispatchers.IO) { app.apps.usual() }
        app.store.edit { c -> if (c.layout in c.homes) c else c.withHome { Homes.firstPlan(c.layout, usual, entries.map { it.key }, google = entries.count { GOOGLE in it.auto } > 1) } }
    }

    val controller = remember {
        HomeController(
            app, shell, runner, density.density,
            buzz = { haptics.performHapticFeedback(HapticFeedbackType.LongPress) },
            tick = { haptics.performHapticFeedback(HapticFeedbackType.SegmentTick) },
        )
    }
    val bottom = with(density) { WindowInsets.navigationBars.getBottom(density).toDp() }

    // The free layout runs behind the thin bar of gesture navigation; a dock or an arc would sit under it.
    val wholeHeight = config.layout == HomeLayout.FRAME && bottom <= 32.dp
    BoxWithConstraints(Modifier.fillMaxSize().padding(bottom = if (wholeHeight) 0.dp else bottom)) {
        val width = maxWidth.value
        val height = maxHeight.value
        val plan = remember(config.home, config.hidden, config.layout, byKey) {
            Homes.shown(config.layout, config.home, entries.map { it.key }, config.hidden)
        }
        val placement = remember(config.layout, plan, width, height) { Homes.place(config.layout, plan, width, height) }
        val names = if (config.layout == HomeLayout.GRID || config.layout == HomeLayout.NO_DRAWER) with(density) { (Type.captionOnPicture.lineHeight * 2).toDp().value } else 0f
        val scales = remember(placement, width, config.shape, config.iconStyle.size, names) { IconFit.scales(config.layout, placement, width, config.shape, config.iconStyle.size / 100f, names) }
        SideEffect {
            controller.update(config, plan, placement, scales, width, height)
            shell.homePages = placement.pages
        }
        LaunchedEffect(placement.pages) {
            if (shell.x.value > placement.pages && shell.x.value < shell.searchPage) shell.go(placement.pages)
        }

        val alone by remember { derivedStateOf { shell.homeAlone } }
        val motion = rememberIconMotion(config.iconStyle, alone && config.layout != HomeLayout.MINIMAL)
        Box(Modifier.fillMaxSize().pointerInput(controller) { homeGestures(controller) }) {
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    translationX = -(shell.x.value - 1f) * size.width
                    alpha = 1f - shell.drawer.value
                },
            ) {
                CompositionLocalProvider(LocalIconMotion provides motion) {
                    placement.slots.filterNot { it.docked }.forEach { slot -> key(slot.item.id) { Placed(slot, scales[slot.item.id] ?: 1f, controller, byKey, runner) } }
                }
            }
            val docked = placement.slots.filter { it.docked }
            Box(
                Modifier.fillMaxSize().graphicsLayer {
                    val x = shell.x.value
                    translationX = when {
                        x < 1f -> (1f - x) * size.width
                        x > shell.homePages -> (shell.homePages - x) * size.width
                        else -> 0f
                    }
                    alpha = 1f - shell.drawer.value
                },
            ) {
                if (docked.isNotEmpty() || config.layout == HomeLayout.GRID || config.layout == HomeLayout.NO_DRAWER) {
                    Box(
                        Modifier.align(Alignment.BottomCenter).padding(horizontal = 12.dp, vertical = 4.dp).fillMaxWidth().height(74.dp)
                            .background(if (look.page == Color.Transparent) Color.White.copy(alpha = .17f) else look.page, RoundedCornerShape(24.dp)),
                    )
                }
                CompositionLocalProvider(LocalIconMotion provides motion) {
                    docked.forEach { slot -> key("dock" + slot.item.id) { Placed(slot, scales[slot.item.id] ?: 1f, controller, byKey, runner) } }
                }
                if (placement.pages > 1) PageDots(placement.pages, Modifier.align(Alignment.BottomCenter).padding(bottom = 86.dp))
            }
            Guides(controller)
        }
        if (shell.editing) EditBar(controller)
        Bin(controller)
    }
}

/** Puts an item at its place, and lets it glide there when the place changes. */
@Composable
private fun Placed(slot: Slot, size: Float, controller: HomeController, byKey: Map<String, AppEntry>, runner: Runner) {
    val config = LocalConfig.current
    val shell = LocalShell.current
    val item = slot.item
    val target = Offset(slot.page * controller.width + slot.x, slot.y)
    val place = remember { Animatable(target, Offset.VectorConverter) }
    val dragged = controller.drag?.takeIf { it.id == item.id }?.at
        // The dock does not move with the pages.
        ?.let { if (slot.docked) it - Offset((shell.x.value - 1f) * controller.width, 0f) else it }
    val held = dragged ?: controller.resize?.takeIf { it.id == item.id }?.at
    LaunchedEffect(target, held) {
        if (held != null) place.snapTo(held) else place.animateTo(target, spring(stiffness = Spring.StiffnessMediumLow))
    }
    val lifted = dragged != null || controller.lifted == item.id
    val scale by animateFloatAsState(if (!lifted) 1f else if (controller.bin != null) .7f else if (item.kind == ItemKind.WIDGET) 1.03f else 1.14f, label = "lift")
    val fromStart = config.layout == HomeLayout.MINIMAL
    val labels = config.layout == HomeLayout.GRID || config.layout == HomeLayout.NO_DRAWER
    val entry = byKey[item.ref]
    val name = when (item.kind) {
        ItemKind.APP -> entry?.label ?: return
        ItemKind.GROUP -> config.categories.firstOrNull { it.id == item.ref }?.name ?: return
        ItemKind.CLOCK -> stringResource(R.string.clock)
        ItemKind.WIDGET -> ""
    }
    val open = stringResource(R.string.open)
    val swipes = config.swipes[item.ref].orEmpty()
    Box(
        Modifier
            .zIndex(if (lifted) 1f else 0f)
            .layout { measurable, constraints ->
                val box = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                controller.sizes[item.id] = Offset(box.width / density, box.height / density)
                layout(constraints.maxWidth, constraints.maxHeight) {
                    val at = held ?: place.value
                    // An icon is centred on its picture: its name hangs below.
                    val above = if (item.kind == ItemKind.APP && !fromStart || item.kind == ItemKind.GROUP && !fromStart) (4.dp + 26.dp * size).roundToPx() else box.height / 2
                    box.place((at.x * density).toInt() - if (fromStart) 0 else box.width / 2, (at.y * density).toInt() - above)
                }
            }
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (lifted && controller.bin != null) .6f else 1f
            }
            .then(
                // Touch is handled by the whole home screen; this is for screen readers.
                if (item.kind == ItemKind.WIDGET) Modifier else Modifier.clearAndSetSemantics {
                    contentDescription = name
                    role = Role.Button
                    onClick(open) { controller.activate(item); true }
                    onLongClick { controller.menu(item); true }
                    customActions = swipes.values.map { action -> CustomAccessibilityAction(runner.label(action)) { runner.run(action); true } }
                },
            ),
    ) {
        when (item.kind) {
            ItemKind.APP, ItemKind.GROUP -> if (fromStart) {
                Text(name, Modifier.padding(vertical = 8.dp), style = Type.word, maxLines = 1)
            } else {
                Column(
                    // As wide as the columns allow, for names such as "Communication".
                    Modifier.width((if (labels) (controller.width * .24f - 4f).coerceIn(78f, 94f).dp else 78.dp).coerceAtLeast(ICON_BOX.dp * size)).padding(top = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Box(if (shell.editing) Modifier.border(1.dp, Color.White.copy(alpha = .45f), RoundedCornerShape(15.dp)) else Modifier.bounce(controller.touches(item.id))) {
                        if (entry != null) AppIcon(entry, marks = swipes.keys, most = size) else GroupIcon(item.ref, byKey, size)
                    }
                    if (labels && !slot.docked) Text(name, style = Type.captionOnPicture, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            ItemKind.CLOCK -> Clock(fromStart, compact = config.layout == HomeLayout.GRID)
            ItemKind.WIDGET -> WidgetBox(item, controller)
        }
    }
}

@Composable
private fun GroupIcon(category: String, byKey: Map<String, AppEntry>, size: Float) {
    val config = LocalConfig.current
    val inside = remember(category, byKey, config.sorted, config.hidden) { byKey.values.filter { category in it.categories(config) && it.key !in config.hidden }.sortedBy { it.search }.take(4) }
    BoxOfIcons(inside, size)
}

/** Categories of an app: chosen by the user, or guessed. */
fun AppEntry.categories(config: Config): Collection<String> = config.sorted[key] ?: auto

@Composable
private fun Clock(fromStart: Boolean, compact: Boolean) {
    val context = LocalContext.current
    val now by produceState(Date()) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                value = Date()
            }
        }
        context.registerReceiver(
            receiver,
            IntentFilter(Intent.ACTION_TIME_TICK).apply {
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            },
        )
        awaitDispose { context.unregisterReceiver(receiver) }
    }
    Column(horizontalAlignment = if (fromStart) Alignment.Start else Alignment.CenterHorizontally) {
        Text(SimpleDateFormat("HH:mm", Locale.FRENCH).format(now), style = if (compact) Type.clock.copy(fontSize = Type.clock.fontSize * .8f) else Type.clock, maxLines = 1)
        Text(SimpleDateFormat("EEE d MMMM", Locale.FRENCH).format(now), style = Type.date, maxLines = 1)
    }
}

@Composable
private fun WidgetBox(item: HomeItem, controller: HomeController) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val id = item.ref.toIntOrNull() ?: return
    val live = controller.resize?.takeIf { it.id == item.id }?.size
    val width = live?.x ?: item.w
    val height = live?.y ?: item.h
    Box(Modifier.size(width.dp, height.dp)) {
        AndroidView(
            factory = { context -> FrameLayout(context).apply { app.widgets.view(id)?.let { addView(it, FrameLayout.LayoutParams(-1, -1)) } } },
            modifier = Modifier.fillMaxSize(),
            onRelease = { it.removeAllViews() },
        )
        LaunchedEffect(item.w, item.h) { app.widgets.resized(id, item.w, item.h) }
        if (shell.editing) {
            Box(Modifier.fillMaxSize().border(1.5.dp, Color.White.copy(alpha = .8f), RoundedCornerShape(12.dp)))
            val accent = LocalLook.current.accent
            for ((side, x, y) in listOf(Triple(Alignment.CenterStart, -9, 0), Triple(Alignment.CenterEnd, 9, 0), Triple(Alignment.TopCenter, 0, -9), Triple(Alignment.BottomCenter, 0, 9))) {
                Box(Modifier.align(side).offset(x.dp, y.dp).size(18.dp).background(accent, CircleShape).border(2.dp, Color.White, CircleShape))
            }
        }
    }
}

@Composable
private fun PageDots(count: Int, modifier: Modifier) {
    val shell = LocalShell.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        repeat(count) { i ->
            Box(Modifier.size(7.dp).graphicsLayer { alpha = if (kotlin.math.abs(shell.x.value - 1 - i) < .5f) 1f else .4f }.background(Color.White, CircleShape))
        }
    }
}

/** What the dragged icon lines up with, and rulers along the gaps that are the same. */
@Composable
private fun Guides(controller: HomeController) {
    val pull = controller.pull ?: return
    val color = LocalLook.current.accent
    Canvas(Modifier.fillMaxSize()) {
        val thin = 1.dp.toPx()
        val thick = 2.5.dp.toPx()
        val tick = 5.dp.toPx()
        pull.guideX?.let { drawLine(color.copy(alpha = .7f), Offset(it.dp.toPx(), 0f), Offset(it.dp.toPx(), size.height), thin) }
        pull.guideY?.let { drawLine(color.copy(alpha = .7f), Offset(0f, it.dp.toPx()), Offset(size.width, it.dp.toPx()), thin) }
        val x = pull.at.x.dp.toPx().let { if (it < size.width - 60.dp.toPx()) it + 36.dp.toPx() else it - 36.dp.toPx() }
        for ((from, to) in pull.columnGaps.map { it.from.dp.toPx() to it.to.dp.toPx() }) {
            drawLine(color, Offset(x, from + thick), Offset(x, to - thick), thick)
            for (y in listOf(from + thick, to - thick)) drawLine(color, Offset(x - tick, y), Offset(x + tick, y), thick)
        }
        val y = pull.at.y.dp.toPx().let { if (it > 80.dp.toPx()) it - 36.dp.toPx() else it + 36.dp.toPx() }
        for ((from, to) in pull.rowGaps.map { it.from.dp.toPx() to it.to.dp.toPx() }) {
            drawLine(color, Offset(from + thick, y), Offset(to - thick, y), thick)
            for (end in listOf(from + thick, to - thick)) drawLine(color, Offset(end, y - tick), Offset(end, y + tick), thick)
        }
    }
}

@Composable
private fun EditBar(controller: HomeController) {
    val shell = LocalShell.current
    DisposableEffect(Unit) { onDispose { controller.forgetUneven() } }
    if (controller.drag != null || controller.resize != null) return
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
        if (LocalConfig.current.layout == HomeLayout.FRAME) {
            val already = stringResource(R.string.already_even)
            // Readable on any wallpaper.
            val dark = Modifier.background(Color(0xCC1A202D), RoundedCornerShape(9.dp))
            if (controller.uneven == null) {
                PillButton(stringResource(R.string.even_out), dark) { if (!controller.even()) shell.say(already) }
            } else {
                PillButton(stringResource(R.string.undo_even), dark) { controller.undoEven() }
            }
        }
        PillButton(stringResource(R.string.done), main = true) { shell.editing = false }
    }
}

/** The edge under the finger, while it is a bin. */
@Composable
private fun Bin(controller: HomeController) {
    val edge = controller.bin ?: return
    val top = edge == HomeController.Edge.TOP
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.align(if (top) Alignment.TopCenter else Alignment.BottomCenter).fillMaxWidth().height((if (top) HomeController.BIN_TOP else HomeController.BIN_BOTTOM).dp)
                .background(Color(0xF2C93A36), if (top) RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp) else RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .padding(top = if (top) 38.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
        ) {
            Glyph(R.drawable.g_trash_2, null, size = 22.dp, tint = Color.White)
            Text(stringResource(R.string.bin), style = Type.label, color = Color.White)
        }
    }
}
