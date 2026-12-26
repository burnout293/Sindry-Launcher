package io.github.burnout293.launcher.tiles

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.TileService
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.core.content.edit
import androidx.core.content.getSystemService
import io.github.burnout293.launcher.BuildConfig
import io.github.burnout293.launcher.MainActivity
import io.github.burnout293.launcher.R
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Where a tile leads. */
enum class Place { SEARCH, PEOPLE, APPS, SEARCH_SETTINGS, SORT, LAYOUT_SETTINGS, SETUP }

/**
 * The tiles of the quick settings. The names of the services must never change: Android would take
 * the tiles away from the panel. [held] is where a long press leads.
 */
enum class QuickTile(val service: Class<out TileService>, @param:StringRes val label: Int, @param:StringRes val why: Int, @param:DrawableRes val icon: Int, val held: Place) {
    SEARCH(SearchTile::class.java, R.string.tile_search, R.string.tile_search_why, R.drawable.tile_search, Place.SEARCH_SETTINGS),
    CALL(CallTile::class.java, R.string.tile_call, R.string.tile_call_why, R.drawable.tile_call, Place.SEARCH_SETTINGS),
    APPS(AppsTile::class.java, R.string.tile_apps, R.string.tile_apps_why, R.drawable.tile_apps, Place.SORT),
    CLEAN(CleanTile::class.java, R.string.tile_clean, R.string.tile_clean_why, R.drawable.tile_clean, Place.LAYOUT_SETTINGS),
    LOCK(LockTile::class.java, R.string.tile_lock, R.string.tile_lock_why, R.drawable.tile_lock, Place.SETUP);

    companion object {
        /** The light version has no service to lock the screen. */
        val offered: List<QuickTile> = entries.filter { it != LOCK || BuildConfig.SERVICES }
    }
}

object Tiles {
    private const val PLACE = "place"
    private const val FILE = "tiles"

    private val _added = MutableStateFlow<Set<String>?>(null)

    /** The tiles that are in the panel, by the name of their service. */
    fun added(context: Context): StateFlow<Set<String>?> {
        if (_added.value == null) _added.value = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).all.filterValues { it == true }.keys.toSet()
        return _added.asStateFlow()
    }

    fun mark(context: Context, service: Class<*>, there: Boolean) {
        val now = added(context).value.orEmpty()
        if ((service.name in now) == there) return
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit { putBoolean(service.name, there) }
        _added.value = if (there) now + service.name else now - service.name
    }

    /** Something a tile shows may have changed: Android then lets them draw themselves again. It reads "call" and "lock" by itself, each time the panel opens. */
    fun refresh(context: Context) = QuickTile.offered.filter { it.service.name in added(context).value.orEmpty() }.forEach {
        try {
            TileService.requestListeningState(context, ComponentName(context, it.service))
        } catch (e: RuntimeException) {
            Log.w("Tiles", "${it.name} cannot be refreshed", e) // Taken away without a word, for example.
        }
    }

    private var refreshed = false

    /**
     * Once each time the app starts, so that no tile stays gray after an update. Not more: Android holds on to a
     * tile it has just read, and if the app is updated at that moment some versions leave it dead in the panel.
     */
    fun refreshOnce(context: Context) {
        if (refreshed) return
        refreshed = true
        refresh(context)
    }

    /** Asks Android to add a tile; [then] says whether it is there. */
    @RequiresApi(33)
    fun add(context: Context, tile: QuickTile, then: (Boolean) -> Unit) {
        val bar = context.getSystemService<StatusBarManager>() ?: return then(false)
        try {
            bar.requestAddTileService(ComponentName(context, tile.service), context.getString(tile.label), Icon.createWithResource(context, tile.icon), context.mainExecutor) { result ->
                val there = result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED || result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED
                if (there) mark(context, tile.service, true)
                then(there)
            }
        } catch (e: RuntimeException) {
            Log.w("Tiles", "Android does not add tiles on request", e)
            then(false)
        }
    }

    fun open(context: Context, place: Place): Intent = Intent(context, MainActivity::class.java)
        .setAction("${BuildConfig.APPLICATION_ID}.OPEN").putExtra(PLACE, place.name).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    /** The place an intent asks for: from a tile, or from a long press on one. */
    @Suppress("DEPRECATION")
    fun placeOf(intent: Intent?): Place? = when (intent?.action) {
        "${BuildConfig.APPLICATION_ID}.OPEN" -> Place.entries.firstOrNull { it.name == intent.getStringExtra(PLACE) }
        TileService.ACTION_QS_TILE_PREFERENCES -> {
            val name = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName::class.java) else intent.getParcelableExtra(Intent.EXTRA_COMPONENT_NAME)
            QuickTile.entries.firstOrNull { it.service.name == name?.className }?.held ?: Place.SEARCH_SETTINGS
        }
        else -> null
    }
}
