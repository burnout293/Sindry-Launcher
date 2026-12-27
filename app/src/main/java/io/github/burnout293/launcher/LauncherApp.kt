package io.github.burnout293.launcher

import android.app.Application
import android.app.PendingIntent
import android.content.Intent
import android.os.PowerManager
import io.github.burnout293.launcher.apps.AppRepository
import io.github.burnout293.launcher.data.ConfigStore
import io.github.burnout293.launcher.home.Widgets
import io.github.burnout293.launcher.icons.IconLoader
import io.github.burnout293.launcher.news.NewsRepository
import io.github.burnout293.launcher.news.Pictures
import io.github.burnout293.launcher.system.WallpaperLink
import io.github.burnout293.launcher.update.UpdateHost
import io.github.burnout293.launcher.update.UpdateSetup
import io.github.burnout293.launcher.update.Updates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class LauncherApp : Application(), UpdateHost {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val store by lazy { ConfigStore(this, scope) }
    val apps by lazy { AppRepository(this, store, scope) }
    val icons by lazy { IconLoader(this, apps, store, scope) }
    val wallpaper by lazy { WallpaperLink(this, scope) }
    val news by lazy { NewsRepository(this, scope) }
    val pictures by lazy { Pictures(this) }
    val widgets by lazy { Widgets(this) }

    /** True while the launcher is in front of the user. */
    var visible = false

    override val updates by lazy {
        Updates(
            this, scope,
            UpdateSetup(
                getString(R.string.app_name), Edition.version(BuildConfig.VERSION_NAME), "burnout293/Sindry-Launcher", Edition.HERE::file, R.drawable.g_download,
                Edition.HERE::versionName, visible = { visible },
                // Home must not vanish under the fingers.
                wait = { getSystemService(PowerManager::class.java).isInteractive },
                page = { PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).setAction(MainActivity.UPDATES), PendingIntent.FLAG_IMMUTABLE) },
            ),
        )
    }

    override fun onCreate() {
        super.onCreate()
        updates.start()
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
