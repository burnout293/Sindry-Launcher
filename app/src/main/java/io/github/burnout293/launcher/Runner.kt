package io.github.burnout293.launcher

import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Bundle
import android.os.IBinder
import android.provider.AlarmClock
import androidx.lifecycle.lifecycleScope
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.data.Action
import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.news.NewsOptions
import io.github.burnout293.launcher.news.NewsRepository
import io.github.burnout293.launcher.system.LockService
import io.github.burnout293.launcher.system.Phone
import io.github.burnout293.launcher.tiles.Place
import io.github.burnout293.launcher.ui.Sheet
import io.github.burnout293.launcher.ui.Shell
import kotlinx.coroutines.launch

/** Carries out what the user asked for, wherever the request comes from. */
class Runner(private val activity: MainActivity, private val app: LauncherApp, private val shell: Shell) {
    /** Identifies our window to the wallpaper. */
    val window: IBinder? get() = activity.window.decorView.windowToken

    /** Grows each time the launcher comes back to the screen. */
    val returns get() = activity.returns

    private fun text(id: Int, vararg values: Any) = activity.getString(id, *values)

    fun open(entry: AppEntry, bounds: Rect? = null) {
        if (app.apps.open(entry, activity.window.decorView, bounds)) app.store.opened(entry.key) else shell.say(text(R.string.app_gone, entry.label))
    }

    fun openKey(key: String, bounds: Rect? = null) {
        app.apps.find(key)?.let { open(it, bounds) }
    }

    fun start(intent: Intent) {
        if (!Phone.start(activity, intent)) shell.say(text(R.string.nothing_opens))
    }

    fun openLink(address: String) = start(Intent(Intent.ACTION_VIEW, Uri.parse(address)))

    fun openNews() {
        val intent = activity.packageManager.getLaunchIntentForPackage(NewsRepository.SINDRY_NEWS) ?: return shell.say(text(R.string.nothing_opens))
        shell.sheets.clear()
        start(intent)
    }

    /** Asks Sindry News for a change, then says it is [done], with a way back when there is one. */
    fun askNews(method: String, arg: String?, extras: Bundle? = null, done: String? = null, onFail: () -> Unit = {}) {
        activity.lifecycleScope.launch {
            val answer = app.news.ask(method, arg, extras)
            val undo: (() -> Unit)? = if (app.news.options.value?.contains(NewsOptions.UNDO) == true) ({ askNews(NewsOptions.UNDO, null) }) else null
            when {
                !answer.ok -> {
                    onFail()
                    shell.say(answer.message ?: text(R.string.news_silent))
                }
                done != null -> shell.say(done, undo)
            }
        }
    }

    /** Where a tile leads. */
    fun go(place: Place) {
        val drawer = app.store.config.value.layout != HomeLayout.NO_DRAWER
        when (place) {
            Place.SEARCH -> shell.search(people = false)
            Place.PEOPLE -> shell.search(people = true)
            Place.APPS -> {
                shell.home()
                if (drawer) shell.openDrawer(true)
            }
            Place.SORT -> if (drawer) {
                shell.home()
                shell.openDrawer(true)
                shell.show(Sheet.Sort(""))
            } else shell.openSettings(R.string.layout)
            Place.SEARCH_SETTINGS -> shell.openSettings(R.string.search)
            Place.LAYOUT_SETTINGS -> shell.openSettings(R.string.layout)
            Place.SETUP -> shell.openSettings(R.string.setup)
        }
    }

    fun openClock() = start(Intent(AlarmClock.ACTION_SHOW_ALARMS))

    fun run(action: String, bounds: Rect? = null) {
        Action.appOf(action)?.let { key ->
            val entry = app.apps.find(key)
            return if (entry != null) open(entry, bounds) else shell.say(text(R.string.app_missing))
        }
        Action.categoryOf(action)?.let { return shell.show(Sheet.Group(it)) }
        Action.shortcutOf(action)?.let { shortcut ->
            if (!app.apps.openShortcut(shortcut.pkg, shortcut.id, shortcut.user)) {
                shell.say(text(if (app.apps.canReadShortcuts) R.string.shortcut_gone else R.string.shortcut_needs_default))
            }
            return
        }
        when (action) {
            Action.LOCK -> lock()
            Action.DRAWER -> if (app.store.config.value.layout == HomeLayout.NO_DRAWER) shell.say(text(R.string.no_drawer)) else shell.openDrawer(true)
            Action.SEARCH -> {
                shell.openDrawer(false)
                shell.go(shell.searchPage)
            }
            Action.NEWS -> if (shell.hasNews) shell.go(0) else shell.say(text(R.string.news_off))
            Action.SHADE -> if (!Phone.openShade(activity)) shell.say(text(R.string.shade_failed))
            Action.HIDDEN -> activity.unlock(text(R.string.hidden_apps)) { shell.show(Sheet.Hidden) }
            Action.NEXT_WALLPAPER -> if (!app.wallpaper.next(window)) shell.say(text(R.string.next_needs_wallpapers))
            Action.SETTINGS -> shell.settings = true
        }
    }

    private fun lock() {
        when {
            !BuildConfig.SERVICES -> shell.say(text(R.string.lock_absent))
            !LockService.supported -> shell.say(text(R.string.lock_unsupported))
            LockService.lock() -> Unit
            else -> {
                shell.say(text(R.string.lock_first))
                shell.show(Sheet.Welcome)
            }
        }
    }

    /** What the user reads for an action; empty for "nothing". */
    fun label(action: String): String {
        Action.appOf(action)?.let { return app.apps.find(it)?.label ?: text(R.string.app_missing_short) }
        Action.categoryOf(action)?.let { id ->
            return text(R.string.action_group, app.store.config.value.categories.firstOrNull { it.id == id }?.name.orEmpty())
        }
        Action.shortcutOf(action)?.let { return it.label }
        return when (action) {
            Action.LOCK -> text(R.string.action_lock)
            Action.DRAWER -> text(R.string.action_drawer)
            Action.SEARCH -> text(R.string.action_search)
            Action.NEWS -> text(R.string.action_news)
            Action.SHADE -> text(R.string.action_shade)
            Action.HIDDEN -> text(R.string.hidden_apps)
            Action.NEXT_WALLPAPER -> text(R.string.action_next)
            Action.SETTINGS -> text(R.string.action_settings)
            else -> text(R.string.action_none)
        }
    }
}
