package io.github.burnout293.launcher

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.Bitmap
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.icons.IconPacks
import io.github.burnout293.launcher.icons.PackCatalogue
import io.github.burnout293.launcher.icons.SindryPack
import io.github.burnout293.launcher.ui.IconPicker
import io.github.burnout293.launcher.ui.LocalApp
import io.github.burnout293.launcher.ui.LocalShell
import io.github.burnout293.launcher.ui.PackChoice
import io.github.burnout293.launcher.ui.Topic
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** Choosing an icon of Sindry Icon Pack, on the real screens. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = LauncherApp::class, sdk = [34], qualifiers = "fr-w411dp-h891dp-xhdpi", shadows = [WithPack::class])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class PickerTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()
    private val app get() = screen.activity.application as LauncherApp

    @Before
    fun prepare() {
        WithPack.there = true
        screen.runOnUiThread { app.store.edit { Config(welcomed = true) } }
    }

    private fun shows(text: String) = screen.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    /** With JAVA_TOOL_OPTIONS=-Dshots=folder, keeps a picture of the screen. */
    private fun shot(name: String) = System.getProperty("shots")?.let { folder ->
        File(folder, "$name.png").outputStream().use { screen.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun searchedByMeaningAndBrowsedByCategory() {
        val icons = (1..20).map { "chosen\tmaison\tMaison $it\tmaison house\t\tx".replaceFirst("chosen", if (it == 1) "chosen" else "house_$it") } +
            listOf("exact\tpapiers\tCarte\tcarte identite identity cni\t\tx", "other\tapplis\tMon appli\tappli identity\t\tx")
        val catalogue = PackCatalogue.sindry(icons.asSequence(), sequenceOf("papiers\tPapiers", "maison\tMaison", "applis\tApplis"))
        val pack = PackChoice(IconPacks.open(app, SindryPack.PACKAGE)!!, catalogue)
        var picked = ""
        screen.runOnUiThread {
            val shell = screen.activity.shell!!
            screen.activity.setContent {
                CompositionLocalProvider(LocalApp provides app, LocalShell provides shell) {
                    Box(Modifier.fillMaxSize().background(Color(0xFF1B202D)).padding(18.dp)) { IconPicker("Maison", sindry = pack, onPick = { picked = it }) }
                }
            }
        }
        screen.waitUntil(10_000) { shows("Sindry") }
        screen.onNodeWithText("Sindry").performClick()
        screen.waitUntil(10_000) { shows("Papiers (1)") }
        shot("categories")
        screen.onNodeWithText("Tout voir").performScrollTo().performClick()
        screen.waitUntil(10_000) { !shows("Papiers (1)") }
        assertTrue(shows("Maison (20)"))
        screen.onNodeWithContentDescription("Maison 20").assertExists()
        screen.onNodeWithText("Toutes les catégories").performClick()
        screen.waitUntil(10_000) { shows("Papiers (1)") }
        screen.onNode(hasSetTextAction()).performTextInput("identité")
        screen.waitUntil(10_000) { !shows("Papiers (1)") && shows("Sindry (2)") }
        shot("search")
        screen.onNodeWithContentDescription("Carte").performClick()
        assertEquals("pack:${SindryPack.PACKAGE}/exact", picked)
    }

    @Test
    fun theDateIsLookedAtWhileTheLauncherIsShown() {
        app.shown.complete(Unit)
        app.icons
        screen.waitForIdle()
        var asked = 0
        app.icons.today = { asked++; 1 }
        for (action in listOf(Intent.ACTION_DATE_CHANGED, Intent.ACTION_TIME_CHANGED, Intent.ACTION_TIMEZONE_CHANGED)) {
            val before = asked
            app.sendBroadcast(Intent(action))
            screen.waitForIdle()
            assertTrue(action, asked > before)
        }
        screen.activityRule.scenario.moveToState(Lifecycle.State.CREATED)
        val hidden = asked
        app.sendBroadcast(Intent(Intent.ACTION_DATE_CHANGED))
        assertEquals("nothing while it is hidden", hidden, asked)
        screen.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertTrue("coming back", asked > hidden)
    }

    @Test
    fun thePackIsOnlyProposedWhileItIsNotThere() {
        screen.runOnUiThread { screen.activity.shell!!.openSettings(Topic.ICONS) }
        screen.waitForIdle()
        screen.onNodeWithText("Sindry Icon Pack n’est pas installé").performScrollTo().assertExists()
        shot("offer")
        shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = SindryPack.PACKAGE
            applicationInfo = ApplicationInfo().apply { packageName = SindryPack.PACKAGE }
        })
        screen.runOnUiThread { screen.activity.returns.value++ }
        screen.waitForIdle()
        assertTrue(!shows("Sindry Icon Pack n’est pas installé"))
    }
}
