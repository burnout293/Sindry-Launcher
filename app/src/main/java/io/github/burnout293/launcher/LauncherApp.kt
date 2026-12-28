package io.github.burnout293.launcher

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.os.PowerManager
import android.os.SystemClock
import io.github.burnout293.launcher.apps.AppRepository
import io.github.burnout293.launcher.data.ConfigStore
import io.github.burnout293.launcher.home.Widgets
import io.github.burnout293.launcher.icons.IconLoader
import io.github.burnout293.launcher.link.Crashes
import io.github.burnout293.launcher.link.Hub
import io.github.burnout293.launcher.news.NewsRepository
import io.github.burnout293.launcher.news.Pictures
import io.github.burnout293.launcher.system.WallpaperLink
import io.github.burnout293.launcher.update.UpdateHost
import io.github.burnout293.launcher.update.UpdateSetup
import io.github.burnout293.launcher.update.Updates
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class LauncherApp : Application(), UpdateHost {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val store by lazy { ConfigStore(this, scope) }
    val apps by lazy {
        AppRepository(this, store, scope).also { apps -> scope.launch { apps.changed.filter { it == Hub.CORE }.collect { coreChanged() } } }
    }
    /** Completed once the home was on the screen: what is long waits for it. */
    val shown = CompletableDeferred<Unit>()
    private val loader = lazy { IconLoader(this, apps, store, scope, shown, wallpaper.palette) }
    val icons by loader

    /** Never the reason for the icons to start before the home is drawn. */
    fun checkDay() {
        if (loader.isInitialized()) icons.checkDay()
    }

    val wallpaper by lazy { WallpaperLink(this, scope) }
    val news by lazy { NewsRepository(this, scope) }
    val pictures by lazy { Pictures(this) }
    val widgets by lazy { Widgets(this) }

    /** True while the launcher is in front of the user. */
    var visible = false

    /** True from the choice of a widget to its place on the home. */
    @Volatile var addingWidget = false

    private val _shared by lazy { MutableStateFlow(SharedLook.of(Hub.looked(this))) }

    /** The look that Sindry Core gives to all the apps; null when the launcher keeps its own. */
    val shared: StateFlow<SharedLook?> get() = _shared
    private var asking: Job? = null
    private var askedAt = 0L

    /** Asks Core for the look, without making anyone wait. */
    fun askLook() {
        askedAt = SystemClock.elapsedRealtime()
        asking?.cancel()
        asking = scope.launch { _shared.value = SharedLook.of(withContext(Dispatchers.IO) { Hub.look(this@LauncherApp) }) }
    }

    /** For each return to the home: a question may have to start Core, so they stay far apart. */
    fun askLookAgain() {
        if (SystemClock.elapsedRealtime() - askedAt > HALF_HOUR) askLook()
    }

    private var watching = false

    /** Android only lets an app watch a provider that is there. Once in place, it lasts as long as this process. */
    private fun watchCore() {
        if (watching || packageManager.resolveContentProvider(Hub.AUTHORITY, 0) == null) return
        watching = true
        Hub.watch(this, ::askLook)
    }

    /** Core was just installed, updated or removed. */
    private fun coreChanged() {
        watchCore()
        askLook()
        updates.askRelay()
    }

    override val updates by lazy {
        Updates(
            this, scope,
            UpdateSetup(
                getString(R.string.app_name), Edition.version(BuildConfig.VERSION_NAME), "burnout293/Sindry-Launcher", Edition.HERE::file, R.drawable.g_download,
                Edition.HERE::versionName, visible = { visible },
                // Home must not vanish under the fingers.
                wait = { getSystemService(PowerManager::class.java).isInteractive },
                page = { PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).setAction(MainActivity.UPDATES), PendingIntent.FLAG_IMMUTABLE) },
                relays = { Hub.relays(this) }, relayed = { Hub.relayed(this) },
            ),
        )
    }

    override fun onCreate() {
        Crashes.watch(this, BuildConfig.VERSION_NAME)
        super.onCreate()
        updates.start()
        watchCore()
        askLook()
    }

    private companion object {
        const val HALF_HOUR = 30 * 60_000L
    }
}

/** The complete app and the light one share a name and a signature: neither may ever replace the other alone. */
enum class Edition(private val suffix: String) {
    COMPLETE(""), LIGHT("-legere");

    fun versionName(version: String) = version + suffix

    fun file(version: String) = "sindry-launcher-${versionName(version)}.apk"

    companion object {
        val HERE = if (BuildConfig.SERVICES) COMPLETE else LIGHT

        /** The version alone, made of numbers. */
        fun version(name: String) = name.removeSuffix(LIGHT.suffix)
    }
}
