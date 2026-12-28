package io.github.burnout293.launcher

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.annotation.RequiresApi
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.github.burnout293.launcher.data.HomeItem
import io.github.burnout293.launcher.data.ItemKind
import io.github.burnout293.launcher.system.Phone
import io.github.burnout293.launcher.ui.Root
import io.github.burnout293.launcher.ui.Shell
import java.util.function.Consumer
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val app get() = application as LauncherApp

    /** Set once the interface exists. */
    var shell: Shell? = null

    /** Whether the phone can blur the wallpaper right now: Android turns it off to save energy. */
    val canBlur = MutableStateFlow(false)
    private val dayChange = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = app.checkDay()
    }

    /** Follows the date while the launcher can be seen: coming back looks at it anyway. */
    private fun followDay() = lifecycleScope.launch {
        app.shown.await()
        repeatOnLifecycle(Lifecycle.State.STARTED) {
            registerReceiver(dayChange, IntentFilter(Intent.ACTION_DATE_CHANGED).apply {
                addAction(Intent.ACTION_TIME_CHANGED)
                addAction(Intent.ACTION_TIMEZONE_CHANGED)
            })
            try {
                app.checkDay()
                awaitCancellation()
            } finally {
                unregisterReceiver(dayChange)
            }
        }
    }

    private var blurListener: Any? = null
    private var blur = 0

    /** Grows each time the launcher comes back, to check again what the user may have changed in Android's settings. */
    val returns = MutableStateFlow(0)

    /** Asked by a notification: the settings, at the updates. */
    val toUpdates = MutableStateFlow(false)

    private var afterUnlock: (() -> Unit)? = null
    private val unlocker = registerForActivityResult(StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) afterUnlock?.invoke()
        afterUnlock = null
    }
    private var pendingWidget = 0
        set(value) {
            field = value
            app.addingWidget = value != 0
        }
    private val widgetAllower = registerForActivityResult(StartActivityForResult()) {
        if (it.resultCode == Activity.RESULT_OK) configureWidget() else dropWidget()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 29) window.isNavigationBarContrastEnforced = false
        pendingWidget = savedInstanceState?.getInt(PENDING) ?: 0
        if (Build.VERSION.SDK_INT >= 31) watchBlur()
        // Not when Android rebuilds the screen later on.
        toUpdates.value = savedInstanceState == null && intent.action == UPDATES
        setContent { Root(this, app) }
        followDay()
        if (!app.shown.isCompleted) window.decorView.let { view ->
            view.viewTreeObserver.addOnDrawListener(object : ViewTreeObserver.OnDrawListener {
                private var seen = false

                override fun onDraw() {
                    if (seen) return
                    seen = true
                    // A little later: this picture still has to reach the screen.
                    view.postDelayed({
                        view.viewTreeObserver.removeOnDrawListener(this)
                        app.shown.complete(Unit)
                    }, 200)
                }
            })
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(PENDING, pendingWidget)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == Intent.ACTION_MAIN) shell?.home()
        if (intent.action == UPDATES) toUpdates.value = true
    }

    override fun onStart() {
        super.onStart()
        app.widgets.start()
    }

    override fun onResume() {
        super.onResume()
        app.visible = true
        returns.value++
        app.askLookAgain()
        app.checkDay()
        // The window has no token before it is attached.
        window.decorView.post { app.wallpaper.greet(window.decorView.windowToken) }
    }

    override fun onPause() {
        super.onPause()
        app.visible = false
    }

    override fun onStop() {
        super.onStop()
        app.widgets.stop()
    }

    override fun onDestroy() {
        if (Build.VERSION.SDK_INT >= 31) unwatchBlur()
        super.onDestroy()
    }

    /* Blur */

    @RequiresApi(31)
    private fun watchBlur() {
        val listener = Consumer<Boolean> { canBlur.value = it }
        blurListener = listener
        windowManager.addCrossWindowBlurEnabledListener(listener)
    }

    @RequiresApi(31)
    private fun unwatchBlur() {
        @Suppress("UNCHECKED_CAST")
        (blurListener as? Consumer<Boolean>)?.let(windowManager::removeCrossWindowBlurEnabledListener)
    }

    /** Blurs the wallpaper, from 0 to 1. In a few steps only: each one makes Android lay the window out again. */
    fun blur(part: Float) {
        if (Build.VERSION.SDK_INT < 31) return
        val radius = (part * 8).toInt() * (MAX_BLUR_DP * resources.displayMetrics.density / 8).toInt()
        if (radius == blur) return
        blur = radius
        window.attributes = window.attributes.apply {
            blurBehindRadius = radius
            flags = if (radius > 0) flags or WindowManager.LayoutParams.FLAG_BLUR_BEHIND else flags and WindowManager.LayoutParams.FLAG_BLUR_BEHIND.inv()
        }
    }

    fun immersive(on: Boolean) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (on) bars.hide(WindowInsetsCompat.Type.systemBars()) else bars.show(WindowInsetsCompat.Type.systemBars())
    }

    /** Runs [then] once the fingerprint or the code is given; at once on a phone without any lock. */
    fun unlock(title: String, then: () -> Unit) {
        val request = Phone.unlockRequest(this, title) ?: return then()
        afterUnlock = then
        unlocker.launch(request)
    }

    /* Adding a widget: Android's permission, then the widget's own settings, then its place. */

    fun addWidget(provider: android.appwidget.AppWidgetProviderInfo) {
        pendingWidget = app.widgets.newId()
        if (app.widgets.allow(pendingWidget, provider)) configureWidget()
        else widgetAllower.launch(app.widgets.askToAllow(pendingWidget, provider))
    }

    private fun configureWidget() {
        if (!app.widgets.configure(this, pendingWidget, CONFIGURE)) placeWidget()
    }

    // Widget settings can only be opened by the widget host, which answers through this older method.
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == CONFIGURE) if (resultCode == RESULT_OK) placeWidget() else dropWidget()
    }

    private fun placeWidget() {
        val id = pendingWidget
        pendingWidget = 0
        val info = app.widgets.info(id) ?: return
        val density = resources.displayMetrics.density
        val screen = resources.displayMetrics.widthPixels / density
        val width = (info.minWidth / density).coerceIn(80f, screen - 24f)
        val height = (info.minHeight / density).coerceIn(56f, 420f)
        app.store.edit { config ->
            config.withHome { it.copy(items = it.items + HomeItem(ItemKind.WIDGET, id.toString(), .5f, .42f, width, height)) }
        }
        shell?.run {
            home()
            editing = true
        }
    }

    private fun dropWidget() {
        if (pendingWidget != 0) app.widgets.forget(pendingWidget)
        pendingWidget = 0
    }

    companion object {
        const val UPDATES = "updates"
        private const val PENDING = "pendingWidget"
        private const val CONFIGURE = 293
        private const val MAX_BLUR_DP = 26
    }
}
