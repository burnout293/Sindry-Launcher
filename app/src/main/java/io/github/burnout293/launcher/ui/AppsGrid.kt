package io.github.burnout293.launcher.ui

import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.data.AppFolder
import io.github.burnout293.launcher.data.Cell
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.DrawerSort
import io.github.burnout293.launcher.data.Drop
import io.github.burnout293.launcher.data.arranged
import io.github.burnout293.launcher.data.dropAt
import io.github.burnout293.launcher.data.joinedInDrawer
import io.github.burnout293.launcher.data.movedInDrawer
import io.github.burnout293.launcher.home.categories
import kotlin.math.roundToInt

private class Held(val key: String, val at: Offset, val moving: Boolean)

/** The visible apps of a tab of the drawer: a category, or all of them. */
fun List<AppEntry>.ofTab(tab: String, config: Config): List<AppEntry> = filter { it.key !in config.hidden && (tab.isEmpty() || tab in it.categories(config)) }

/**
 * The apps and folders of [tab], a category, "" or the key of a folder. As on the home screen: hold
 * then drag to move, hold then release for the menu. An app dropped on another makes a folder.
 */
@Composable
fun AppsGrid(tab: String, apps: List<AppEntry>, modifier: Modifier = Modifier, state: LazyGridState = rememberLazyGridState(), padding: PaddingValues, onOpen: (AppEntry) -> Unit) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    val look = LocalLook.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val recents by app.store.recents.collectAsState()
    val byKey = remember(apps) { apps.associateBy { it.key } }
    val shown = remember(tab, apps, recents, config.drawerSort, config.drawerOrder, config.folders) { config.arranged(tab, apps.map { it.key }, recents) }
    val latest by rememberUpdatedState(shown)
    var held by remember(tab) { mutableStateOf<Held?>(null) }
    var height by remember { mutableStateOf(0) }
    val left = with(density) { padding.calculateStartPadding(LayoutDirection.Ltr).toPx() }

    fun cells(): List<Cell> = state.layoutInfo.let { info ->
        info.visibleItemsInfo.map { Cell(it.key as String, it.offset.x + left, (it.offset.y - info.viewportStartOffset).toFloat(), it.size.width.toFloat(), it.size.height.toFloat()) }
    }
    val drop by remember(tab) {
        derivedStateOf {
            held?.takeIf { it.moving }?.let { dropAt(cells(), it.at.x, it.at.y, it.key, joins = AppFolder.idOf(it.key) == null && AppFolder.idOf(tab) == null) }
        }
    }
    val scale = config.iconStyle.size / 100f
    fun menu(key: String) = shell.show(AppFolder.idOf(key)?.let { Sheet.FolderEdit(it) } ?: Sheet.App(key))
    val newName = stringResource(R.string.folder)
    val nowCustom = stringResource(R.string.sort_now_custom)
    fun release(key: String, drop: Drop) {
        val before = app.store.config.value
        if (drop.place == Drop.Place.INTO) {
            val id = "f${System.currentTimeMillis()}"
            app.store.edit { it.joinedInDrawer(tab, latest, key, drop.target, id, newName) }
            if (AppFolder.idOf(drop.target) == null) shell.show(Sheet.FolderEdit(id))
        } else {
            app.store.edit { it.movedInDrawer(tab, latest, key, drop) }
            if (before.drawerSort != DrawerSort.CUSTOM && app.store.config.value.drawerSort == DrawerSort.CUSTOM) shell.say(nowCustom)
        }
    }

    // Held near an edge, the list moves by itself.
    LaunchedEffect(held?.moving == true) {
        val edge = with(density) { 72.dp.toPx() }
        while (held?.moving == true) {
            withFrameNanos {}
            val y = held?.at?.y ?: break
            val push = if (y < edge) y - edge else if (y > height - edge) y - height + edge else 0f
            if (push != 0f) state.scrollBy(push.coerceIn(-edge, edge) * .16f)
        }
    }

    Box(
        modifier.onSizeChanged { height = it.height }.pointerInput(tab) {
            awaitEachGesture {
                // Read before the cells and the list see them: once held, nothing else must react.
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val key = cells().firstOrNull { down.position.x in it.x..it.x + it.w && down.position.y in it.y..it.y + it.h }?.key ?: return@awaitEachGesture
                val left = withTimeoutOrNull(viewConfiguration.longPressTimeoutMillis) {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed || event.changes.size > 1 || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) break
                    }
                }
                if (left != null) return@awaitEachGesture
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                held = Held(key, down.position, false)
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        event.changes.forEach { it.consume() }
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        val moving = held?.moving == true || (change.position - down.position).getDistance() > viewConfiguration.touchSlop
                        held = Held(key, change.position, moving)
                        if (!change.pressed) {
                            val target = drop
                            held = null
                            if (!moving) menu(key) else if (target != null) release(key, target)
                            break
                        }
                    }
                } finally {
                    held = null
                }
            }
        }.drawWithContent {
            val target = drop
            val cell = target?.let { t -> cells().firstOrNull { it.key == t.target } }
            if (cell != null && target.place == Drop.Place.INTO) {
                drawRoundRect(look.accent.copy(alpha = .28f), Offset(cell.x, cell.y), Size(cell.w, cell.h), CornerRadius(12.dp.toPx()))
            }
            drawContent()
            if (cell != null && target.place != Drop.Place.INTO) {
                val thick = 3.dp.toPx()
                val x = (if (target.place == Drop.Place.BEFORE) cell.x else cell.x + cell.w) - thick / 2
                drawRoundRect(look.accent, Offset(x, cell.y + 4.dp.toPx()), Size(thick, (ICON_BOX.dp * scale).toPx() + 4.dp.toPx()), CornerRadius(thick))
            }
        },
    ) {
        LazyVerticalGrid(GridCells.Adaptive(maxOf(72.dp, ICON_BOX.dp * scale)), state = state, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(shown, key = { it }) { key ->
                val place = Modifier.animateItem().graphicsLayer { alpha = if (held?.key == key && held?.moving == true) .25f else 1f }
                val entry = byKey[key]
                if (entry != null) AppCell(entry, place, onLongClick = { menu(key) }, movable = true) { onOpen(entry) }
                else FolderCell(key, byKey, place, onLongClick = { menu(key) }) { AppFolder.idOf(key)?.let { shell.show(Sheet.Folder(it)) } }
            }
        }
        held?.takeIf { it.moving }?.let { drag ->
            val half = with(density) { (ICON_BOX.dp * scale / 2).toPx() }
            Box(Modifier.offset { IntOffset((drag.at.x - half).roundToInt(), (drag.at.y - half * 1.5f).roundToInt()) }.graphicsLayer { scaleX = 1.14f; scaleY = 1.14f }) {
                val entry = byKey[drag.key]
                if (entry != null) AppIcon(entry, badge = false, most = scale) else FolderIcon(drag.key, byKey, scale)
            }
        }
    }
}

@Composable
private fun FolderIcon(key: String, byKey: Map<String, AppEntry>, scale: Float) {
    val folder = LocalConfig.current.folders.firstOrNull { it.key == key }
    BoxOfIcons(folder?.apps.orEmpty().mapNotNull { byKey[it] }.take(4), scale)
}

@Composable
private fun FolderCell(key: String, byKey: Map<String, AppEntry>, modifier: Modifier, onLongClick: () -> Unit, onClick: () -> Unit) {
    val config = LocalConfig.current
    val badges = LocalBadges.current
    val folder = config.folders.firstOrNull { it.key == key }
    val touches = remember { MutableInteractionSource() }
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).held(folder?.name.orEmpty(), onLongClick, touches, onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.bounce(touches)) {
            FolderIcon(key, byKey, config.iconStyle.size / 100f)
            Badge(folder?.apps.orEmpty().mapNotNull { byKey[it]?.pkg }.distinct().sumOf { badges[it] ?: 0 }, Modifier.align(Alignment.TopEnd))
        }
        Text(folder?.name.orEmpty(), Modifier.padding(horizontal = 2.dp), style = Type.caption, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

/** The grid itself reads long presses; screen readers still need to know about them. */
@Composable
fun Modifier.held(label: String, onLongClick: () -> Unit, touches: MutableInteractionSource, onClick: () -> Unit, shown: Indication? = LocalIndication.current): Modifier =
    clickable(touches, shown, onClickLabel = label, role = Role.Button, onClick = onClick).semantics { onLongClick { onLongClick(); true } }
