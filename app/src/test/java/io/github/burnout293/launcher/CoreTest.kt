package io.github.burnout293.launcher

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import io.github.burnout293.launcher.data.Action
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.ConfigStore
import io.github.burnout293.launcher.data.HomeGesture
import io.github.burnout293.launcher.data.LookStyle
import io.github.burnout293.launcher.link.Hub
import io.github.burnout293.launcher.ui.Topic
import io.github.burnout293.launcher.update.UpdateMode
import java.io.File
import java.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowApplicationPackageManager
import org.robolectric.shadows.ShadowBinder
import org.robolectric.shadows.ShadowSystemClock

/** Answers as Sindry Core does. */
class PretendHub : ContentProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?) = Bundle().apply {
        putBoolean("ok", true)
        if (method == "relay") putBoolean("on", relay)
        if (method == "style") {
            looks++
            putBoolean("on", style != null)
            putString("style", style)
            color?.let { putInt("color", it) }
        }
    }

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0

    companion object {
        var relay = false
        @Volatile var looks = 0
        var style: String? = null
        var color: Int? = null
    }
}

/** Robolectric says yes to everyone: here, only an app is of its own family, and Core when [core] is true. */
@Implements(className = "android.app.ApplicationPackageManager")
open class Signed : ShadowApplicationPackageManager() {
    @Implementation
    override fun checkSignatures(one: Int, other: Int) = if (one == other) PackageManager.SIGNATURE_MATCH else PackageManager.SIGNATURE_NO_MATCH

    @Implementation
    override fun checkSignatures(one: String, other: String) = if (one == other || core) PackageManager.SIGNATURE_MATCH else PackageManager.SIGNATURE_NO_MATCH

    companion object {
        var core = true
    }
}

/** Both sides of the contract with Sindry Core. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = LauncherApp::class, sdk = [34], qualifiers = "fr-w411dp-h891dp-xhdpi", shadows = [Signed::class])
class CoreTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val app get() = screen.activity.application as LauncherApp
    private val link by lazy { Robolectric.buildContentProvider(CoreLink::class.java).create("x.core").get() }
    private val file by lazy { File(app.cacheDir, "link") }

    @Before
    fun prepare() {
        Signed.core = true
        PretendHub.relay = false
        PretendHub.style = null
        PretendHub.color = null
        screen.runOnUiThread { app.store.edit { it.copy(welcomed = true) } }
    }

    @After
    fun close() = ShadowBinder.reset()

    private fun core() {
        shadowOf(app.packageManager).installPackage(PackageInfo().apply installed@{
            packageName = Hub.CORE
            applicationInfo = ApplicationInfo().apply {
                packageName = Hub.CORE
                enabled = true
            }
            providers = arrayOf(ProviderInfo().apply {
                packageName = Hub.CORE
                name = "HubProvider"
                authority = Hub.AUTHORITY
                exported = true
                applicationInfo = this@installed.applicationInfo
            })
        })
        Robolectric.buildContentProvider(PretendHub::class.java).create(Hub.AUTHORITY)
    }

    /** What the launcher does when it comes back in front, until [done]. */
    private fun back(done: () -> Boolean) {
        screen.runOnUiThread {
            app.askLook()
            app.updates.askRelay()
        }
        screen.waitUntil(10_000, done)
        screen.waitForIdle()
    }

    private fun open(topic: Topic) {
        screen.runOnUiThread { screen.activity.shell!!.openSettings(topic) }
        screen.waitForIdle()
    }

    private fun give(method: String, text: String? = null): Bundle {
        if (text != null) file.writeText(text)
        val mode = if (text != null) ParcelFileDescriptor.MODE_READ_ONLY else ParcelFileDescriptor.MODE_WRITE_ONLY or ParcelFileDescriptor.MODE_CREATE or ParcelFileDescriptor.MODE_TRUNCATE
        return ParcelFileDescriptor.open(file, mode).use { link.call(method, null, Bundle().apply { putParcelable("file", it) }) }
    }

    @Test
    fun strangersAreSentAway() {
        assertTrue(link.call("hello", null, null).getBoolean("ok"))
        ShadowBinder.setCallingUid(12345)
        for (method in listOf("hello", "status", "export", "restore")) assertThrows(SecurityException::class.java) { link.call(method, null, null) }
    }

    @Test
    fun saysWhatWouldBeCut() {
        assertTrue(link.call("may_install", null, null).getBoolean("ok"))
        app.addingWidget = true
        assertEquals("un widget est en train d’être ajouté", link.call("may_install", null, null).getString("message"))
        app.addingWidget = false
    }

    @Test
    fun itsStateSaysNothingPersonal() {
        app.store.edit { it.copy(names = mapOf("a/b" to "Secret"), iconPack = "un.pack") }
        val lines = link.call("status", null, null).getStringArray("lines")!!.toList()
        assertEquals(listOf("Édition", "Accueil par défaut", "Autorisations"), lines.map { it.substringBefore(" : ") })
        assertFalse(lines.any { "Secret" in it || "pack" in it })
    }

    @Test
    fun settingsGoAndComeBack() {
        app.store.edit { it.copy(style = LookStyle.INK, gestures = mapOf(HomeGesture.UP to Action.SEARCH)) }
        assertTrue(give("export").getBoolean("ok"))
        val saved = file.readText()
        app.store.edit { it.copy(style = LookStyle.WALLPAPER, gestures = emptyMap()) }
        assertTrue(give("restore", saved).getBoolean("ok"))
        assertEquals(LookStyle.INK, app.store.config.value.style)
        assertEquals(Action.SEARCH, app.store.config.value.gesture(HomeGesture.UP))
        assertEquals("already on the disk", LookStyle.INK, ConfigStore(app, CoroutineScope(Job())).config.value.style)
    }

    @Test
    fun anotherFileChangesNothing() {
        app.store.edit { it.copy(style = LookStyle.INK) }
        val before = app.store.config.value
        for (text in listOf("", "{}", "[]", "du texte", "{\"theme\":\"homes\"}", "{\"homes\":3}")) assertFalse(text, give("restore", text).getBoolean("ok"))
        assertEquals(before, app.store.config.value)
    }

    @Test
    fun aLauncherNeverOpenedHasABackupToo() {
        app.store.edit { Config() }
        assertTrue(app.store.restore(app.store.export()))
    }

    @Test
    fun coreTakesCareOfTheUpdates() {
        app.updates.choose(UpdateMode.OFF)
        core()
        PretendHub.relay = true
        back { app.updates.state.value.relayed }
        open(Topic.UPDATES)
        screen.onNodeWithText("Sindry Core s’occupe des mises à jour", substring = true).assertExists()
        screen.onNodeWithText("Ouvrir Sindry Core").assertExists()
        for (gone in listOf("Automatique", "Vérifier maintenant")) screen.onAllNodesWithText(gone).fetchSemanticsNodes().let { assertTrue(gone, it.isEmpty()) }
        shadowOf(app.packageManager).deletePackage(Hub.CORE)
        back { !app.updates.state.value.relayed }
        screen.onNodeWithText("Vérifier maintenant").assertExists()
        assertEquals(UpdateMode.OFF, app.updates.state.value.mode)
    }

    @Test
    fun aFalseCoreIsNotListenedTo() {
        core()
        PretendHub.relay = true
        PretendHub.style = "INK"
        back { app.updates.state.value.relayed && app.shared.value != null }
        Signed.core = false
        back { !app.updates.state.value.relayed && app.shared.value == null }
        assertFalse(Hub.relays(app))
        assertNull(Hub.look(app))
    }

    private fun changed() {
        val apps = app.getSystemService(LauncherApps::class.java)
        screen.runOnUiThread { shadowOf(apps).notifyPackageAdded(Hub.CORE) }
    }

    @Test
    fun aCoreInstalledLaterIsHeard() {
        val watchers = { shadowOf(app.contentResolver).getContentObservers(Hub.style).size }
        assertEquals(0, watchers())
        core()
        PretendHub.relay = true
        PretendHub.style = "INK"
        changed()
        screen.waitUntil(10_000) { app.updates.state.value.relayed && app.shared.value?.style == LookStyle.INK }
        changed()
        screen.waitForIdle()
        assertEquals("only one", 1, watchers())
        PretendHub.style = "WALLPAPER"
        app.contentResolver.notifyChange(Hub.style, null)
        screen.waitUntil(10_000) { app.shared.value?.style == LookStyle.WALLPAPER }
        shadowOf(app.packageManager).deletePackage(Hub.CORE)
        changed()
        screen.waitUntil(10_000) { !app.updates.state.value.relayed && app.shared.value == null }
    }

    @Test
    fun comingHomeSeldomAsks() {
        core()
        PretendHub.style = "INK"
        back { app.shared.value != null }
        val before = PretendHub.looks
        fun home() {
            screen.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
            screen.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        }
        repeat(3) { home() }
        Thread.sleep(300)
        assertEquals(before, PretendHub.looks)
        ShadowSystemClock.advanceBy(Duration.ofMinutes(31))
        home()
        screen.waitUntil(10_000) { PretendHub.looks == before + 1 }
        open(Topic.LOOK)
        screen.waitUntil(10_000) { PretendHub.looks == before + 2 }
    }

    @Test
    fun coreGivesTheLook() {
        app.store.edit { it.copy(style = LookStyle.INK) }
        core()
        PretendHub.style = "WALLPAPER"
        PretendHub.color = 5
        back { app.shared.value == SharedLook(LookStyle.WALLPAPER, 5) }
        assertEquals("there for the next first screen", SharedLook(LookStyle.WALLPAPER, 5), SharedLook.of(Hub.looked(app)))
        open(Topic.LOOK)
        screen.onNodeWithText("Ouvrir Sindry Core").assertExists()
        screen.onNodeWithText("Masquer les barres d’Android").assertExists()
        screen.onAllNodesWithText("Verre flouté").fetchSemanticsNodes().let { assertTrue(it.isEmpty()) }
        PretendHub.style = "INCONNU"
        back { app.shared.value == null }
        assertEquals(LookStyle.INK, app.store.config.value.style)
        screen.onNodeWithText("Verre flouté").assertExists()
        assertNull(app.shared.value)
    }
}
