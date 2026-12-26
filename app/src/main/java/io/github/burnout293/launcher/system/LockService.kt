package io.github.burnout293.launcher.system

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import io.github.burnout293.launcher.BuildConfig
import io.github.burnout293.launcher.tiles.Tiles

/**
 * Locks the screen as the power button does, so that fingerprint unlocking keeps working.
 * It listens to nothing and cannot read the screen: see res/xml/lock_service.xml.
 */
class LockService : AccessibilityService() {
    override fun onServiceConnected() {
        running = this
        Tiles.refresh(this)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        running = null
        Tiles.refresh(this)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        running = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    companion object {
        private var running: LockService? = null

        val supported: Boolean get() = BuildConfig.SERVICES && Build.VERSION.SDK_INT >= 28

        fun isEnabled(context: Context): Boolean {
            if (running != null) return true
            val name = ComponentName(context, LockService::class.java)
            return Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
                .split(':').any { ComponentName.unflattenFromString(it) == name }
        }

        fun lock(): Boolean = supported && running?.performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) == true

        fun openShade(): Boolean = running?.performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) == true
    }
}
