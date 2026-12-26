package io.github.burnout293.launcher.ui

import android.Manifest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.burnout293.launcher.BuildConfig
import io.github.burnout293.launcher.MainActivity
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.Runner
import io.github.burnout293.launcher.data.Action
import io.github.burnout293.launcher.data.BadgeMode
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.Engine
import io.github.burnout293.launcher.data.HomeGesture
import io.github.burnout293.launcher.data.IconShape
import io.github.burnout293.launcher.data.LookStyle
import io.github.burnout293.launcher.data.SearchOptions
import io.github.burnout293.launcher.data.Uncovered
import io.github.burnout293.launcher.icons.IconPacks
import io.github.burnout293.launcher.tiles.QuickTile
import io.github.burnout293.launcher.tiles.Tiles
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val HomeGesture.title: Int
    get() = when (this) {
        HomeGesture.DOUBLE_TAP -> R.string.gesture_double
        HomeGesture.UP -> R.string.gesture_up
        HomeGesture.DOWN -> R.string.gesture_down
        HomeGesture.TWO_UP -> R.string.gesture_two_up
        HomeGesture.TWO_DOWN -> R.string.gesture_two_down
    }

@Composable
fun SettingsPage(activity: MainActivity, runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    val look = LocalLook.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    fun edit(change: (Config) -> Config) = app.store.edit(change)
    fun search(change: (SearchOptions) -> SearchOptions) = edit { it.copy(search = change(it.search)) }

    fun report(ok: Boolean, good: Int, bad: Int) = shell.say(resources.getString(if (ok) good else bad))
    val export = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) scope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openOutputStream(uri)!!.use { it.write(app.store.export().encodeToByteArray()) } }.isSuccess }
            report(ok, R.string.backup_saved, R.string.backup_failed)
        }
    }
    val restore = rememberLauncherForActivityResult(OpenDocument()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull() }
            report(text != null && app.store.restore(text), R.string.backup_restored, R.string.backup_unreadable)
        }
    }
    val callPermission = rememberLauncherForActivityResult(RequestPermission()) { ok -> search { it.copy(directCall = ok) } }
    val packName by produceState("", config.iconPack) {
        value = withContext(Dispatchers.IO) { IconPacks.installed(context).firstOrNull { it.pkg == config.iconPack }?.label.orEmpty() }
    }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(Modifier.fillMaxSize().background(look.sheet).statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphButton(R.drawable.g_arrow_left, stringResource(R.string.back)) { shell.settings = false }
            Text(stringResource(R.string.settings), Modifier.padding(start = 4.dp).semantics { heading() }, style = Type.title)
        }
        val scroll = rememberScrollState()
        // The sections report where they are, so that a tile can lead to one of them.
        val places = remember { mutableStateMapOf<Int, Int>() }
        LaunchedEffect(shell.settingsAt) {
            val wanted = shell.settingsAt ?: return@LaunchedEffect
            scroll.scrollTo(snapshotFlow { places[wanted] }.filterNotNull().first())
            shell.settingsAt = null
        }
        CompositionLocalProvider(LocalPlaces provides places) { Column(Modifier.verticalScroll(scroll).padding(start = 18.dp, end = 18.dp, bottom = bottom + 32.dp)) {
            Section(R.string.setup, null) { SetupSteps(activity, runner) }

            Section(R.string.layout, R.string.layout_why) { LayoutChoices() }

            Section(R.string.look, null) {
                Choices(listOf(LookStyle.GLASS to stringResource(R.string.style_glass), LookStyle.INK to stringResource(R.string.style_ink), LookStyle.WALLPAPER to stringResource(R.string.style_wallpaper)), config.style) { v -> edit { it.copy(style = v) } }
                SwitchLine(stringResource(R.string.immersive), config.immersive) { v -> edit { it.copy(immersive = v) } }
            }

            Section(R.string.home_gestures, R.string.home_gestures_why) {
                HomeGesture.entries.forEach { gesture ->
                    val title = stringResource(gesture.title)
                    ValueLine(title, runner.label(config.gesture(gesture))) {
                        shell.show(Sheet.PickAction(title, config.gesture(gesture)) { action -> edit { it.copy(gestures = it.gestures + (gesture to action)) } })
                    }
                }
                SwitchLine(stringResource(R.string.swipe_marks), config.swipeMarks) { v -> edit { it.copy(swipeMarks = v) } }
            }

            Section(R.string.icons, null) {
                ValueLine(stringResource(R.string.icon_pack), packName.ifEmpty { stringResource(R.string.no_pack) }) { shell.show(Sheet.Packs) }
                Part(stringResource(R.string.uncovered))
                Choices(listOf(Uncovered.WHITE to stringResource(R.string.uncovered_white), Uncovered.GRAY to stringResource(R.string.icon_gray), Uncovered.ORIGINAL to stringResource(R.string.icon_original)), config.uncovered) { v -> edit { it.copy(uncovered = v) } }
                Part(stringResource(R.string.shape))
                Choices(listOf(IconShape.NONE to stringResource(R.string.shape_none), IconShape.ROUND to stringResource(R.string.shape_round), IconShape.SQUIRCLE to stringResource(R.string.shape_squircle), IconShape.DROP to stringResource(R.string.shape_drop)), config.shape) { v -> edit { it.copy(shape = v) } }
                Part(stringResource(R.string.badges))
                Choices(listOf(BadgeMode.DOT to stringResource(R.string.badge_dot), BadgeMode.COUNT to stringResource(R.string.badge_count), BadgeMode.NONE to stringResource(R.string.badge_none)), config.badges) { v -> edit { it.copy(badges = v) } }
            }

            Section(R.string.categories, null) { PillButton(stringResource(R.string.edit_categories), glyph = R.drawable.g_pencil) { shell.show(Sheet.Categories) } }

            Section(R.string.search, null) {
                val s = config.search
                SwitchLine(stringResource(R.string.contacts), s.contacts) { v -> search { it.copy(contacts = v) } }
                if (s.contacts) SwitchLine(stringResource(R.string.direct_call), s.directCall) { v -> if (v) callPermission.launch(Manifest.permission.CALL_PHONE) else search { it.copy(directCall = false) } }
                SwitchLine(stringResource(R.string.search_apps), s.apps) { v -> search { it.copy(apps = v) } }
                SwitchLine(stringResource(R.string.search_calc), s.calculator) { v -> search { it.copy(calculator = v) } }
                SwitchLine(stringResource(R.string.phone_settings), s.system) { v -> search { it.copy(system = v) } }
                SwitchLine(stringResource(R.string.web), s.web) { v -> search { it.copy(web = v) } }
                if (s.web) {
                    Choices(Engine.entries.map { it to it.label }, s.engine) { v -> search { it.copy(engine = v) } }
                    if (s.engine.suggest != null) SwitchLine(stringResource(R.string.suggestions, s.engine.label), s.suggestions) { v -> search { it.copy(suggestions = v) } }
                }
                SwitchLine(stringResource(R.string.open_keyboard), s.openKeyboard) { v -> search { it.copy(openKeyboard = v) } }
            }

            Section(R.string.hidden_apps, null) { PillButton(stringResource(R.string.hidden_open, config.hidden.size), glyph = R.drawable.g_fingerprint) { runner.run(Action.HIDDEN) } }

            Section(R.string.news, R.string.news_why) { SwitchLine(stringResource(R.string.news_page), config.news) { v -> edit { it.copy(news = v) } } }

            Section(R.string.wallpaper, R.string.wallpaper_why) { PillButton(stringResource(R.string.change_wallpaper), glyph = R.drawable.g_image) { runner.start(app.wallpaper.chooser()) } }

            Section(R.string.backup, R.string.backup_why) {
                Flow {
                    PillButton(stringResource(R.string.export), glyph = R.drawable.g_download) { export.launch("sindry-launcher.json") }
                    PillButton(stringResource(R.string.restore), glyph = R.drawable.g_upload) { restore.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
                }
            }

            Section(R.string.tiles, R.string.tiles_why) { TileLines() }

            Section(R.string.about, null) {
                Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), style = Type.body)
                Text(stringResource(R.string.about_private), Modifier.padding(top = 8.dp), style = Type.small, color = look.dim)
                Text(stringResource(R.string.about_parts), Modifier.padding(top = 8.dp), style = Type.small, color = look.dim)
            }
        } }
    }
}

@Composable
private fun Section(title: Int, why: Int?, content: @Composable ColumnScope.() -> Unit) {
    val places = LocalPlaces.current
    Column(Modifier.fillMaxWidth().onPlaced { places[title] = it.positionInParent().y.toInt() }.padding(bottom = 18.dp)) { SectionContent(title, why, content) }
}

@Composable
private fun ColumnScope.SectionContent(title: Int, why: Int?, content: @Composable ColumnScope.() -> Unit) {
    HorizontalDivider(Modifier.padding(bottom = 16.dp), color = LocalLook.current.rule)
    Text(stringResource(title), Modifier.padding(bottom = 8.dp).semantics { heading() }, style = Type.strong.copy(fontSize = Type.heading.fontSize * .88f))
    if (why != null) Text(stringResource(why), Modifier.padding(bottom = 10.dp), style = Type.small, color = LocalLook.current.dim)
    content()
}

private val LocalPlaces = staticCompositionLocalOf<MutableMap<Int, Int>> { mutableMapOf() }

/** The tiles of the quick settings, and how to add them. */
@Composable
private fun TileLines() {
    val context = LocalContext.current
    val look = LocalLook.current
    val added by remember { Tiles.added(context) }.collectAsState()
    // Android stops asking after a few refusals: the way to do it by hand is then the only one.
    var byHand by remember { mutableStateOf(Build.VERSION.SDK_INT < 33) }
    QuickTile.offered.forEach { tile ->
        ListLine(stringResource(tile.label), stringResource(tile.why), null, { Tile { Glyph(tile.icon, null) } }) {
            if (tile.service.name in added.orEmpty()) Text(stringResource(R.string.tile_added), style = Type.small, color = look.dim)
            else if (Build.VERSION.SDK_INT >= 33) PillButton(stringResource(R.string.tile_add)) { Tiles.add(context, tile) { there -> if (!there) byHand = true } }
        }
    }
    if (byHand) Text(stringResource(R.string.tiles_by_hand), Modifier.padding(top = 8.dp), style = Type.small, color = look.dim)
}
