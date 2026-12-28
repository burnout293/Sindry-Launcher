package io.github.burnout293.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.data.Direction
import io.github.burnout293.launcher.data.IconStyle
import io.github.burnout293.launcher.news.Article
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Panels that rise from the bottom of the screen; they stack. */
sealed interface Sheet {
    data class App(val key: String) : Sheet
    data class Rename(val app: String) : Sheet
    data class Group(val category: String) : Sheet
    data object NewsThemes : Sheet
    data class NewsArticle(val article: Article) : Sheet
    data class NewsTags(val article: Article, val more: Boolean) : Sheet
    data class Folder(val id: String) : Sheet
    data class FolderEdit(val id: String) : Sheet
    data class Sort(val tab: String) : Sheet
    data object Categories : Sheet
    data class Glyphs(val category: String) : Sheet
    data object Hidden : Sheet
    data object HomeMenu : Sheet
    data object Packs : Sheet
    data object HandIcons : Sheet
    data object NewPack : Sheet
    data class Icon(val app: String) : Sheet
    /** The name of the style [id], or of the one in use if there is none. */
    data class StyleName(val id: String?) : Sheet
    data class Paint(val second: Boolean) : Sheet
    data object WidgetList : Sheet
    data object Welcome : Sheet
    data class PickAction(val title: String, val current: String, val pick: (String) -> Unit) : Sheet
}

/** Where one is in the launcher. Pages from left to right: 0 the news, 1..n the home pages, n+1 the search. */
@Stable
class Shell(private val scope: CoroutineScope, private val readingTime: (millis: Int, buttons: Boolean) -> Int) {
    val x = Animatable(1f)
    val drawer = Animatable(0f)
    var homePages by mutableIntStateOf(1)
    var hasNews by mutableStateOf(true)
    var settings by mutableStateOf(false)
    /** The page of the settings that is open; null for the list. */
    var topic by mutableStateOf<Topic?>(null)
        private set
    /** The part of [topic] to show first. */
    var goal by mutableStateOf<Part?>(null)
    /** Looking for a setting, over the list or a page. */
    var searching by mutableStateOf(false)
    /** A style that a finger is trying, not kept yet. */
    var trying by mutableStateOf<IconStyle?>(null)
    var editing by mutableStateOf(false)
    val sheets = mutableStateListOf<Sheet>()
    var radial by mutableStateOf<Radial?>(null)
    var message by mutableStateOf<Message?>(null)
        private set
    private var messageJob: Job? = null

    /** [act] is what its button does: takes back what was just done, unless [label] says otherwise. */
    data class Message(val text: String, val act: (() -> Unit)?, val label: Int = R.string.undo)

    data class Radial(val app: String, val x: Float, val y: Float, val direction: Direction?)

    /** The home is there and nothing is over it: what moves on it may move. */
    val homeAlone: Boolean get() = x.value >= 1f && x.value <= homePages && drawer.value == 0f && !settings && sheets.isEmpty()

    val searchPage: Int get() = homePages + 1
    private val firstPage: Int get() = if (hasNews) 0 else 1

    /** How far from the home pages, from 0 to 1: this is what blurs the wallpaper. */
    val away: Float get() = max(max(1f - x.value, x.value - homePages).coerceIn(0f, 1f), drawer.value)

    private val settle = spring<Float>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f)

    fun go(page: Int) {
        heldX = Float.NaN
        scope.launch { x.animateTo(page.coerceIn(firstPage, searchPage).toFloat(), settle) }
    }

    // Where the finger has brought the pages and the drawer. The animations follow a moment later:
    // deciding from them would forget the last moves, and all of them on a quick swipe.
    private var heldX = Float.NaN
    private var heldDrawer = Float.NaN

    fun dragPages(pages: Float) {
        val from = if (heldX.isNaN()) x.value else heldX
        val next = from - pages
        // Past the last page, the finger drags a quarter as much.
        heldX = if (next < firstPage || next > searchPage) from - pages / 4 else next
        scope.launch { x.snapTo(if (heldX.isNaN()) return@launch else heldX) }
    }

    /** [velocity] in pages per second. */
    fun endPages(velocity: Float) {
        val now = if (heldX.isNaN()) x.value else heldX
        heldX = Float.NaN
        val target = when {
            abs(velocity) > 1.1f -> if (velocity > 0) kotlin.math.floor(now) else kotlin.math.ceil(now)
            else -> now.roundToInt().toFloat()
        }
        scope.launch { x.animateTo(target.coerceIn(firstPage.toFloat(), searchPage.toFloat()), settle, initialVelocity = -velocity) }
    }

    val drawerWhole: Boolean get() = (if (heldDrawer.isNaN()) drawer.value else heldDrawer) >= 1f

    fun openDrawer(open: Boolean) {
        heldDrawer = Float.NaN
        scope.launch { drawer.animateTo(if (open) 1f else 0f, settle) }
    }

    fun dragDrawer(part: Float) {
        heldDrawer = ((if (heldDrawer.isNaN()) drawer.value else heldDrawer) + part).coerceIn(0f, 1f)
        scope.launch { drawer.snapTo(if (heldDrawer.isNaN()) return@launch else heldDrawer) }
    }

    /** [velocity] in screens per second, positive when opening. */
    fun endDrawer(velocity: Float) {
        val now = if (heldDrawer.isNaN()) drawer.value else heldDrawer
        heldDrawer = Float.NaN
        openDrawer(if (abs(velocity) > .8f) velocity > 0 else now > .4f)
    }

    fun show(sheet: Sheet) {
        sheets.add(sheet)
    }

    fun closeSheet() {
        sheets.removeLastOrNull()
    }

    /** A short message; its button puts back what was just changed, unless [label] says otherwise. */
    fun say(text: String, label: Int = R.string.undo, act: (() -> Unit)? = null) {
        messageJob?.cancel()
        message = Message(text, act, label)
        messageJob = scope.launch {
            delay(readingTime(if (act != null) 8_000 else 2_400, act != null).toLong())
            message = null
        }
    }

    fun hush() {
        messageJob?.cancel()
        message = null
    }

    /** The home button: back to the first home page, whatever is open. */
    fun home() {
        sheets.clear()
        settings = false
        editing = false
        openDrawer(false)
        go(1)
    }

    /** The settings, at their list or straight at a page. */
    fun openSettings(at: Topic? = null) {
        sheets.clear()
        show(at)
        settings = true
    }

    /** Another page of the settings, at one of its parts if [part] is given. */
    fun show(at: Topic?, part: Part? = null) {
        searching = false
        topic = at
        goal = part
    }

    fun openUpdates() {
        home()
        openSettings(Topic.UPDATES)
    }

    /** The back button. */
    fun back() {
        when {
            sheets.isNotEmpty() -> closeSheet()
            settings -> when {
                searching -> searching = false
                topic != null -> show(null)
                else -> settings = false
            }
            editing -> editing = false
            drawer.targetValue > 0f -> openDrawer(false)
            else -> go(1)
        }
    }
}
