package io.github.burnout293.launcher.apps

import android.app.ActivityOptions
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.LauncherActivityInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.content.pm.ShortcutInfo
import android.graphics.Rect
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.view.View
import androidx.core.content.getSystemService
import io.github.burnout293.launcher.data.ConfigStore
import java.text.Collator
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AppEntry(
    /** "package/class", with "#serial" when the app belongs to another profile (work, cloned app). */
    val key: String,
    val label: String,
    val component: ComponentName,
    val user: UserHandle,
    val info: LauncherActivityInfo,
    val auto: Set<String>,
    /** The name the app gives itself; [label] is the one the user chose, if any. */
    val own: String = label,
) {
    val pkg: String get() = component.packageName
    /** Where the app is installed: a new place at each update, so its icon must be read again. */
    val source: String get() = info.applicationInfo.sourceDir.orEmpty()
    /** An app is still found by its first name. */
    val search: String = if (label == own) plain(own) else plain(label) + " " + plain(own)

    fun named(name: String?) = AppEntry(key, name ?: own, component, user, info, auto, own)
}

/** The installed apps, kept up to date. */
class AppRepository(private val context: Context, store: ConfigStore, private val scope: CoroutineScope) {
    private val launcher = context.getSystemService<LauncherApps>()!!
    private val users = context.getSystemService<UserManager>()!!
    private val packages: PackageManager = context.packageManager

    private val found = MutableStateFlow<List<AppEntry>?>(null)
    private val _apps = MutableStateFlow<List<AppEntry>?>(null)

    /** Null until the first reading is done. Sorted by name. */
    val apps: StateFlow<List<AppEntry>?> = _apps.asStateFlow()

    private val _changed = MutableSharedFlow<String>(extraBufferCapacity = 32, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Packages just installed, updated or removed: their icons must be read again. */
    val changed: SharedFlow<String> = _changed.asSharedFlow()

    private val reload = MutableSharedFlow<Unit>(replay = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    private val callback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) = touched(packageName)
        override fun onPackageAdded(packageName: String, user: UserHandle) = touched(packageName)
        override fun onPackageChanged(packageName: String, user: UserHandle) = touched(packageName)
        override fun onPackagesAvailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = packageNames.forEach(::touched)
        override fun onPackagesUnavailable(packageNames: Array<out String>, user: UserHandle, replacing: Boolean) = packageNames.forEach(::touched)
    }

    init {
        launcher.registerCallback(callback, Handler(Looper.getMainLooper()))
        reload.tryEmit(Unit)
        scope.launch(Dispatchers.IO) {
            reload.collectLatest {
                if (found.value != null) delay(300) // Updates come in bursts.
                found.value = read()
            }
        }
        scope.launch(Dispatchers.Default) {
            combine(found.filterNotNull(), store.config.map { it.names }.distinctUntilChanged()) { list, names ->
                val order = Collator.getInstance(Locale.FRENCH)
                list.map { if (it.key in names) it.named(names[it.key]) else it }.sortedWith { a, b -> order.compare(a.label, b.label) }
            }.collect { _apps.value = it }
        }
    }

    private fun touched(pkg: String) {
        _changed.tryEmit(pkg)
        reload.tryEmit(Unit)
    }

    fun refresh() = reload.tryEmit(Unit)

    fun find(key: String): AppEntry? = _apps.value?.firstOrNull { it.key == key }

    private fun read(): List<AppEntry> {
        val roles = roles()
        return users.userProfiles.flatMap { user ->
            val suffix = if (user == Process.myUserHandle()) "" else "#${users.getSerialNumberForUser(user)}"
            val list = try {
                launcher.getActivityList(null, user)
            } catch (e: SecurityException) {
                Log.w(TAG, "Profile not readable", e)
                emptyList()
            }
            list.filter { it.componentName.packageName != context.packageName }.map { info ->
                val label = info.label.toString()
                val pkg = info.componentName.packageName
                AppEntry(
                    key = info.componentName.flattenToShortString() + suffix,
                    label = label,
                    component = info.componentName,
                    user = user,
                    info = info,
                    auto = AutoCategories.of(pkg, label, info.applicationInfo.category, roles[pkg].orEmpty()),
                )
            }
        }.distinctBy { it.key }
    }

    /** What apps can do says more than what they declare. */
    private fun roles(): Map<String, Set<String>> {
        val found = HashMap<String, MutableSet<String>>()
        fun add(category: String, intent: Intent) = packages.queryIntentActivities(intent, 0).forEach {
            found.getOrPut(it.activityInfo.packageName) { LinkedHashSet() } += category
        }
        add("com", Intent(Intent.ACTION_DIAL))
        add("com", Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))
        add("com", Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")))
        add("web", Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE))
        add("media", Intent(MediaStore.ACTION_IMAGE_CAPTURE))
        add("media", main(Intent.CATEGORY_APP_MUSIC))
        add("media", main(Intent.CATEGORY_APP_GALLERY))
        add("work", main(Intent.CATEGORY_APP_CALENDAR))
        add("tools", main(Intent.CATEGORY_APP_CALCULATOR))
        add("tools", Intent(Settings.ACTION_SETTINGS))
        return found
    }

    private fun main(category: String) = Intent(Intent.ACTION_MAIN).addCategory(category)

    /** The apps that play the usual parts, to fill the first home screen. */
    fun usual(): List<String> {
        val all = _apps.value.orEmpty()
        fun by(intent: Intent): String? {
            val chosen = packages.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
            return all.firstOrNull { it.pkg == chosen }?.key
                ?: packages.queryIntentActivities(intent, 0).firstNotNullOfOrNull { r -> all.firstOrNull { it.pkg == r.activityInfo.packageName }?.key }
        }
        fun known(vararg starts: String) = starts.firstNotNullOfOrNull { s -> all.firstOrNull { it.pkg.startsWith(s) }?.key }
        return listOfNotNull(
            by(Intent(Intent.ACTION_DIAL)),
            by(Intent(MediaStore.ACTION_IMAGE_CAPTURE)),
            by(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))),
            by(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.example.com"))),
            known("com.google.android.apps.photos", "com.coloros.gallery") ?: by(main(Intent.CATEGORY_APP_GALLERY)),
            by(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))),
            known("com.whatsapp"),
            by(main(Intent.CATEGORY_APP_MUSIC)) ?: known("com.spotify", "deezer.android"),
            known("com.google.android.youtube"),
            known("com.waze", "com.google.android.apps.maps"),
            by(main(Intent.CATEGORY_APP_CALENDAR)),
            known("com.instagram"),
            known("com.google.android.keep"),
            known("com.google.android.documentsui", "com.android.documentsui", "com.google.android.apps.nbu.files"),
            known("com.google.android.deskclock", "com.android.deskclock", "com.coloros.alarmclock"),
            by(main(Intent.CATEGORY_APP_CALCULATOR)),
            known("com.android.settings"),
            known("com.android.vending"),
        ).distinct()
    }

    /** False when the app has gone in the meantime. */
    fun open(app: AppEntry, from: View?, bounds: Rect?): Boolean = try {
        val options = if (from != null && bounds != null) {
            ActivityOptions.makeScaleUpAnimation(from, bounds.left, bounds.top, bounds.width(), bounds.height()).toBundle()
        } else {
            null
        }
        launcher.startMainActivity(app.component, app.user, bounds, options)
        true
    } catch (e: ActivityNotFoundException) {
        Log.w(TAG, "App gone", e)
        false
    } catch (e: SecurityException) {
        Log.w(TAG, "App not allowed", e)
        false
    }

    fun showInfo(app: AppEntry) = try {
        launcher.startAppDetailsActivity(app.component, app.user, null, null)
    } catch (e: RuntimeException) {
        Log.w(TAG, "No app details", e)
    }

    /* Shortcuts: Android only shows them to the default launcher. */

    val canReadShortcuts: Boolean get() = launcher.hasShortcutHostPermission()

    fun shortcuts(pkg: String?, user: UserHandle = Process.myUserHandle()): List<ShortcutInfo> {
        if (!canReadShortcuts) return emptyList()
        val query = LauncherApps.ShortcutQuery().setQueryFlags(
            LauncherApps.ShortcutQuery.FLAG_MATCH_MANIFEST or LauncherApps.ShortcutQuery.FLAG_MATCH_DYNAMIC or LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED,
        )
        if (pkg != null) query.setPackage(pkg)
        return try {
            launcher.getShortcuts(query, user).orEmpty().filter { it.isEnabled }.distinctBy { it.`package` to it.id }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Shortcuts not readable", e)
            emptyList()
        }
    }

    fun serialOf(user: UserHandle): Long = users.getSerialNumberForUser(user)

    fun openShortcut(pkg: String, id: String, serial: Long): Boolean {
        val user = users.getUserForSerialNumber(serial) ?: Process.myUserHandle()
        return try {
            launcher.startShortcut(pkg, id, null, null, user)
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "Shortcut refused", e)
            false
        }
    }

    private companion object {
        const val TAG = "AppRepository"
    }
}
