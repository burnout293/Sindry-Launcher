package io.github.burnout293.launcher.system

import android.annotation.SuppressLint
import android.app.Activity
import android.app.KeyguardManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import android.view.accessibility.AccessibilityManager
import androidx.core.content.getSystemService

/** Small services asked of Android itself. */
object Phone {
    fun isDefaultHome(context: Context): Boolean {
        val home = context.packageManager.resolveActivity(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), PackageManager.MATCH_DEFAULT_ONLY,
        )
        return home?.activityInfo?.packageName == context.packageName
    }

    fun defaultHomeRequest(context: Context): Intent {
        if (Build.VERSION.SDK_INT >= 29) {
            val roles = context.getSystemService<RoleManager>()
            if (roles?.isRoleAvailable(RoleManager.ROLE_HOME) == true && !roles.isRoleHeld(RoleManager.ROLE_HOME)) {
                return roles.createRequestRoleIntent(RoleManager.ROLE_HOME)
            }
        }
        return Intent(Settings.ACTION_HOME_SETTINGS)
    }

    fun accessibilitySettings(): Intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    fun notificationSettings(context: Context): Intent = if (Build.VERSION.SDK_INT >= 30) {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
            .putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, ComponentName(context, BadgeService::class.java).flattenToString())
    } else {
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
    }

    fun ownDetails(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))

    /** How long a message stays: [millis], or longer if Android's accessibility settings ask for it. */
    fun readingTime(context: Context, millis: Int, buttons: Boolean): Int {
        if (Build.VERSION.SDK_INT < 29) return millis
        val content = AccessibilityManager.FLAG_CONTENT_TEXT or if (buttons) AccessibilityManager.FLAG_CONTENT_CONTROLS else 0
        return context.getSystemService<AccessibilityManager>()?.getRecommendedTimeoutMillis(millis, content) ?: millis
    }

    /** Asks for the fingerprint or the code; null when the phone has no lock at all. */
    @Suppress("DEPRECATION")
    fun unlockRequest(context: Context, title: String): Intent? =
        context.getSystemService<KeyguardManager>()?.takeIf { it.isDeviceSecure }?.createConfirmDeviceCredentialIntent(title, null)

    /** Pulls down the notifications. Android offers no official way to do so, hence the two attempts. */
    @SuppressLint("WrongConstant", "PrivateApi")
    fun openShade(context: Context): Boolean {
        try {
            val bar = context.getSystemService("statusbar") ?: return LockService.openShade()
            Class.forName("android.app.StatusBarManager").getMethod("expandNotificationsPanel").invoke(bar)
            return true
        } catch (e: ReflectiveOperationException) {
            Log.w("Phone", "Notifications not opened directly", e)
        } catch (e: SecurityException) {
            Log.w("Phone", "Notifications refused", e)
        }
        return LockService.openShade()
    }

    fun start(context: Context, intent: Intent): Boolean = try {
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        Log.w("Phone", "Nothing opens $intent", e)
        false
    } catch (e: SecurityException) {
        Log.w("Phone", "Not allowed to open $intent", e)
        false
    }
}
