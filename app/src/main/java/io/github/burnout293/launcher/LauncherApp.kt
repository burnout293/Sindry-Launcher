package io.github.burnout293.launcher

import android.app.Application
import io.github.burnout293.launcher.apps.AppRepository
import io.github.burnout293.launcher.data.ConfigStore
import io.github.burnout293.launcher.home.Widgets
import io.github.burnout293.launcher.icons.IconLoader
import io.github.burnout293.launcher.news.NewsRepository
import io.github.burnout293.launcher.news.Pictures
import io.github.burnout293.launcher.system.WallpaperLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class LauncherApp : Application() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    val store by lazy { ConfigStore(this, scope) }
    val apps by lazy { AppRepository(this, store, scope) }
    val icons by lazy { IconLoader(this, apps, store, scope) }
    val wallpaper by lazy { WallpaperLink(this, scope) }
    val news by lazy { NewsRepository(this, scope) }
    val pictures by lazy { Pictures(this) }
    val widgets by lazy { Widgets(this) }
}
