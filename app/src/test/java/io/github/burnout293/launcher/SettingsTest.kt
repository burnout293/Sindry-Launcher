package io.github.burnout293.launcher

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import io.github.burnout293.launcher.data.BadgeMode
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.IconLook
import io.github.burnout293.launcher.data.PackStyle
import io.github.burnout293.launcher.icons.SindryPack
import org.robolectric.Shadows.shadowOf
import io.github.burnout293.launcher.data.Engine
import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.data.IconShape
import io.github.burnout293.launcher.data.LookStyle
import io.github.burnout293.launcher.data.Uncovered
import io.github.burnout293.launcher.ui.ByCore
import io.github.burnout293.launcher.ui.Part
import io.github.burnout293.launcher.ui.Topic
import io.github.burnout293.launcher.ui.findSettings
import io.github.burnout293.launcher.update.UpdateMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The settings: their pages, really opened, and their search. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = LauncherApp::class, sdk = [34], qualifiers = "fr-w411dp-h891dp-xhdpi")
class SettingsTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val app get() = screen.activity.application as LauncherApp
    private val shell get() = screen.activity.shell!!
    private val config get() = app.store.config.value

    private fun find(query: String, config: Config = Config()) = findSettings(query, screen.activity.resources, config)

    private fun open(topic: Topic? = null) {
        screen.runOnUiThread { shell.openSettings(topic) }
        screen.waitForIdle()
    }

    /** Touches a line, a switch or a choice, wherever it is on the page. The launcher is still there behind: last is on top. */
    private fun touch(text: String) {
        screen.onAllNodesWithText(text).onLast().performScrollTo().performClick()
        screen.waitForIdle()
    }

    @Before
    fun welcomed() {
        screen.runOnUiThread {
            app.store.edit { Config(welcomed = true) }
            shell.home()
        }
    }

    @Test
    fun everyPageOpensFromTheList() {
        open()
        for (topic in Topic.entries) {
            val name = screen.activity.getString(topic.title)
            touch(name)
            assertEquals(topic, shell.topic)
            screen.onNodeWithText("Chercher un réglage").assertDoesNotExist()
            for (part in topic.parts(config)) {
                if (part.title == topic.title) continue
                val heading = SemanticsMatcher("heading") { it.config.getOrNull(SemanticsProperties.Heading) != null }
                screen.onNode(hasText(screen.activity.getString(part.title)) and heading).performScrollTo().assertIsDisplayed()
            }
            screen.onNodeWithContentDescription("Retour").performClick()
            screen.waitForIdle()
            assertNull(shell.topic)
            assertTrue(shell.settings)
        }
    }

    @Test
    fun everySettingIsStillThere() {
        open(Topic.HOME)
        touch("Fleur")
        assertEquals(HomeLayout.FLOWER, config.layout)
        screen.onNode(hasText("Fleur") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).assertIsSelected()

        open(Topic.GESTURES)
        touch("Repères autour des icônes à glisser")
        assertFalse(config.swipeMarks)

        open(Topic.ICONS)
        touch("D’origine")
        touch("Goutte")
        touch("Nombre")
        assertEquals(Uncovered.ORIGINAL, config.uncovered)
        assertEquals(IconShape.DROP, config.shape)
        assertEquals(BadgeMode.COUNT, config.badges)

        open(Topic.SEARCH)
        for (name in listOf("Applications et raccourcis", "Calculs", "Réglages du téléphone", "Contacts", "Ouvrir le clavier avec la page")) touch(name)
        config.search.run { assertEquals(listOf(false, false, false, false, false), listOf(apps, calculator, system, contacts, openKeyboard)) }
        screen.onNodeWithText("Appeler sans passer par le clavier du téléphone").assertDoesNotExist()
        touch("DuckDuckGo")
        assertEquals(Engine.DUCKDUCKGO, config.search.engine)
        touch("Suggestions pendant la frappe (ce que tu tapes est envoyé à DuckDuckGo)")
        assertFalse(config.search.suggestions)
        touch("Web")
        assertFalse(config.search.web)
        screen.onNodeWithText("Moteur de recherche").assertDoesNotExist()

        open(Topic.NEWS)
        touch("Page d’actualités à gauche")
        assertFalse(config.news)

        open(Topic.LOOK)
        touch("Encre")
        assertEquals(LookStyle.INK, config.style)
        touch("Masquer les barres d’Android")
        assertTrue(config.immersive)

        open(Topic.UPDATES)
        touch("Automatique")
        assertEquals(UpdateMode.AUTO, app.updates.state.value.mode)
        touch("Utiliser les données mobiles")
        assertTrue(app.updates.state.value.mobile)
        screen.onNodeWithText("Utiliser les données mobiles").assertIsOn()
        for (text in listOf("Vérifier maintenant", "Donner mon accord")) screen.onNodeWithText(text).assertExists()

        open(Topic.BACKUP)
        for (text in listOf("Exporter", "Restaurer")) screen.onNodeWithText(text).assertExists()
        open(Topic.APPS)
        for (text in listOf("Modifier les catégories", "Voir (0)")) screen.onNodeWithText(text).assertExists()
    }

    @Test
    fun theSearchOpensThePageWhereTheSettingIs() {
        open()
        screen.onNodeWithText("Chercher un réglage").performClick()
        screen.waitForIdle()
        screen.onAllNodes(hasSetTextAction()).onLast().performTextInput("pastilles")
        screen.waitForIdle()
        touch("Pastilles de notification")
        assertEquals(Topic.ICONS, shell.topic)
        assertNull(shell.goal)
        screen.onAllNodesWithText("Pastilles de notification").onLast().assertIsDisplayed()

        // Back: the page, the settings, then the home screen.
        screen.runOnUiThread { shell.back() }
        assertNull(shell.topic)
        assertTrue(shell.settings)
        screen.runOnUiThread { shell.back() }
        assertFalse(shell.settings)
    }

    @Test
    fun updatesOpenAtTheirPage() {
        open(Topic.ICONS)
        screen.runOnUiThread { shell.openUpdates() }
        screen.waitForIdle()
        screen.onNodeWithText("Vérifier maintenant").assertExists()
        // The next visit starts from the list again.
        screen.runOnUiThread { shell.home() }
        open()
        assertNull(shell.topic)
    }

    @Test
    fun searchForgivesAccentsCapitalsAndHyphens() {
        for (query in listOf("icône", "ICONE", " icone ")) assertEquals(query, Topic.ICONS, find(query).first().topic)
        assertEquals(Part.UPDATE_MODE, find("wifi").first().part)
        assertEquals(find("wifi"), find("Wi-Fi"))
        assertEquals(Topic.HOME, find("fond d'écran").first().topic)
        assertEquals("Masquer les barres d’Android", find("barres masquer").first().text)
        assertTrue(find("zzz").isEmpty())
        assertTrue(find("  ").isEmpty())
    }

    @Test
    fun searchPutsNamesBeforeExplanations() {
        val found = find("recherche")
        assertEquals(Topic.SEARCH, found[0].topic)
        assertEquals("Recherche", found[0].text)
        assertEquals("Moteur de recherche", found[1].text)
        assertTrue(found.any { it.part == Part.HIDDEN })
        assertEquals("Encre", find("bleu nuit").single().text)
        assertEquals(found.size, found.distinctBy { it.topic to it.text }.size)
    }

    @Test
    fun searchKnowsEveryPartAndSetting() {
        for (topic in Topic.entries) for (part in topic.parts(Config())) {
            val names = part.settings.map { it.first }.filter { it != R.string.suggestions } + part.title
            for (name in names) screen.activity.getString(name).let { text -> assertTrue("$text, $part", find(text).any { it.topic == topic }) }
        }
        // What is not on the page now cannot be found either.
        assertTrue(find("suggestions", Config().run { copy(search = search.copy(web = false)) }).none { it.part == Part.WEB })
    }

    @Test
    fun eachPartIsOnOnePage() = assertEquals(Part.entries.toSet(), (Topic.entries.flatMap { it.parts(Config()) }.also { assertEquals(it.size, it.toSet().size) } + Topic.entries.flatMap { it.parts(Config(packStyle = PackStyle(IconLook(), 1)), ByCore(updates = true, look = true)) }).toSet())

    @Test
    fun theAtelierIsOnlyOfferedWhenThePackKeepsTheStyle() {
        assertTrue(find("atelier").none { it.part == Part.ATELIER })
        assertEquals(Topic.ICONS, find("atelier", Config(packStyle = PackStyle(IconLook(), 1))).first { it.part == Part.ATELIER }.topic)
        screen.runOnUiThread { app.store.edit { it.copy(packStyle = PackStyle(IconLook(), 1)) } }
        val pack = android.content.ComponentName(SindryPack.PACKAGE, "Main")
        shadowOf(app.packageManager).run {
            addActivityIfNotPresent(pack)
            addIntentFilterForActivity(pack, android.content.IntentFilter(android.content.Intent.ACTION_MAIN).apply { addCategory(android.content.Intent.CATEGORY_LAUNCHER) })
        }
        open(Topic.ICONS)
        touch("Ouvrir l’Atelier")
        val sent = shadowOf(app).nextStartedActivity
        assertEquals(SindryPack.PACKAGE to "atelier", sent.component!!.packageName to sent.getStringExtra("page"))
    }

    @Test
    fun withoutCoreNothingSpeaksOfIt() = assertTrue(find("Core").all { it.part == Part.UPDATE_NEWS })
}
