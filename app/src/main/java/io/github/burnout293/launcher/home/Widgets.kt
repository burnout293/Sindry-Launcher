package io.github.burnout293.launcher.home

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.SizeF
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import androidx.core.content.getSystemService
import android.content.pm.LauncherApps

/** Widgets of the other apps, on the free layout. */
class Widgets(private val context: Context) {
    val manager: AppWidgetManager = AppWidgetManager.getInstance(context)
    private val host = AppWidgetHost(context, HOST_ID)
    private val views = HashMap<Int, AppWidgetHostView>()

    fun start() = try {
        host.startListening()
    } catch (e: RuntimeException) {
        // Android throws when a widget sends too much at once; it will send again.
        Log.w(TAG, "Widgets not listening", e)
    }

    fun stop() = try {
        host.stopListening()
    } catch (e: RuntimeException) {
        Log.w(TAG, "Widgets still listening", e)
    }

    fun providers(): List<AppWidgetProviderInfo> {
        val profiles = context.getSystemService<LauncherApps>()?.profiles.orEmpty()
        return profiles.flatMap { manager.getInstalledProvidersForProfile(it) }
    }

    fun newId(): Int = host.allocateAppWidgetId()

    fun forget(id: Int) {
        views.remove(id)
        host.deleteAppWidgetId(id)
    }

    fun info(id: Int): AppWidgetProviderInfo? = manager.getAppWidgetInfo(id)

    fun allow(id: Int, provider: AppWidgetProviderInfo): Boolean = manager.bindAppWidgetIdIfAllowed(id, provider.profile, provider.provider, null)

    fun askToAllow(id: Int, provider: AppWidgetProviderInfo): Intent = Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider.provider)
        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER_PROFILE, provider.profile)

    /** True when the widget has settings to show before it can be used. */
    fun configure(activity: Activity, id: Int, request: Int): Boolean {
        val info = info(id) ?: return false
        if (info.configure == null) return false
        val optional = Build.VERSION.SDK_INT >= 28 && info.widgetFeatures.let {
            it and AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL != 0 && it and AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE != 0
        }
        if (optional) return false
        return try {
            host.startAppWidgetConfigureActivityForResult(activity, id, 0, request, null)
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Widget settings did not open", e)
            false
        }
    }

    fun view(id: Int): AppWidgetHostView? {
        views[id]?.let { old ->
            (old.parent as? ViewGroup)?.removeView(old)
            return old
        }
        val info = info(id) ?: return null
        // The application context: widgets must not take the launcher's theme.
        return host.createView(context.applicationContext, id, info).also {
            it.setPadding(0, 0, 0, 0)
            views[id] = it
        }
    }

    fun resized(id: Int, width: Float, height: Float) {
        val view = views[id] ?: return
        if (Build.VERSION.SDK_INT >= 31) {
            view.updateAppWidgetSize(Bundle(), listOf(SizeF(width, height)))
        } else {
            @Suppress("DEPRECATION")
            view.updateAppWidgetSize(Bundle(), width.toInt(), height.toInt(), width.toInt(), height.toInt())
        }
    }

    /** A widget with a list keeps vertical drags for itself. */
    fun scrolls(id: Int): Boolean = views[id]?.let(::hasList) == true

    private fun hasList(view: View): Boolean =
        view is AbsListView || (view is ViewGroup && (0 until view.childCount).any { hasList(view.getChildAt(it)) })

    private companion object {
        const val TAG = "Widgets"
        const val HOST_ID = 293
    }
}
