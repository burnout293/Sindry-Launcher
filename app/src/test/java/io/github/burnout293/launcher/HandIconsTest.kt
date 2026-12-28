package io.github.burnout293.launcher

import android.content.Intent
import android.content.IntentFilter
import android.content.ComponentName
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.data.Action
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.Direction
import io.github.burnout293.launcher.data.HomeItem
import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.data.HomePlan
import io.github.burnout293.launcher.data.ItemKind
import io.github.burnout293.launcher.ui.Part
import io.github.burnout293.launcher.ui.Sheet
import io.github.burnout293.launcher.ui.Topic
import io.github.burnout293.launcher.ui.findSettings
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

private const val NEW = "a.pack"

/** The icons chosen one by one, and how they go back to the pack. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = LauncherApp::class, sdk = [34], qualifiers = "fr-w411dp-h891dp-xhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class HandIconsTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val app get() = screen.activity.application as LauncherApp
    private val shell get() = screen.activity.shell!!
    private val config get() = app.store.config.value

    private val chosen = mapOf("a.a/a.a.Main" to "pack:old.pack/x", "b.b/b.b.Main" to "original", "gone/gone.Main" to "gray")

    /** Everything else that the user may have set for these apps. */
    private val full = Config(
        welcomed = true, layout = HomeLayout.GRID, iconPack = "old.pack", iconOverrides = chosen, hidden = setOf("c.c/c.c.Main"), sorted = mapOf("a.a/a.a.Main" to listOf("google")),
        swipes = mapOf("a.a/a.a.Main" to mapOf(Direction.UP to Action.DRAWER)), homes = mapOf(HomeLayout.GRID to HomePlan(listOf(HomeItem(ItemKind.APP, "a.a/a.a.Main", .2f, .4f)))),
    ).withName("a.a/a.a.Main", "Le mien", "a.a")

    @Before
    fun prepare() {
        val apps = listOf("a.a", "b.b", "c.c").map { entry(app, it) }
        screen.waitUntil(10_000) { app.apps.apps.value != null }
        // Where the launcher keeps what Android told it, before the names that the user chose.
        @Suppress("UNCHECKED_CAST")
        (app.apps.javaClass.getDeclaredField("found").apply { isAccessible = true }.get(app.apps) as MutableStateFlow<List<AppEntry>?>).value = apps
        screen.waitUntil(10_000) { app.apps.apps.value?.size == 3 }
        shadowOf(app.packageManager).run {
            val theme = ComponentName(NEW, "$NEW.Theme")
            addActivityIfNotPresent(theme)
            addIntentFilterForActivity(theme, IntentFilter("org.adw.launcher.THEMES").apply { addCategory(Intent.CATEGORY_DEFAULT) })
        }
        put(full)
    }

    private fun put(config: Config) {
        screen.runOnUiThread {
            app.store.edit { config }
            shell.openSettings(Topic.ICONS)
        }
        screen.waitForIdle()
    }

    private fun touch(text: String) {
        screen.onAllNodesWithText(text).onLast().performClick()
        screen.waitForIdle()
    }

    private fun undo() {
        screen.onNodeWithText("Annuler").performClick()
        screen.waitForIdle()
    }

    private fun changePack(name: String) {
        screen.runOnUiThread { shell.show(Sheet.Packs) }
        screen.waitUntil(10_000) { screen.onAllNodesWithText(name).fetchSemanticsNodes().isNotEmpty() }
        touch(name)
    }

    @Test
    fun allOfThemThenUndo() {
        screen.onNodeWithText("2 icônes").performScrollTo().performClick()
        screen.waitForIdle()
        screen.waitUntil(10_000) { screen.onAllNodesWithText("Pack désinstallé").fetchSemanticsNodes().isNotEmpty() }
        touch("Tout remettre au pack")
        assertEquals("nothing else moved", full.copy(iconOverrides = emptyMap()), config)
        assertTrue(shell.sheets.isEmpty())
        screen.onNodeWithText("Aucune pour l’instant : toutes tes icônes suivent le réglage commun.").assertExists()
        undo()
        assertEquals(full, config)
    }

    @Test
    fun onlyOneThenUndo() {
        screen.runOnUiThread { shell.show(Sheet.HandIcons) }
        screen.waitForIdle()
        screen.onNodeWithContentDescription("Remettre b.b au pack").performClick()
        screen.waitForIdle()
        assertEquals(full.copy(iconOverrides = chosen - "b.b/b.b.Main"), config)
        undo()
        assertEquals(full, config)
    }

    @Test
    fun anIconChosenBeforeUndoStays() {
        screen.runOnUiThread { shell.show(Sheet.HandIcons) }
        screen.waitForIdle()
        touch("Tout remettre au pack")
        app.store.edit { it.copy(iconOverrides = mapOf("a.a/a.a.Main" to "white")) }
        undo()
        assertEquals(chosen + ("a.a/a.a.Main" to "white"), config.iconOverrides)
    }

    @Test
    fun aNewPackAsksAndFollowsTheAnswer() {
        changePack(NEW)
        val after = full.copy(iconPack = NEW)
        assertEquals("nothing without an answer", after, config)
        screen.onNodeWithText("2 icônes choisies à la main gardent leur dessin.").assertExists()
        touch("Les garder")
        assertEquals(after, config)
        assertTrue(shell.sheets.isEmpty())

        put(full)
        changePack(NEW)
        touch("Passer au nouveau pack")
        assertEquals(after.copy(iconOverrides = emptyMap()), config)
        undo()
        assertEquals("the new pack stays", after, config)
    }

    @Test
    fun noQuestionWhenThereIsNothingToAsk() {
        // One icon of an app that left does not count: the user could not see it.
        put(full.copy(iconOverrides = mapOf("gone/gone.Main" to "gray")))
        changePack(NEW)
        assertEquals(NEW, config.iconPack)
        assertTrue(shell.sheets.isEmpty())
        // The same pack again.
        put(full)
        changePack(NEW)
        screen.runOnUiThread { shell.sheets.clear() }
        changePack(NEW)
        assertTrue(shell.sheets.isEmpty())
    }

    @Test
    fun foundByTheSearch() {
        for (word in listOf("réinitialiser", "remettre", "personnalisé")) assertTrue(word, findSettings(word, screen.activity.resources, config).any { it.part == Part.HAND })
    }
}
