package io.github.burnout293.launcher.tiles

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.github.burnout293.launcher.LauncherApp
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.search.Contacts
import io.github.burnout293.launcher.system.LockService
import io.github.burnout293.launcher.system.Phone
import io.github.burnout293.launcher.ui.title

abstract class SindryTile : TileService() {
    protected val app get() = application as LauncherApp

    protected class Look(val detail: String, val state: Int = Tile.STATE_INACTIVE)

    /** What the tile shows now. Nothing personal: it is also seen on the lock screen. */
    protected abstract fun look(): Look

    override fun onTileAdded() {
        Tiles.mark(this, javaClass, true)
        draw() // Android may not listen to an active tile it has just received: it would stay gray.
    }

    override fun onTileRemoved() = Tiles.mark(this, javaClass, false)

    override fun onStartListening() {
        // A tile added before the app could note it down.
        Tiles.mark(this, javaClass, true)
        draw()
    }

    protected fun draw() {
        val tile = qsTile ?: return
        val look = look()
        tile.state = look.state
        if (Build.VERSION.SDK_INT >= 29) tile.subtitle = look.detail
        if (Build.VERSION.SDK_INT >= 30) tile.stateDescription = look.detail
        tile.updateTile()
    }

    /** Opens a screen; on a locked phone, once it is unlocked. */
    protected fun go(place: Place) = go(Tiles.open(this, place))

    protected fun go(intent: Intent) = if (isLocked) unlockAndRun { onceUnlocked(intent) } else collapse(intent)

    /** Android runs the code while the lock screen is still leaving, and would then leave the panel open over our screen. */
    private fun onceUnlocked(intent: Intent, tries: Int = 20) {
        if (Build.VERSION.SDK_INT >= 34 || tries == 0) return collapse(intent)
        Handler(Looper.getMainLooper()).postDelayed({ if (isLocked) onceUnlocked(intent, tries - 1) else collapse(intent) }, 150)
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun collapse(intent: Intent) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (Build.VERSION.SDK_INT >= 34) {
            startActivityAndCollapse(PendingIntent.getActivity(this, javaClass.name.hashCode(), intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
        } else {
            @Suppress("DEPRECATION")
            startActivityAndCollapse(intent)
        }
    }
}

/** The search, keyboard ready. */
class SearchTile : SindryTile() {
    override fun look() = Look(getString(R.string.tile_search_detail))
    override fun onClick() = go(Place.SEARCH)
}

/** The contacts only. */
class CallTile : SindryTile() {
    override fun look() = Look(getString(if (Contacts.allowed(this)) R.string.tile_call_detail else R.string.tile_call_ask))
    override fun onClick() = go(Place.PEOPLE)
}

/** The drawer, or the home screen when it shows everything itself. */
class AppsTile : SindryTile() {
    override fun look() = Look(getString(if (app.store.config.value.layout == HomeLayout.NO_DRAWER) R.string.home else R.string.tile_apps_detail))
    override fun onClick() = go(Place.APPS)
}

/** Switches to the minimal layout, and back. */
class CleanTile : SindryTile() {
    override fun look() = app.store.config.value.layout.let { Look(getString(it.title), if (it == HomeLayout.MINIMAL) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE) }

    override fun onClick() {
        app.store.edit { it.cleanToggled() }
        draw()
    }
}

/** Turns the screen off, without losing the fingerprint. Not in the light version. */
class LockTile : SindryTile() {
    override fun look() = when {
        !LockService.supported -> Look(getString(R.string.tile_lock_old), Tile.STATE_UNAVAILABLE)
        LockService.isEnabled(this) -> Look(getString(R.string.tile_lock_detail))
        else -> Look(getString(R.string.tile_lock_ask))
    }

    override fun onClick() {
        if (!LockService.lock()) go(Phone.accessibilitySettings())
    }
}
