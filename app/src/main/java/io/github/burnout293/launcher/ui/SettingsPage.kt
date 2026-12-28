package io.github.burnout293.launcher.ui

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.lifecycleScope
import io.github.burnout293.launcher.BuildConfig
import io.github.burnout293.launcher.MainActivity
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.Runner
import io.github.burnout293.launcher.data.Action
import io.github.burnout293.launcher.data.BadgeMode
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.Engine
import io.github.burnout293.launcher.data.HomeGesture
import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.data.LookStyle
import io.github.burnout293.launcher.data.SearchOptions
import io.github.burnout293.launcher.data.Uncovered
import io.github.burnout293.launcher.icons.IconPacks
import io.github.burnout293.launcher.icons.SindryPack
import io.github.burnout293.launcher.link.Hub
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

private val HomeLayout.why: Int
    get() = when (this) {
        HomeLayout.FRAME -> R.string.layout_frame_why
        HomeLayout.ARC -> R.string.layout_arc_why
        HomeLayout.FLOWER -> R.string.layout_flower_why
        HomeLayout.GRID -> R.string.layout_grid_why
        HomeLayout.MINIMAL -> R.string.layout_minimal_why
        HomeLayout.NO_DRAWER -> R.string.layout_no_drawer_why
    }

private val LookStyle.title: Int
    get() = when (this) {
        LookStyle.GLASS -> R.string.style_glass
        LookStyle.INK -> R.string.style_ink
        LookStyle.WALLPAPER -> R.string.style_wallpaper
    }

private val LookStyle.why: Int
    get() = when (this) {
        LookStyle.GLASS -> R.string.style_glass_why
        LookStyle.INK -> R.string.style_ink_why
        LookStyle.WALLPAPER -> R.string.style_wallpaper_why
    }

private val BadgeMode.title: Int
    get() = when (this) {
        BadgeMode.DOT -> R.string.badge_dot
        BadgeMode.COUNT -> R.string.badge_count
        BadgeMode.NONE -> R.string.badge_none
    }

private data class Place(val topic: Topic?, val searching: Boolean)

/** The settings: a list of topics, a page for each, and a search over all of them. */
@Composable
fun SettingsPage(activity: MainActivity, runner: Runner) {
    val shell = LocalShell.current
    // Kept while a page is open: back returns to the same spot of the list.
    val list = rememberScrollState()
    // The user may come back from Core.
    val returns by activity.returns.collectAsState()
    val app = LocalApp.current
    LaunchedEffect(returns) {
        app.askLook()
        app.updates.askRelay()
    }
    Box(Modifier.fillMaxSize().background(LocalLook.current.sheet).statusBarsPadding()) {
        AnimatedContent(
            Place(shell.topic, shell.searching),
            transitionSpec = { (fadeIn(tween(180)) + slideInHorizontally(tween(180)) { if (targetState.topic != null || targetState.searching) it / 16 else 0 }) togetherWith fadeOut(tween(90)) },
            label = "settings",
        ) { place ->
            when {
                place.searching -> SettingsSearch()
                place.topic != null -> TopicPage(place.topic, activity, runner)
                else -> TopicList(list, activity, runner)
            }
        }
    }
}

@Composable
private fun Page(title: Int, scroll: ScrollState, onBack: () -> Unit, onSearch: (() -> Unit)? = null, above: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
        GlyphButton(R.drawable.g_arrow_left, stringResource(R.string.back), onClick = onBack)
        Text(
            stringResource(title), Modifier.weight(1f).padding(start = 4.dp).semantics { heading() }, style = Type.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
            autoSize = TextAutoSize.StepBased(14.sp, Type.title.fontSize, 1.sp),
        )
        if (onSearch != null) GlyphButton(R.drawable.g_search, stringResource(R.string.search_setting), onClick = onSearch)
    }
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    // It stays in sight while the page scrolls, where there is room for both.
    val pinned = above != null && LocalWindowInfo.current.containerSize.height > with(LocalDensity.current) { 560.dp.toPx() }
    if (pinned) Box(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 10.dp)) { above() }
    Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(start = 18.dp, end = 18.dp, bottom = bottom + 32.dp)) {
        if (above != null && !pinned) above()
        content()
    }
}

@Composable
private fun TopicList(scroll: ScrollState, activity: MainActivity, runner: Runner) {
    val shell = LocalShell.current
    val rule = LocalLook.current.rule
    Page(R.string.settings, scroll, onBack = { shell.settings = false }) {
        SearchButton(stringResource(R.string.search_setting)) { shell.searching = true }
        Topic.entries.forEachIndexed { i, topic ->
            val first = topic.common && !Topic.entries[i - 1].common
            if (first) Text(stringResource(R.string.the_app), Modifier.padding(top = 26.dp, bottom = 4.dp).semantics { heading() }, style = Type.small, color = LocalLook.current.dim)
            else if (i > 0) HorizontalDivider(color = rule)
            else Box(Modifier.size(8.dp))
            TopicLine(topic.glyph, stringResource(topic.title), state(topic, activity, runner)) { shell.show(topic) }
        }
    }
}

/** In French, nothing is singular: "0 application". Android counts as in the language of the phone, which may be another one. */
@Composable
internal fun counted(id: Int, count: Int, vararg more: Any) = pluralStringResource(id, count.coerceAtLeast(1), count, *more)

/** What is chosen in [topic] now, in a few words. */
@Composable
private fun state(topic: Topic, activity: MainActivity, runner: Runner): String {
    val config = LocalConfig.current
    return when (topic) {
        Topic.SETUP -> setupSteps(activity, runner).let { steps -> counted(R.plurals.steps_done, steps.count { it.done }, steps.size) }
        Topic.HOME -> stringResource(R.string.state_layout, stringResource(config.layout.title))
        Topic.GESTURES -> stringResource(R.string.state_gesture, runner.label(config.gesture(HomeGesture.DOUBLE_TAP)).replaceFirstChar { it.lowercase() })
        Topic.ICONS -> {
            val pack = packName().ifEmpty { stringResource(R.string.no_pack) }
            if (BuildConfig.SERVICES) stringResource(R.string.state_icons, pack, stringResource(config.badges.title).lowercase()) else pack
        }
        Topic.APPS -> counted(R.plurals.count_categories, config.categories.size) + ", " + counted(R.plurals.count_hidden, config.hidden.size)
        Topic.SEARCH -> config.search.run { listOf(contacts, apps, calculator, system, web) }.let { all -> counted(R.plurals.count_sources, all.count { it }, all.size) }
        Topic.NEWS -> stringResource(if (config.news) R.string.state_news else R.string.state_no_news)
        Topic.LOOK -> if (byCore().look) stringResource(R.string.state_core) else stringResource(config.style.title)
        Topic.UPDATES -> {
            val updates by LocalApp.current.updates.state.collectAsState()
            if (updates.relayed) stringResource(R.string.state_updates_core, BuildConfig.VERSION_NAME)
            else updates.found?.let { stringResource(R.string.state_update, it.version) } ?: stringResource(R.string.state_updates, updates.mode.label, BuildConfig.VERSION_NAME)
        }
        Topic.BACKUP -> stringResource(R.string.state_backup)
        Topic.ABOUT -> stringResource(R.string.app_name) + " " + BuildConfig.VERSION_NAME
    }
}

@Composable
private fun byCore(): ByCore {
    val app = LocalApp.current
    val updates by app.updates.state.collectAsState()
    val shared by app.shared.collectAsState()
    return ByCore(updates.relayed, shared != null)
}

@Composable
private fun packName(): String {
    val context = LocalContext.current
    val pack = LocalConfig.current.iconPack
    val name by produceState("", pack) { value = withContext(Dispatchers.IO) { IconPacks.installed(context).firstOrNull { it.pkg == pack }?.label.orEmpty() } }
    return name
}

@Composable
private fun SettingsSearch() {
    val shell = LocalShell.current
    val look = LocalLook.current
    val config = LocalConfig.current
    val resources = LocalResources.current
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(Modifier.fillMaxSize().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 18.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            GlyphButton(R.drawable.g_arrow_left, stringResource(R.string.back)) { shell.searching = false }
            Field(
                query, { query = it }, stringResource(R.string.search_setting), Modifier.focusRequester(focus), R.drawable.g_search, KeyboardOptions(imeAction = ImeAction.Search),
            ) { if (query.isNotEmpty()) GlyphButton(R.drawable.g_x, stringResource(R.string.erase)) { query = "" } }
        }
        val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 18.dp, end = 18.dp, bottom = bottom + 24.dp)) {
            val core = byCore()
            val found = remember(query, config, resources, core) { findSettings(query, resources, config, core) }
            if (query.isBlank()) Topic.entries.forEachIndexed { i, topic ->
                if (i > 0) HorizontalDivider(color = look.rule)
                TopicLine(topic.glyph, stringResource(topic.title), stringResource(R.string.whole_page)) { shell.show(topic) }
            }
            else if (found.isEmpty()) Hint(stringResource(R.string.no_setting))
            found.forEachIndexed { i, one ->
                val page = stringResource(one.topic.title)
                val part = stringResource(one.part.title)
                if (i > 0) HorizontalDivider(color = look.rule)
                val whole = one.text == page
                TopicLine(one.topic.glyph, one.text, if (whole) stringResource(R.string.whole_page) else if (part != page && part != one.text) "$page, $part" else page) {
                    shell.show(one.topic, one.part.takeIf { !whole })
                }
            }
        }
    }
}

@Composable
private fun TopicPage(topic: Topic, activity: MainActivity, runner: Runner) {
    val shell = LocalShell.current
    val accent = LocalLook.current.accent
    val scroll = rememberScrollState()
    val shine = remember { Animatable(0f) }
    var shining by remember { mutableStateOf<Part?>(null) }
    var top by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        shining = shell.goal ?: return@LaunchedEffect
        shell.goal = null
        // On a slow phone, the page is not laid out yet.
        scroll.scrollTo(snapshotFlow { top }.filterNotNull().first())
        shine.snapTo(.2f)
        shine.animateTo(0f, tween(700, delayMillis = 900))
    }
    Page(topic.title, scroll, onBack = { shell.show(null) }, onSearch = { shell.searching = true }, above = if (topic == Topic.ICONS) {{ IconsPreview() }} else null) {
        topic.parts(LocalConfig.current, byCore()).forEachIndexed { i, part ->
            val here = part == shining
            Section(
                part.title.takeIf { it != topic.title }, part.why, first = i == 0,
                modifier = if (here) Modifier.onPlaced { top = it.positionInParent().y.toInt() }.drawBehind { drawRect(accent.copy(alpha = shine.value)) } else Modifier,
            ) { PartContent(part, activity, runner) }
        }
    }
}

/** A part of a page. [title] is null when it would only repeat the name of the page. */
@Composable
internal fun Section(title: Int?, why: Int?, modifier: Modifier = Modifier, first: Boolean = false, content: @Composable ColumnScope.() -> Unit) = Column(modifier.fillMaxWidth().padding(bottom = 18.dp)) {
    if (!first) HorizontalDivider(Modifier.padding(bottom = 16.dp), color = LocalLook.current.rule) else Box(Modifier.size(6.dp))
    if (title != null) Text(stringResource(title), Modifier.padding(bottom = 8.dp).semantics { heading() }, style = Type.strong.copy(fontSize = Type.heading.fontSize * .88f))
    if (why != null) Text(stringResource(why), Modifier.padding(bottom = 10.dp), style = Type.small, color = LocalLook.current.dim)
    content()
}

@Composable
private fun PartContent(part: Part, activity: MainActivity, runner: Runner) {
    val app = LocalApp.current
    val shell = LocalShell.current
    val config = LocalConfig.current
    fun edit(change: (Config) -> Config) = app.store.edit(change)
    fun search(change: (SearchOptions) -> SearchOptions) = edit { it.copy(search = change(it.search)) }

    when (part) {
        Part.STEPS -> SetupSteps(activity, runner)

        Part.NOW -> {
            for ((gesture, glyph) in listOf(HomeGesture.UP to R.drawable.g_chevron_up, HomeGesture.DOWN to R.drawable.g_chevron_down, HomeGesture.DOUBLE_TAP to R.drawable.g_fingerprint)) {
                val title = stringResource(gesture.title)
                ActionLine(glyph, title, runner.label(config.gesture(gesture))) { shell.show(pick(title, gesture, config, ::edit)) }
            }
        }

        Part.MOVE -> Facts(listOf(stringResource(R.string.move_drag), stringResource(R.string.move_bin), stringResource(R.string.move_menu)))

        Part.LAYOUT -> {
            val usual = usualApps()
            PreviewChoices(HomeLayout.entries.map { Option(it, stringResource(it.title), stringResource(it.why)) { LayoutPreview(it, usual) } }, config.layout) { layout ->
                edit { it.copy(layout = layout) }
                shell.go(1)
            }
            Hint(stringResource(R.string.layout_menu))
        }

        Part.WALLPAPER -> PillButton(stringResource(R.string.change_wallpaper), glyph = R.drawable.g_image) { runner.start(app.wallpaper.chooser()) }

        Part.GESTURES -> {
            HomeGesture.entries.forEach { gesture ->
                val title = stringResource(gesture.title)
                ValueLine(title, runner.label(config.gesture(gesture))) { shell.show(pick(title, gesture, config, ::edit)) }
            }
            if (!BuildConfig.SERVICES && HomeGesture.entries.any { config.gesture(it) == Action.LOCK }) Hint(stringResource(R.string.lock_absent) + ".")
            SwitchLine(stringResource(R.string.swipe_marks), config.swipeMarks) { v -> edit { it.copy(swipeMarks = v) } }
        }

        Part.ATELIER -> PillButton(stringResource(R.string.atelier_open), glyph = R.drawable.g_external_link) {
            activity.packageManager.getLaunchIntentForPackage(SindryPack.PACKAGE)?.let { runner.start(it.putExtra("page", "atelier")) }
        }

        Part.STYLES -> StylesPart()
        Part.SIZE -> SizePart()
        Part.INK -> InkPart()
        Part.COLORED -> ColoredPart()
        Part.EFFECTS -> EffectsPart()
        Part.MOTION -> MotionPart()

        Part.PACK -> {
            ActionLine(R.drawable.g_palette, packName().ifEmpty { stringResource(R.string.no_pack) }, stringResource(R.string.change_pack)) { shell.show(Sheet.Packs) }
            SindryPackOffer(activity, runner)
        }

        Part.HAND -> HandIconsPart()

        Part.UNCOVERED -> Choices(
            listOf(Uncovered.WHITE to stringResource(R.string.uncovered_white), Uncovered.GRAY to stringResource(R.string.icon_gray), Uncovered.ORIGINAL to stringResource(R.string.icon_original)), config.uncovered,
        ) { v -> edit { it.copy(uncovered = v) } }

        Part.SHAPE -> ShapePart()

        Part.BADGES -> Choices(BadgeMode.entries.map { it to stringResource(it.title) }, config.badges) { v -> edit { it.copy(badges = v) } }

        Part.CATEGORIES -> {
            if (config.categories.isNotEmpty()) Text(config.categories.joinToString(", ") { it.name }, Modifier.padding(bottom = 12.dp), style = Type.body)
            PillButton(stringResource(R.string.edit_categories), glyph = R.drawable.g_pencil) { shell.show(Sheet.Categories) }
        }

        Part.HIDDEN -> PillButton(stringResource(R.string.hidden_open, config.hidden.size), glyph = R.drawable.g_fingerprint) { runner.run(Action.HIDDEN) }

        Part.SOURCES -> {
            val s = config.search
            val calls = rememberLauncherForActivityResult(RequestPermission()) { ok -> search { it.copy(directCall = ok) } }
            SwitchLine(stringResource(R.string.contacts), s.contacts) { v -> search { it.copy(contacts = v) } }
            if (s.contacts) SwitchLine(stringResource(R.string.direct_call), s.directCall) { v -> if (v) calls.launch(Manifest.permission.CALL_PHONE) else search { it.copy(directCall = false) } }
            SwitchLine(stringResource(R.string.search_apps), s.apps) { v -> search { it.copy(apps = v) } }
            SwitchLine(stringResource(R.string.search_calc), s.calculator) { v -> search { it.copy(calculator = v) } }
            SwitchLine(stringResource(R.string.phone_settings), s.system) { v -> search { it.copy(system = v) } }
            SwitchLine(stringResource(R.string.web), s.web) { v -> search { it.copy(web = v) } }
        }

        Part.WEB -> {
            val s = config.search
            Choices(Engine.entries.map { it to it.label }, s.engine) { v -> search { it.copy(engine = v) } }
            Box(Modifier.size(6.dp))
            if (s.engine.suggest != null) SwitchLine(stringResource(R.string.suggestions, s.engine.label), s.suggestions) { v -> search { it.copy(suggestions = v) } }
        }

        Part.KEYBOARD -> SwitchLine(stringResource(R.string.open_keyboard), config.search.openKeyboard) { v -> search { it.copy(openKeyboard = v) } }

        Part.NEWS -> {
            val usual = usualApps()
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp, horizontal = 14.dp).clearAndSetSemantics {}, Arrangement.spacedBy(14.dp)) {
                val edge = Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, LocalLook.current.rule, RoundedCornerShape(12.dp))
                Beside(R.string.news, Modifier.weight(1f).alpha(if (config.news) 1f else .35f)) { NewsPreview(edge) }
                Beside(R.string.home, Modifier.weight(1f)) { Box(edge) { LayoutPreview(config.layout, usual) } }
            }
            Hint(stringResource(if (config.news) R.string.news_swipe else R.string.news_no_swipe))
            SwitchLine(stringResource(R.string.news_page), config.news) { v -> edit { it.copy(news = v) } }
        }

        Part.LOOK -> {
            val wallpaper by app.wallpaper.accent.collectAsState()
            val blurred by activity.canBlur.collectAsState()
            PreviewChoices(LookStyle.entries.map { Option(it, stringResource(it.title), stringResource(it.why)) { LookPreview(Look.of(it, wallpaper, blurred)) } }, config.style) { v -> edit { it.copy(style = v) } }
            Immersive()
        }

        Part.LOOK_CORE -> {
            OpenCore(runner)
            Immersive()
        }

        Part.UPDATE_CORE -> {
            OpenCore(runner)
            Text(stringResource(R.string.updates_current, BuildConfig.VERSION_NAME), Modifier.padding(top = 10.dp), style = Type.body)
        }

        Part.UPDATE_MODE -> UpdateModeChoice(activity, runner)
        Part.UPDATE_FOUND -> UpdateFound(activity, runner)
        Part.UPDATE_NEWS -> Facts(BuildConfig.NEWS.split('\n'))

        Part.BACKUP -> BackupButtons(activity)
        Part.BACKUP_FILE -> Facts(BACKED_UP.map { stringResource(it) }, NOT_BACKED_UP.map { stringResource(it) })

        Part.ABOUT -> {
            val icon = remember { runCatching { activity.packageManager.getApplicationIcon(activity.packageName).toBitmap(192, 192).asImageBitmap() }.getOrNull() }
            Row(Modifier.padding(bottom = 10.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                if (icon != null) Image(icon, null, Modifier.size(64.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.app_name), style = Type.heading)
                    Text(stringResource(R.string.version, BuildConfig.VERSION_NAME), style = Type.body, color = LocalLook.current.dim)
                }
            }
            if (!BuildConfig.SERVICES) Hint(stringResource(R.string.about_light))
            Hint(stringResource(R.string.about_private))
            ActionLine(R.drawable.g_globe, stringResource(R.string.github), stringResource(R.string.github_why)) { runner.openLink(GITHUB) }
        }

        Part.LICENCES -> Text(stringResource(R.string.about_parts), style = Type.small, color = LocalLook.current.dim)
    }
}

private const val GITHUB = "https://github.com/burnout293/sindry-launcher"

private fun pick(title: String, gesture: HomeGesture, config: Config, edit: ((Config) -> Config) -> Unit) =
    Sheet.PickAction(title, config.gesture(gesture)) { action -> edit { it.copy(gestures = it.gestures + (gesture to action)) } }

@Composable
private fun Immersive() {
    val store = LocalApp.current.store
    SwitchLine(stringResource(R.string.immersive), LocalConfig.current.immersive) { v -> store.edit { it.copy(immersive = v) } }
    Hint(stringResource(R.string.immersive_why))
}

/** One quiet line, only while Sindry Icon Pack is not there. */
@Composable
private fun SindryPackOffer(activity: MainActivity, runner: Runner) {
    val returns by activity.returns.collectAsState()
    val packages = activity.packageManager
    val absent = remember(returns) { runCatching { packages.getApplicationInfo(SindryPack.PACKAGE, 0) }.isFailure }
    val core = remember(returns) { packages.getLaunchIntentForPackage(Hub.CORE) }
    if (absent) ActionLine(R.drawable.g_download, stringResource(R.string.sindry_pack), stringResource(if (core != null) R.string.sindry_pack_core else R.string.sindry_pack_github)) {
        if (core != null) runner.start(core) else runner.openLink(SindryPack.GITHUB)
    }
}

@Composable
private fun OpenCore(runner: Runner) {
    val packages = LocalContext.current.packageManager
    PillButton(stringResource(R.string.open_core), Modifier.padding(bottom = 6.dp), R.drawable.g_external_link) { packages.getLaunchIntentForPackage(Hub.CORE)?.let(runner::start) }
}

@Composable
private fun Beside(name: Int, modifier: Modifier, preview: @Composable () -> Unit) = Column(modifier, Arrangement.spacedBy(8.dp), Alignment.CenterHorizontally) {
    preview()
    Text(stringResource(name), style = Type.small, textAlign = TextAlign.Center)
}

@Composable
private fun BackupButtons(activity: MainActivity) {
    val store = LocalApp.current.store
    val shell = LocalShell.current
    val resources = LocalResources.current
    fun report(ok: Boolean, good: Int, bad: Int) = shell.say(resources.getString(if (ok) good else bad))
    // In the scope of the activity: leaving the page must not stop the writing.
    val export = rememberLauncherForActivityResult(CreateDocument("application/json")) { uri: Uri? ->
        if (uri != null) activity.lifecycleScope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { activity.contentResolver.openOutputStream(uri)!!.use { it.write(store.export().encodeToByteArray()) } }.isSuccess }
            report(ok, R.string.backup_saved, R.string.backup_failed)
        }
    }
    val restore = rememberLauncherForActivityResult(OpenDocument()) { uri: Uri? ->
        if (uri != null) activity.lifecycleScope.launch {
            val text = withContext(Dispatchers.IO) { runCatching { activity.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull() }
            report(text != null && store.restore(text), R.string.backup_restored, R.string.backup_unreadable)
        }
    }
    Flow {
        PillButton(stringResource(R.string.export), glyph = R.drawable.g_download) { export.launch("sindry-launcher.json") }
        PillButton(stringResource(R.string.restore), glyph = R.drawable.g_upload) { restore.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }
    }
}
