package io.github.burnout293.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.Runner
import io.github.burnout293.launcher.data.Action
import io.github.burnout293.launcher.data.BadgeMode
import io.github.burnout293.launcher.home.categories

private const val ALL = ""

/** All the apps, one category at a time. Slides up from the bottom, and down again when pulled from the top. */
@Composable
fun Drawer(runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    val look = LocalLook.current
    val badges = LocalBadges.current
    val installed by app.apps.apps.collectAsState()
    var tab by rememberSaveable { mutableStateOf(ALL) }
    val category = config.categories.firstOrNull { it.id == tab }
    val shown = remember(installed, config.hidden) { installed.orEmpty().filter { it.key !in config.hidden } }
    val apps = remember(shown, category, config.sorted) { if (category == null) shown else shown.filter { category.id in it.categories(config) } }
    val grid = rememberLazyGridState()
    LaunchedEffect(tab) { grid.scrollToItem(0) }

    var height by remember { mutableStateOf(1f) }
    val pull = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // While partly pulled down, going back up must first open the drawer again.
                if (shell.drawerWhole || available.y >= 0) return Offset.Zero
                shell.dragDrawer(-available.y / height)
                return Offset(0f, available.y)
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (available.y <= 0 || source != NestedScrollSource.UserInput) return Offset.Zero
                shell.dragDrawer(-available.y / height)
                return Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (shell.drawerWhole) return Velocity.Zero
                shell.endDrawer(-available.y / height)
                return available
            }
        }
    }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Row(
        Modifier.fillMaxSize().onSizeChanged { height = it.height.toFloat() }
            .graphicsLayer { translationY = (1f - shell.drawer.value) * size.height }
            .background(look.page).nestedScroll(pull),
    ) {
        Column(Modifier.weight(1f)) {
            Row(
                Modifier.fillMaxWidth()
                    .draggable(
                        rememberDraggableState { shell.dragDrawer(-it / height) }, Orientation.Vertical,
                        onDragStopped = { shell.endDrawer(-it / height) },
                    )
                    .padding(start = 18.dp, end = 4.dp, top = top + 8.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(category?.name ?: stringResource(R.string.all_apps), Modifier.weight(1f), style = Type.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                GlyphButton(R.drawable.g_search, stringResource(R.string.search)) { runner.run(Action.SEARCH) }
                GlyphButton(R.drawable.g_pencil, stringResource(R.string.edit_categories)) { shell.show(Sheet.Categories) }
            }
            LazyVerticalGrid(
                GridCells.Adaptive(72.dp), Modifier.fillMaxSize(), grid,
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 6.dp, bottom = bottom + 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(apps, key = { it.key }) { entry ->
                    AppCell(entry, Modifier.animateItem(), onLongClick = { shell.show(Sheet.App(entry.key)) }) { runner.open(entry) }
                }
            }
        }
        val busy = remember(badges, shown, config.sorted) { shown.filter { (badges[it.pkg] ?: 0) > 0 }.flatMap { it.categories(config) }.toSet() }
        LazyColumn(
            Modifier.width(76.dp).fillMaxHeight().background(look.card),
            contentPadding = PaddingValues(top = top + 4.dp, bottom = bottom + 8.dp),
        ) {
            item(ALL) { Tab(stringResource(R.string.all_apps), R.drawable.g_layout_grid, tab == ALL, false) { tab = ALL } }
            items(config.categories, key = { it.id }) { c ->
                Tab(c.name, categoryGlyph(c.glyph), tab == c.id, c.id in busy && config.badges != BadgeMode.NONE) { tab = c.id }
            }
        }
    }
}

@Composable
private fun Tab(name: String, glyph: Int, on: Boolean, badge: Boolean, onClick: () -> Unit) {
    val look = LocalLook.current
    Box(Modifier.fillMaxWidth().heightIn(min = 62.dp).semantics { selected = on }.clickable(role = Role.Tab, onClick = onClick)) {
        if (on) Box(Modifier.align(Alignment.CenterStart).size(4.dp, 34.dp).background(look.accent, RoundedCornerShape(topEnd = 3.dp, bottomEnd = 3.dp)))
        Column(
            Modifier.align(Alignment.Center).padding(vertical = 6.dp, horizontal = 3.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val ink = if (on) androidx.compose.ui.graphics.Color.White else look.dim
            Box {
                Glyph(glyph, null, size = 24.dp, tint = ink)
                if (badge) Box(Modifier.align(Alignment.TopEnd).offset(5.dp, (-3).dp).size(9.dp).background(look.accent, CircleShape))
            }
            // "Communication" is a little too long for the bar: a long name shrinks before it is cut.
            Text(name, style = Type.narrowCaption, color = ink, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis,
                autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = Type.narrowCaption.fontSize, stepSize = .25.sp))
        }
    }
}
