package io.github.burnout293.launcher.system

import android.app.WallpaperColors
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.RequiresApi
import io.github.burnout293.launcher.icons.IconPaint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * What the launcher and the wallpaper tell each other.
 *
 * Sindry Wallpapers changes picture on a double tap. It learns about taps in two ways: from
 * the launcher, or by watching touches itself as long as the launcher has never announced any.
 * So one announced tap is enough to make it ignore our own double tap (which may lock the
 * screen), and two in a row ask for the next wallpaper.
 */
class WallpaperLink(private val context: Context, private val scope: CoroutineScope) {
    private val manager = WallpaperManager.getInstance(context)

    private val _accent = MutableStateFlow<Int?>(null)

    /** Main colour of the wallpaper in place, when Android knows it. */
    val accent: StateFlow<Int?> = _accent.asStateFlow()

    /** The colours of the wallpaper, three at most, and whether it is a light picture. */
    data class Palette(val colors: List<Int> = emptyList(), val light: Boolean = false)

    private val _palette = MutableStateFlow(Palette())
    val palette: StateFlow<Palette> = _palette.asStateFlow()

    init {
        if (Build.VERSION.SDK_INT >= 27) watchColors()
    }

    @RequiresApi(27)
    private fun watchColors() {
        fun read(colors: WallpaperColors?) {
            _accent.value = colors?.primaryColor?.toArgb()
            _palette.value = if (colors == null) Palette() else listOfNotNull(colors.primaryColor, colors.secondaryColor, colors.tertiaryColor).map { it.toArgb() }.let { all ->
                Palette(all, if (Build.VERSION.SDK_INT >= 31) colors.colorHints and WallpaperColors.HINT_SUPPORTS_DARK_TEXT != 0 else IconPaint.bright(all[0]) > .7f)
            }
        }
        manager.addOnColorsChangedListener({ colors, which ->
            if (which and WallpaperManager.FLAG_SYSTEM != 0) read(colors)
        }, Handler(Looper.getMainLooper()))
        scope.launch { read(manager.getWallpaperColors(WallpaperManager.FLAG_SYSTEM)) }
    }

    val isSindryWallpapers: Boolean get() = manager.wallpaperInfo?.packageName?.startsWith(SINDRY_WALLPAPERS) == true

    private var lastTap = 0L

    private fun tap(window: IBinder?, x: Int, y: Int) {
        lastTap = SystemClock.uptimeMillis()
        if (window != null) manager.sendWallpaperCommand(window, WallpaperManager.COMMAND_TAP, x, y, 0, null)
    }

    /** To call each time the home screen appears. */
    fun greet(window: IBinder?) {
        if (isSindryWallpapers) tap(window, 0, 0)
    }

    /** A tap on an empty spot. [ownDoubleTap]: the launcher does something itself on a double tap. */
    fun tapped(window: IBinder?, x: Int, y: Int, ownDoubleTap: Boolean) {
        if (!isSindryWallpapers || !ownDoubleTap) tap(window, x, y)
    }

    /** False when another wallpaper is in place: only Sindry Wallpapers knows how to move on. */
    fun next(window: IBinder?): Boolean {
        if (!isSindryWallpapers || window == null) return false
        scope.launch {
            // Clear of any earlier tap, which would otherwise pair with the first of these two.
            delay((lastTap + 350 - SystemClock.uptimeMillis()).coerceIn(0, 350))
            tap(window, 0, 0)
            tap(window, 0, 0)
        }
        return true
    }

    /** Opens Sindry Wallpapers, or Android's own wallpaper chooser. */
    fun chooser(): Intent = context.packageManager.getLaunchIntentForPackage(SINDRY_WALLPAPERS)
        ?: Intent.createChooser(Intent(Intent.ACTION_SET_WALLPAPER), null)

    private companion object {
        const val SINDRY_WALLPAPERS = "io.github.burnout293.wallpapers"
    }
}
