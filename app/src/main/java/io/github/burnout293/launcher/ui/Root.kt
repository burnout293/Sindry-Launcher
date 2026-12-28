package io.github.burnout293.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.burnout293.launcher.LauncherApp
import io.github.burnout293.launcher.MainActivity
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.Runner
import io.github.burnout293.launcher.data.Action
import io.github.burnout293.launcher.data.Direction
import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.data.LookStyle
import io.github.burnout293.launcher.home.HomeScreen
import io.github.burnout293.launcher.system.BadgeService
import io.github.burnout293.launcher.system.Phone
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@Composable
fun Root(activity: MainActivity, app: LauncherApp) {
    val config by app.store.config.collectAsState()
    val accent by app.wallpaper.accent.collectAsState()
    val canBlur by activity.canBlur.collectAsState()
    val badges by BadgeService.counts.collectAsState()
    val scope = rememberCoroutineScope()
    val shell = remember { Shell(scope) { millis, buttons -> Phone.readingTime(activity, millis, buttons) }.also { activity.shell = it } }
    val runner = remember { Runner(activity, app, shell) }
    val shared by app.shared.collectAsState()
    val style = shared?.style ?: config.style
    val look = remember(style, shared, accent, canBlur) { Look.of(style, shared?.color ?: accent, canBlur) }

    LaunchedEffect(config.immersive) { activity.immersive(config.immersive) }
    LaunchedEffect(config.news) {
        shell.hasNews = config.news
        if (!config.news && shell.x.value < 1f) shell.go(1)
    }
    LaunchedEffect(style, canBlur) {
        // Opaque pages hide the wallpaper: no need to blur it.
        if (style != LookStyle.GLASS || !canBlur) activity.blur(0f) else snapshotFlow { if (shell.settings) 0f else shell.away }.collect(activity::blur)
    }
    LaunchedEffect(Unit) { if (!app.store.config.value.welcomed) shell.show(Sheet.Welcome) }
    LaunchedEffect(Unit) {
        activity.toUpdates.collect {
            if (it) shell.openUpdates()
            activity.toUpdates.value = false
        }
    }
    LifecycleResumeEffect(Unit) {
        // Only counts as said once it had time to be read: the user may be on their way to an app.
        val saying = scope.launch {
            app.updates.state.map { it.unsaid }.distinctUntilChanged().filterNotNull().collectLatest { news ->
                shell.say(news, R.string.see) {
                    app.updates.heard()
                    shell.openUpdates()
                }
                delay(3_000)
                app.updates.heard()
            }
        }
        onPauseOrDispose { saying.cancel() }
    }
    // Home is the end of the road: back never leaves it.
    BackHandler { shell.back() }

    CompositionLocalProvider(LocalApp provides app, LocalConfig provides config, LocalLook provides look, LocalBadges provides badges, LocalShell provides shell) {
        MaterialTheme(darkColorScheme(primary = look.accent, onPrimary = look.onAccent, surface = look.sheet)) {
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val width = constraints.maxWidth.toFloat()
                val height = maxHeight
                Box(Modifier.fillMaxSize().graphicsLayer { alpha = shell.away }.background(look.veil))
                HomeScreen(runner)

                val sideways = Modifier.draggable(
                    rememberDraggableState { shell.dragPages(it / width) }, Orientation.Horizontal,
                    onDragStopped = { shell.endPages(it / width) },
                )
                if (config.news) Box(Modifier.fillMaxSize().graphicsLayer { translationX = -shell.x.value * size.width }.then(sideways).background(look.page)) { NewsPage(runner) }
                Box(Modifier.fillMaxSize().graphicsLayer { translationX = (shell.searchPage - shell.x.value) * size.width }.then(sideways).background(look.page)) { SearchPage(runner) }
                if (config.layout != HomeLayout.NO_DRAWER) Drawer(runner)

                AnimatedVisibility(shell.settings, enter = fadeIn(tween(150)) + slideInVertically { it / 12 }, exit = fadeOut(tween(120))) { SettingsPage(activity, runner) }
                shell.radial?.let { RadialLabels(it, runner) }
                Sheets(height, activity, runner)
                Message(Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

/** The labels around an icon while it is being swiped. */
@Composable
private fun RadialLabels(radial: Shell.Radial, runner: Runner) {
    val look = LocalLook.current
    val swipes = LocalConfig.current.swipes[radial.app].orEmpty().filterValues { it != Action.NONE }.toList()
    Layout(
        content = {
            swipes.forEach { (direction, action) ->
                val hot = direction == radial.direction
                Row(
                    Modifier.background(if (hot) look.accent else Color(0xFF202838), RoundedCornerShape(10.dp)).padding(horizontal = 11.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    val ink = if (hot) look.onAccent else Color.White
                    val turn = when (direction) {
                        Direction.UP -> 0f
                        Direction.RIGHT -> 90f
                        Direction.DOWN -> 180f
                        Direction.LEFT -> -90f
                    }
                    Glyph(R.drawable.g_chevron_up, null, Modifier.graphicsLayer { rotationZ = turn }, 17.dp, ink)
                    Text(runner.label(action), style = Type.label, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        modifier = Modifier.fillMaxSize().background(Color(0xFF060910).copy(alpha = .42f)).navigationBarsPadding(),
    ) { measurables, constraints ->
        val boxes = measurables.map { it.measure(Constraints(maxWidth = constraints.maxWidth * 2 / 3)) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            val edge = 8.dp.roundToPx()
            val row = 46.dp.roundToPx()
            // A label with no room on its side joins a stack above the icon, and "up" stays on top of it.
            fun crowded(i: Int): Boolean = when (swipes[i].first) {
                Direction.UP -> false
                Direction.DOWN -> radial.y + 58.dp.toPx() + boxes[i].height / 2 > constraints.maxHeight - edge
                Direction.LEFT -> radial.x - 40.dp.toPx() - boxes[i].width < edge
                Direction.RIGHT -> radial.x + 40.dp.toPx() + boxes[i].width > constraints.maxWidth - edge
            }
            val stack = swipes.indices.filter(::crowded).sortedBy { swipes[it].first == Direction.DOWN }.reversed()
            fun above(level: Int) = -(58.dp.toPx() + level * row)
            boxes.forEachIndexed { i, box ->
                val beside = 40.dp.toPx() + box.width / 2
                val (dx, dy) = if (i in stack) 0f to above(stack.indexOf(i)) else when (swipes[i].first) {
                    Direction.UP -> 0f to if (stack.isEmpty()) -72.dp.toPx() else above(stack.size)
                    Direction.DOWN -> 0f to 58.dp.toPx()
                    Direction.LEFT -> -beside to 0f
                    Direction.RIGHT -> beside to 0f
                }
                box.place(
                    (radial.x + dx - box.width / 2).toInt().coerceIn(edge, (constraints.maxWidth - box.width - edge).coerceAtLeast(edge)),
                    (radial.y + dy - box.height / 2).toInt().coerceIn(48.dp.roundToPx(), constraints.maxHeight - box.height - edge),
                )
            }
        }
    }
}

@Composable
private fun Sheets(height: androidx.compose.ui.unit.Dp, activity: MainActivity, runner: Runner) {
    val shell = LocalShell.current
    val look = LocalLook.current
    val top = shell.sheets.lastOrNull()
    // Still shown while it slides away.
    var last by remember { mutableStateOf<Sheet?>(null) }
    if (top != null) last = top
    AnimatedVisibility(top != null, enter = fadeIn(tween(140)), exit = fadeOut(tween(140))) {
        Box(Modifier.fillMaxSize().background(Color(0xFF05080E).copy(alpha = .5f)).clickable(remember { MutableInteractionSource() }, null) { shell.closeSheet() })
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        AnimatedVisibility(top != null, enter = slideInVertically(tween(220)) { it }, exit = slideOutVertically(tween(180)) { it }) {
            val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
            Box(
                Modifier.widthIn(max = 640.dp).fillMaxWidth().heightIn(max = height * .84f).clip(shape).background(look.sheet)
                    // Touches between the controls must not close the sheet.
                    .clickable(remember { MutableInteractionSource() }, null) {}
                    .navigationBarsPadding().imePadding(),
            ) { last?.let { SheetContent(it, activity, runner) } }
        }
    }
}

@Composable
private fun Message(modifier: Modifier) {
    val shell = LocalShell.current
    var last by remember { mutableStateOf(Shell.Message("", null)) }
    shell.message?.let { last = it }
    AnimatedVisibility(shell.message != null, modifier.navigationBarsPadding().padding(bottom = 108.dp, start = 24.dp, end = 24.dp), enter = fadeIn(), exit = fadeOut()) {
        val ink = Color(0xFF16202B)
        Row(Modifier.background(Color(0xFFF4F6F8), RoundedCornerShape(10.dp)).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(last.text, Modifier.weight(1f, fill = false).padding(vertical = 11.dp), style = Type.label, color = ink)
            last.act?.let { act ->
                Box(Modifier.padding(start = 6.dp).heightIn(min = 44.dp).clickable(role = Role.Button) { shell.hush(); act() }.padding(horizontal = 10.dp), Alignment.Center) {
                    Text(stringResource(last.label), style = Type.label.copy(textDecoration = TextDecoration.Underline), color = ink)
                }
            }
        }
    }
}
