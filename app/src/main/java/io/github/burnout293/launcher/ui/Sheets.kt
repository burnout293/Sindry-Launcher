package io.github.burnout293.launcher.ui

import android.Manifest
import android.appwidget.AppWidgetProviderInfo
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import io.github.burnout293.launcher.BuildConfig
import io.github.burnout293.launcher.MainActivity
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.Runner
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.apps.plain
import io.github.burnout293.launcher.data.Action
import io.github.burnout293.launcher.data.AppFolder
import io.github.burnout293.launcher.data.Category
import io.github.burnout293.launcher.data.Direction
import io.github.burnout293.launcher.data.DrawerSort
import io.github.burnout293.launcher.data.HomeItem
import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.data.ItemKind
import io.github.burnout293.launcher.data.withInFolder
import io.github.burnout293.launcher.data.withPack
import io.github.burnout293.launcher.data.withoutFolder
import io.github.burnout293.launcher.home.Homes
import io.github.burnout293.launcher.home.categories
import io.github.burnout293.launcher.icons.IconPacks
import io.github.burnout293.launcher.icons.PackInfo
import io.github.burnout293.launcher.icons.SindryPack
import io.github.burnout293.launcher.search.Contacts
import io.github.burnout293.launcher.search.matching
import io.github.burnout293.launcher.system.BadgeService
import io.github.burnout293.launcher.system.LockService
import io.github.burnout293.launcher.system.Phone
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun SheetContent(sheet: Sheet, activity: MainActivity, runner: Runner) = when (sheet) {
    is Sheet.App -> AppSheet(sheet.key, runner)
    is Sheet.Rename -> RenameSheet(sheet.app)
    is Sheet.Group -> GroupSheet(sheet.category, runner)
    Sheet.NewsThemes -> NewsThemesSheet(runner)
    is Sheet.NewsArticle -> NewsArticleSheet(sheet.article, runner)
    is Sheet.NewsTags -> NewsTagsSheet(sheet.article, sheet.more, runner)
    is Sheet.Folder -> FolderSheet(sheet.id, runner)
    is Sheet.FolderEdit -> FolderEditSheet(sheet.id)
    is Sheet.Sort -> SortSheet(sheet.tab)
    Sheet.Categories -> CategoriesSheet()
    is Sheet.Glyphs -> GlyphsSheet(sheet.category)
    Sheet.Hidden -> HiddenSheet(runner)
    Sheet.HomeMenu -> HomeMenu(runner)
    Sheet.Packs -> PacksSheet()
    Sheet.HandIcons -> HandIconsSheet()
    Sheet.NewPack -> NewPackSheet()
    is Sheet.Icon -> IconSheet(sheet.app)
    is Sheet.StyleName -> StyleNameSheet(sheet.id)
    is Sheet.Paint -> PaintSheet(sheet.second)
    Sheet.WidgetList -> WidgetListSheet(activity)
    Sheet.Welcome -> WelcomeSheet(activity, runner)
    is Sheet.PickAction -> PickActionSheet(sheet, runner)
}

@Composable
fun Scrolling(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 24.dp), content = content)

@Composable
fun Head(title: String, text: String? = null) {
    Text(title, style = Type.heading)
    if (text != null) Text(text, Modifier.padding(top = 4.dp, bottom = 8.dp), style = Type.small, color = LocalLook.current.dim)
}

@Composable
fun Part(title: String) = Text(title, Modifier.padding(top = 18.dp, bottom = 8.dp), style = Type.label)

val Direction.title: Int
    get() = when (this) {
        Direction.UP -> R.string.swipe_up
        Direction.DOWN -> R.string.swipe_down
        Direction.LEFT -> R.string.swipe_left
        Direction.RIGHT -> R.string.swipe_right
    }

@Composable
private fun AppSheet(key: String, runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    val installed by app.apps.apps.collectAsState()
    val entry = installed?.firstOrNull { it.key == key } ?: return
    val store = app.store
    val onHome = config.home.items.any { it.kind == ItemKind.APP && it.ref == key } || key in config.home.dock
    Scrolling {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppIcon(entry, badge = false)
            Text(entry.label, Modifier.weight(1f), style = Type.heading, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row {
                GlyphButton(R.drawable.g_pencil, stringResource(R.string.rename)) { shell.show(Sheet.Rename(key)) }
                GlyphButton(R.drawable.g_palette, stringResource(R.string.change_icon)) { shell.show(Sheet.Icon(key)) }
            }
        }
        Text(stringResource(R.string.swipe_why), Modifier.padding(top = 6.dp, bottom = 6.dp), style = Type.small, color = LocalLook.current.dim)
        Direction.entries.forEach { direction ->
            val action = config.swipes[key]?.get(direction) ?: Action.NONE
            val title = stringResource(direction.title)
            ValueLine(title, runner.label(action)) {
                shell.show(Sheet.PickAction("${entry.label} : ${title.lowercase()}", action) { chosen -> store.edit { it.withSwipe(key, direction, chosen) } })
            }
        }
        Part(stringResource(R.string.categories_of_app))
        val mine = entry.categories(config)
        Flow {
            config.categories.forEach { c ->
                Chip(c.name, c.id in mine, Role.Checkbox) {
                    store.edit { now ->
                        val list = (now.sorted[key] ?: entry.auto.toList()).filter { id -> now.categories.any { it.id == id } }
                        now.copy(sorted = now.sorted + (key to if (c.id in list) list - c.id else list + c.id))
                    }
                }
            }
        }
        Part(stringResource(R.string.display))
        Flow {
            if (config.layout != HomeLayout.NO_DRAWER) {
                if (onHome) PillButton(stringResource(R.string.remove_from_home), glyph = R.drawable.g_x) {
                    store.edit { c -> c.withHome { plan -> plan.copy(items = plan.items.filterNot { it.kind == ItemKind.APP && it.ref == key }, dock = plan.dock - key) } }
                } else PillButton(stringResource(R.string.add_to_home), glyph = R.drawable.g_plus) {
                    store.edit { c ->
                        c.withHome { plan ->
                            val (x, y) = Homes.freeSpot(plan)
                            plan.copy(items = plan.items + HomeItem(ItemKind.APP, key, x, y))
                        }
                    }
                    shell.say(entry.label + " ✓")
                }
            }
            if (onHome || config.layout == HomeLayout.NO_DRAWER) PillButton(stringResource(R.string.move), glyph = R.drawable.g_move) { startEditing(shell) }
            config.folders.filter { key in it.apps }.forEach { folder ->
                PillButton(stringResource(R.string.folder_leave, folder.name), glyph = R.drawable.g_x) { store.edit { it.withInFolder(folder.id, key, false) } }
            }
            PillButton(stringResource(R.string.hide), glyph = R.drawable.g_eye_off) {
                store.edit { it.copy(hidden = it.hidden + key) }
                shell.closeSheet()
            }
            PillButton(stringResource(R.string.app_info), glyph = R.drawable.g_info) { app.apps.showInfo(entry) }
            PillButton(stringResource(R.string.uninstall), glyph = R.drawable.g_trash_2) {
                runner.start(Intent(Intent.ACTION_DELETE, Uri.fromParts("package", entry.pkg, null)).putExtra(Intent.EXTRA_USER, entry.user))
            }
        }
    }
}

@Composable
private fun RenameSheet(key: String) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val look = LocalLook.current
    val entry = remember(key) { app.apps.find(key) } ?: return
    var name by remember { mutableStateOf(TextFieldValue(entry.label, TextRange(0, entry.label.length))) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    fun save(text: String) {
        app.store.edit { it.withName(key, text, entry.own) }
        shell.closeSheet()
    }
    Scrolling {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppIcon(entry, badge = false)
            Text(stringResource(R.string.rename_app), style = Type.heading)
        }
        Box(Modifier.padding(vertical = 14.dp).fillMaxWidth().heightIn(min = 50.dp).background(look.card, CircleShape).padding(horizontal = 18.dp), Alignment.CenterStart) {
            if (name.text.isEmpty()) Text(entry.own, style = Type.body, color = look.dim)
            BasicTextField(
                name, { name = it }, Modifier.fillMaxWidth().focusRequester(focus), textStyle = Type.body, singleLine = true, cursorBrush = SolidColor(look.accent),
                keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { save(name.text) },
            )
        }
        Flow {
            PillButton(stringResource(R.string.save), main = true) { save(name.text) }
            if (entry.label != entry.own) PillButton(stringResource(R.string.own_name, entry.own), glyph = R.drawable.g_x) { save("") }
        }
    }
}

private fun startEditing(shell: Shell) {
    shell.home()
    shell.editing = true
}

@Composable
private fun GroupSheet(category: String, runner: Runner) {
    val shell = LocalShell.current
    val config = LocalConfig.current
    val installed by LocalApp.current.apps.apps.collectAsState()
    val name = config.categories.firstOrNull { it.id == category }?.name ?: return
    val apps = remember(installed, config.sorted, config.hidden) { installed.orEmpty().ofTab(category, config) }
    Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 18.dp)) {
        SheetTitle(name) { GlyphButton(R.drawable.g_arrow_up_down, stringResource(R.string.sort)) { shell.show(Sheet.Sort(category)) } }
        AppsGrid(category, apps, Modifier.fillMaxWidth(), padding = PaddingValues(top = 12.dp, bottom = 24.dp)) { shell.sheets.clear(); runner.open(it) }
    }
}

@Composable
private fun SheetTitle(name: String, buttons: @Composable () -> Unit) = Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
    Text(name, Modifier.weight(1f), style = Type.heading)
    buttons()
}

@Composable
private fun FolderSheet(id: String, runner: Runner) {
    val shell = LocalShell.current
    val config = LocalConfig.current
    val installed by LocalApp.current.apps.apps.collectAsState()
    val folder = config.folders.firstOrNull { it.id == id } ?: return
    val apps = remember(installed, folder, config.sorted, config.hidden) { installed.orEmpty().ofTab(folder.tab, config).filter { it.key in folder.apps } }
    Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 18.dp)) {
        SheetTitle(folder.name) { GlyphButton(R.drawable.g_pencil, stringResource(R.string.folder_edit)) { shell.show(Sheet.FolderEdit(id)) } }
        if (apps.isEmpty()) Text(stringResource(R.string.folder_empty), Modifier.padding(bottom = 24.dp), style = Type.small, color = LocalLook.current.dim)
        else AppsGrid(folder.key, apps, Modifier.fillMaxWidth(), padding = PaddingValues(top = 12.dp, bottom = 24.dp)) { shell.sheets.clear(); runner.open(it) }
    }
}

/** Name and contents of a folder. */
@Composable
private fun FolderEditSheet(id: String) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    val installed by app.apps.apps.collectAsState()
    val folder = config.folders.firstOrNull { it.id == id } ?: return
    var name by remember(id) { mutableStateOf(folder.name) }
    // The apps already inside come first, and stay in place while others are ticked.
    val apps = remember(id, installed) { installed.orEmpty().ofTab(folder.tab, config).sortedBy { it.key !in folder.apps } }
    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp)) {
        Head(stringResource(R.string.folder_edit))
        Box(Modifier.size(10.dp))
        Field(name, { text ->
            name = text
            app.store.edit { now -> now.copy(folders = now.folders.map { if (it.id == id) it.copy(name = text) else it }) }
        }, stringResource(R.string.folder_name))
        Box(Modifier.size(12.dp))
        Flow {
            PillButton(stringResource(R.string.done), main = true) { shell.closeSheet() }
            PillButton(stringResource(R.string.folder_undo), glyph = R.drawable.g_x) {
                shell.sheets.removeAll { it == Sheet.Folder(id) || it == Sheet.FolderEdit(id) }
                app.store.edit { it.withoutFolder(id) }
            }
        }
        LazyColumn(Modifier.fillMaxWidth().padding(top = 10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(apps, key = { it.key }) { entry ->
                val inside = entry.key in folder.apps
                Row(
                    Modifier.fillMaxWidth().toggleable(inside, role = Role.Checkbox) { on -> app.store.edit { it.withInFolder(id, entry.key, on) } }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp),
                ) {
                    AppIcon(entry, badge = false)
                    Text(entry.label, Modifier.weight(1f), style = Type.body)
                    Box(Modifier.size(44.dp), Alignment.Center) { if (inside) Glyph(R.drawable.g_check, null, tint = LocalLook.current.accent) }
                }
            }
        }
    }
}

@Composable
private fun SortSheet(tab: String) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    val name = stringResource(R.string.folder)
    Scrolling {
        Head(stringResource(R.string.sort))
        Box(Modifier.size(12.dp))
        Choices(
            listOf(DrawerSort.RECENT to stringResource(R.string.sort_recent), DrawerSort.NAME to stringResource(R.string.sort_name), DrawerSort.CUSTOM to stringResource(R.string.sort_custom)),
            config.drawerSort,
        ) { sort -> app.store.edit { it.copy(drawerSort = sort) } }
        Text(stringResource(R.string.sort_why), Modifier.padding(vertical = 14.dp), style = Type.small, color = LocalLook.current.dim)
        PillButton(stringResource(R.string.folder_new), glyph = R.drawable.g_folder) {
            val id = "f${System.currentTimeMillis()}"
            app.store.edit { it.copy(folders = it.folders + AppFolder(id, name, tab)) }
            shell.closeSheet()
            shell.show(Sheet.FolderEdit(id))
        }
    }
}

@Composable
private fun HiddenSheet(runner: Runner) {
    val app = LocalApp.current
    val config = LocalConfig.current
    val shell = LocalShell.current
    val installed by app.apps.apps.collectAsState()
    val apps = installed.orEmpty().filter { it.key in config.hidden }
    Scrolling {
        Head(stringResource(R.string.hidden_apps), stringResource(if (apps.isEmpty()) R.string.hidden_none else R.string.hidden_why))
        apps.forEach { entry ->
            ListLine(entry.label, null, { shell.sheets.clear(); runner.open(entry) }, { AppIcon(entry) }) {
                PillButton(stringResource(R.string.show)) { app.store.edit { it.copy(hidden = it.hidden - entry.key) } }
            }
        }
    }
}

@Composable
private fun CategoriesSheet() {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    val look = LocalLook.current
    val store = app.store
    val fresh = stringResource(R.string.new_category)
    Scrolling {
        Head(stringResource(R.string.categories), stringResource(R.string.categories_why))
        config.categories.forEachIndexed { i, c ->
            HorizontalDivider(color = look.rule)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).clickable(role = Role.Button) { shell.show(Sheet.Glyphs(c.id)) }, Alignment.Center) {
                    CategoryGlyph(c.glyph, stringResource(R.string.category_icon, c.name))
                }
                // Kept here while typing: the stored name would come back a moment late and move the cursor.
                var name by remember(c.id) { mutableStateOf(c.name) }
                BasicTextField(
                    name,
                    { text ->
                        name = text
                        store.edit { now -> now.copy(categories = now.categories.map { if (it.id == c.id) it.copy(name = text) else it }) }
                    },
                    Modifier.weight(1f).padding(vertical = 14.dp), textStyle = Type.body, singleLine = true, cursorBrush = SolidColor(look.accent),
                )
                fun move(by: Int) = store.edit { it.copy(categories = Homes.moved(it.categories, i, i + by)) }
                GlyphButton(R.drawable.g_chevron_up, stringResource(R.string.move_up, c.name)) { if (i > 0) move(-1) }
                GlyphButton(R.drawable.g_chevron_down, stringResource(R.string.move_down, c.name)) { if (i < config.categories.lastIndex) move(1) }
                GlyphButton(R.drawable.g_trash_2, stringResource(R.string.remove, c.name)) { store.edit { it.withoutCategory(c.id) } }
            }
        }
        HorizontalDivider(Modifier.padding(bottom = 14.dp), color = look.rule)
        Flow {
            PillButton(fresh, glyph = R.drawable.g_plus) { store.edit { it.copy(categories = it.categories + Category("c${System.currentTimeMillis()}", fresh, "folder")) } }
            PillButton(stringResource(R.string.done), main = true) { shell.closeSheet() }
        }
    }
}

@Composable
private fun GlyphsSheet(category: String) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val name = remember(category) { app.store.config.value.categories.firstOrNull { it.id == category }?.name.orEmpty() }
    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp)) {
        Head(stringResource(R.string.category_icon, name))
        Box(Modifier.size(10.dp))
        IconPicker(name, usual = CATEGORY_GLYPHS, onPick = { glyph ->
            app.store.edit { c -> c.copy(categories = c.categories.map { if (it.id == category) it.copy(glyph = glyph) else it }) }
            shell.closeSheet()
        })
    }
}

@Composable
private fun HomeMenu(runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    Scrolling {
        Head(stringResource(R.string.home))
        Box(Modifier.size(12.dp))
        Flow {
            PillButton(stringResource(R.string.move_icons), glyph = R.drawable.g_move) { startEditing(shell) }
            if (config.layout == HomeLayout.FRAME) PillButton(stringResource(R.string.add_widget), glyph = R.drawable.g_plus) { shell.show(Sheet.WidgetList) }
            if (config.layout == HomeLayout.FRAME && config.home.items.none { it.kind == ItemKind.CLOCK }) {
                PillButton(stringResource(R.string.add_clock), glyph = R.drawable.g_clock) {
                    app.store.edit { c -> c.withHome { it.copy(items = it.items + HomeItem(ItemKind.CLOCK, "", .5f, .185f)) } }
                    shell.closeSheet()
                }
            }
            PillButton(stringResource(R.string.change_wallpaper), glyph = R.drawable.g_image) {
                shell.closeSheet()
                runner.start(app.wallpaper.chooser())
            }
            PillButton(stringResource(R.string.settings), glyph = R.drawable.g_settings) {
                shell.openSettings()
            }
        }
        Part(stringResource(R.string.layout))
        LayoutChoices()
        if (config.layout == HomeLayout.GRID || config.layout == HomeLayout.NO_DRAWER) {
            Part(stringResource(R.string.groups_on_home))
            Flow {
                config.categories.forEach { c ->
                    val on = config.home.items.any { it.kind == ItemKind.GROUP && it.ref == c.id }
                    Chip(c.name, on, Role.Checkbox) {
                        app.store.edit { now ->
                            now.withHome { plan ->
                                val item = HomeItem(ItemKind.GROUP, c.id)
                                plan.copy(items = if (on) plan.items.filterNot { it.id == item.id } else listOf(item) + plan.items)
                            }
                        }
                    }
                }
            }
        }
    }
}

val HomeLayout.title: Int
    get() = when (this) {
        HomeLayout.FRAME -> R.string.layout_frame
        HomeLayout.ARC -> R.string.layout_arc
        HomeLayout.FLOWER -> R.string.layout_flower
        HomeLayout.GRID -> R.string.layout_grid
        HomeLayout.MINIMAL -> R.string.layout_minimal
        HomeLayout.NO_DRAWER -> R.string.layout_no_drawer
    }

@Composable
fun LayoutChoices() {
    val app = LocalApp.current
    val shell = LocalShell.current
    Choices(
        HomeLayout.entries.map { it to stringResource(it.title) },
        LocalConfig.current.layout,
    ) { layout ->
        app.store.edit { it.copy(layout = layout) }
        shell.go(1)
    }
}

@Composable
private fun PacksSheet() {
    val app = LocalApp.current
    val shell = LocalShell.current
    val context = LocalContext.current
    val config = LocalConfig.current
    val packs by produceState<List<PackInfo>?>(null) { value = withContext(Dispatchers.IO) { IconPacks.installed(context) } }
    fun choose(pkg: String) {
        val changes = pkg != config.iconPack
        app.store.edit { it.withPack(pkg) }
        shell.closeSheet()
        if (changes && app.apps.apps.value.orEmpty().withOwnIcon(config).isNotEmpty()) shell.show(Sheet.NewPack)
    }
    Scrolling {
        Head(stringResource(R.string.icon_pack), stringResource(R.string.icon_pack_why))
        ListLine(stringResource(R.string.no_pack), stringResource(R.string.no_pack_why), { choose("") }, { Tile { Glyph(R.drawable.g_layout_grid, null) } }) { if (config.iconPack.isEmpty()) Glyph(R.drawable.g_check, stringResource(R.string.chosen)) }
        packs?.forEach { pack ->
            val icon by produceState<ImageBitmap?>(null, pack.pkg) { value = withContext(Dispatchers.IO) { runCatching { context.packageManager.getApplicationIcon(pack.pkg).toBitmap(120, 120).asImageBitmap() }.getOrNull() } }
            ListLine(pack.label, null, { choose(pack.pkg) }, { Box(Modifier.size(42.dp)) { icon?.let { Image(it, null) } } }) { if (config.iconPack == pack.pkg) Glyph(R.drawable.g_check, stringResource(R.string.chosen)) }
        }
        if (packs?.isEmpty() == true) Text(stringResource(R.string.no_pack_installed), Modifier.padding(top = 8.dp), style = Type.small, color = LocalLook.current.dim)
    }
}

/** Icon of one app: automatic, or any drawing of the pack or of the library. */
@Composable
private fun IconSheet(key: String) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    val entry = remember(key) { app.apps.find(key) } ?: return
    val now = config.iconOverrides[key]
    val version by app.icons.version.collectAsState()
    val provisional = remember(version, app.icons.cacheKey(entry, config)) { app.icons.isOutline(entry, config) }
    suspend fun open(pkg: String): PackChoice? = app.icons.pack(pkg)?.let { pack -> app.icons.catalogue(pkg)?.let { PackChoice(pack, it) } }
    val pack by produceState<PackChoice?>(null, config.iconPack, version) { value = config.iconPack.takeIf { it.isNotEmpty() }?.let { open(it) } }
    // Also offered to those who use another pack: only its drawings chosen here are used.
    val sindry by produceState<PackChoice?>(null, config.iconPack, version) { value = if (config.iconPack == SindryPack.PACKAGE) null else open(SindryPack.PACKAGE) }
    fun choose(value: String?) = app.store.edit { it.copy(iconOverrides = if (value == null) it.iconOverrides - key else it.iconOverrides + (key to value)) }
    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp)) {
        Row(Modifier.padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            AppIcon(entry, badge = false)
            Column {
                Text(entry.label, style = Type.heading)
                if (provisional) Text(stringResource(R.string.icon_provisional), style = Type.small, color = LocalLook.current.dim)
            }
        }
        // The name the app gives itself says more about its logo than the one the user chose.
        IconPicker(entry.own, pack, sindry, onPick = { choose(it); shell.closeSheet() }) {
            Choices(
                listOf(null to stringResource(R.string.icon_auto), "white" to stringResource(R.string.icon_white), "gray" to stringResource(R.string.icon_gray), "original" to stringResource(R.string.icon_original)),
                if (now != null && ':' in now) "" else now,
            ) { choose(it) }
        }
    }
}

@Composable
private fun WidgetListSheet(activity: MainActivity) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val context = LocalContext.current
    val packages = context.packageManager
    val groups by produceState<List<Pair<String, List<AppWidgetProviderInfo>>>>(emptyList()) {
        value = withContext(Dispatchers.IO) {
            app.widgets.providers().groupBy { it.provider.packageName }.map { (pkg, list) ->
                val name = runCatching { packages.getApplicationLabel(packages.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
                name to list.sortedBy { it.loadLabel(packages) }
            }.sortedBy { plain(it.first) }
        }
    }
    val density = LocalDensity.current.density
    LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 24.dp)) {
        item { Head(stringResource(R.string.add_widget)) }
        groups.forEach { (name, list) ->
            item(name) { Part(name) }
            items(list, key = { "${it.provider.flattenToString()}${it.profile.hashCode()}" }) { info ->
                val preview by produceState<ImageBitmap?>(null, info) {
                    value = withContext(Dispatchers.IO) { runCatching { (info.loadPreviewImage(context, 0) ?: info.loadIcon(context, 0))?.toBitmap(160, 160)?.asImageBitmap() }.getOrNull() }
                }
                ListLine(
                    info.loadLabel(packages), stringResource(R.string.widget_size, (info.minWidth / density).toInt(), (info.minHeight / density).toInt()),
                    { shell.sheets.clear(); activity.addWidget(info) }, { Box(Modifier.size(56.dp), Alignment.Center) { preview?.let { Image(it, null) } } },
                )
            }
        }
    }
}

/** Everything a gesture can do: launcher actions, groups, apps, and what apps offer inside. */
@Composable
private fun PickActionSheet(sheet: Sheet.PickAction, runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    val look = LocalLook.current
    var query by remember { mutableStateOf("") }
    val installed by app.apps.apps.collectAsState()
    val shortcuts by produceState<List<Triple<String, AppEntry, String>>>(emptyList(), installed) {
        value = withContext(Dispatchers.IO) {
            app.apps.shortcuts(null).mapNotNull { s ->
                val entry = installed?.firstOrNull { it.pkg == s.`package` } ?: return@mapNotNull null
                val label = (s.shortLabel ?: return@mapNotNull null).toString()
                Triple(label, entry, Action.shortcut(s.`package`, s.id, app.apps.serialOf(s.userHandle), label))
            }.sortedBy { it.second.search }
        }
    }
    fun pick(action: String) {
        shell.closeSheet()
        sheet.pick(action)
    }
    val simple = Action.SIMPLE.map { it to runner.label(it) }.matching(query) { plain(it.second) }
    val groups = config.categories.matching(query) { plain(it.name) }
    val apps = installed.orEmpty().matching(query) { it.search }
    val cuts = shortcuts.matching(query) { plain(it.first + " " + it.second.label) }

    @Composable
    fun mark(action: String) {
        if (action == sheet.current) Glyph(R.drawable.g_check, stringResource(R.string.chosen), tint = look.accent)
    }
    Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp)) {
        Head(sheet.title)
        Box(Modifier.size(10.dp))
        Field(query, { query = it }, stringResource(R.string.filter), glyph = R.drawable.g_search)
        LazyColumn(Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
            if (simple.isNotEmpty()) item("h1") { Part(stringResource(R.string.launcher_actions)) }
            items(simple, key = { "a${it.first}" }) { (action, label) -> ListLine(label, null, { pick(action) }, { Tile { Glyph(actionGlyph(action), null) } }) { mark(action) } }
            if (groups.isNotEmpty()) item("h2") { Part(stringResource(R.string.groups)) }
            items(groups, key = { "g${it.id}" }) { c -> ListLine(c.name, null, { pick(Action.category(c.id)) }, { Tile { CategoryGlyph(c.glyph, null) } }) { mark(Action.category(c.id)) } }
            if (cuts.isNotEmpty()) item("h3") { Part(stringResource(R.string.inside_apps)) }
            items(cuts, key = { "s${it.third}" }) { (label, entry, action) -> ListLine(label, entry.label, { pick(action) }, { AppIcon(entry, badge = false) }) { mark(action) } }
            if (!app.apps.canReadShortcuts && query.isEmpty()) item("why") { Text(stringResource(R.string.shortcut_needs_default), Modifier.padding(vertical = 12.dp), style = Type.small, color = look.dim) }
            if (apps.isNotEmpty()) item("h4") { Part(stringResource(R.string.apps)) }
            items(apps, key = { "p${it.key}" }) { entry -> ListLine(entry.label, null, { pick(Action.app(entry.key)) }, { AppIcon(entry, badge = false) }) { mark(Action.app(entry.key)) } }
        }
    }
}

private fun actionGlyph(action: String): Int = when (action) {
    Action.LOCK -> R.drawable.g_lock
    Action.DRAWER -> R.drawable.g_layout_grid
    Action.SEARCH -> R.drawable.g_search
    Action.NEWS -> R.drawable.g_newspaper
    Action.SHADE -> R.drawable.g_bell
    Action.HIDDEN -> R.drawable.g_eye_off
    Action.NEXT_WALLPAPER -> R.drawable.g_gallery_vertical_end
    Action.SETTINGS -> R.drawable.g_settings
    else -> R.drawable.g_x
}

class SetupStep(val title: Int, val why: Int, val done: Boolean, val glyph: Int, val act: () -> Unit)

/** What must be allowed or chosen for everything to work, with its present state. */
@Composable
fun setupSteps(activity: MainActivity, runner: Runner): List<SetupStep> {
    val shell = LocalShell.current
    val returns by activity.returns.collectAsState()
    var asked by remember { mutableStateOf(0) }
    val contacts = rememberLauncherForActivityResult(RequestPermission()) { asked++ }
    val home = remember(returns) { Phone.isDefaultHome(activity) }
    val badges = remember(returns) { BadgeService.isEnabled(activity) }
    val lock = remember(returns) { LockService.isEnabled(activity) }
    val people = remember(returns, asked) { Contacts.allowed(activity) }
    return listOfNotNull(
        SetupStep(R.string.step_home, R.string.step_home_why, home, R.drawable.g_house) { runner.start(Phone.defaultHomeRequest(activity)) },
        SetupStep(R.string.step_pack, R.string.step_pack_why, LocalConfig.current.iconPack.isNotEmpty(), R.drawable.g_palette) { shell.show(Sheet.Packs) },
        if (BuildConfig.SERVICES) SetupStep(R.string.step_badges, R.string.step_badges_why, badges, R.drawable.g_bell) { runner.start(Phone.notificationSettings(activity)) } else null,
        if (LockService.supported) SetupStep(R.string.step_lock, R.string.step_lock_why, lock, R.drawable.g_lock) { runner.start(Phone.accessibilitySettings()) } else null,
        SetupStep(R.string.step_contacts, R.string.step_contacts_why, people, R.drawable.g_contact) { if (people) runner.start(Phone.ownDetails(activity)) else contacts.launch(Manifest.permission.READ_CONTACTS) },
    )
}

@Composable
fun SetupSteps(activity: MainActivity, runner: Runner) {
    val steps = setupSteps(activity, runner)
    steps.forEach { step ->
        ListLine(stringResource(step.title), stringResource(step.why), step.act, { Tile { Glyph(step.glyph, null) } }, lines = Int.MAX_VALUE) {
            if (step.done) Glyph(R.drawable.g_check, stringResource(R.string.step_done), tint = LocalLook.current.accent) else PillButton(stringResource(R.string.step_do), onClick = step.act)
        }
    }
    // Android 13 holds back these two for apps that do not come from a store.
    if (android.os.Build.VERSION.SDK_INT >= 33 && steps.any { !it.done && (it.title == R.string.step_badges || it.title == R.string.step_lock) }) {
        Text(stringResource(R.string.restricted), Modifier.padding(top = 8.dp, bottom = 8.dp), style = Type.small, color = LocalLook.current.dim)
        PillButton(stringResource(R.string.open_own_details), glyph = R.drawable.g_info) { runner.start(Phone.ownDetails(activity)) }
    }
}

@Composable
private fun WelcomeSheet(activity: MainActivity, runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    Scrolling {
        Head(stringResource(R.string.setup), stringResource(R.string.setup_why))
        SetupSteps(activity, runner)
        PillButton(stringResource(R.string.done), Modifier.padding(top = 16.dp), main = true) {
            app.store.edit { it.copy(welcomed = true) }
            shell.closeSheet()
        }
    }
}
