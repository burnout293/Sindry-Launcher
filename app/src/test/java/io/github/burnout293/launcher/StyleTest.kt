package io.github.burnout293.launcher

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.core.graphics.createBitmap
import androidx.test.core.app.ApplicationProvider
import io.github.burnout293.launcher.data.Colored
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.Fill
import io.github.burnout293.launcher.data.HomeItem
import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.data.HomePlan
import io.github.burnout293.launcher.data.IconShape
import io.github.burnout293.launcher.data.IconStyle
import io.github.burnout293.launcher.data.Ink
import io.github.burnout293.launcher.data.ItemKind
import io.github.burnout293.launcher.data.ReadyStyle
import io.github.burnout293.launcher.data.keepStyle
import io.github.burnout293.launcher.data.renameStyle
import io.github.burnout293.launcher.home.Homes
import io.github.burnout293.launcher.home.IconFit
import io.github.burnout293.launcher.icons.IconPaint
import io.github.burnout293.launcher.icons.LineVector
import io.github.burnout293.launcher.icons.SindryPack
import io.github.burnout293.launcher.ui.IconMotion
import io.github.burnout293.launcher.ui.Sheet
import io.github.burnout293.launcher.ui.Topic
import io.github.burnout293.launcher.ui.rememberIconMotion
import io.github.burnout293.launcher.ui.stepped
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config as Setup
import org.robolectric.annotation.GraphicsMode

private const val BLUE = 0xFF2F6BFF.toInt()

/** The colours themselves. */
@RunWith(RobolectricTestRunner::class)
@Setup(application = LauncherApp::class, sdk = [34], shadows = [WithPack::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class IconPaintTest {
    private val app = ApplicationProvider.getApplicationContext<LauncherApp>()

    /** A logo: a disc of [ground] with a mark of [mark] in the middle. */
    private fun logo(ground: Int, mark: Int, size: Int = 92): Bitmap = createBitmap(size, size).also {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        Canvas(it).run {
            drawCircle(size / 2f, size / 2f, size * .43f, paint.apply { color = ground })
            drawRect(size * .4f, size * .3f, size * .6f, size * .7f, paint.apply { color = mark })
        }
    }

    private fun hue(color: Int) = FloatArray(3).also { Color.colorToHSV(color, it) }

    private fun apart(a: Float, b: Float) = abs((a - b + 540) % 360 - 180)

    private fun paint(style: IconStyle, picture: Bitmap, shape: IconShape = IconShape.NONE) = IconPaint(style, shape, style.color, style.second).paint(picture)

    private fun Bitmap.at(x: Float, y: Float) = getPixel((width * x).toInt(), (height * y).toInt())

    private val tint = IconStyle(ink = Ink.ONE, color = BLUE, colored = Colored.TINT, shadow = false)

    @Test
    fun redBecomesBlueAndNothingInBetween() {
        val wanted = hue(BLUE)[0]
        for (ground in listOf(0xFFE53935, 0xFFFF0000, 0xFF8B0000, 0xFFFF8A80, 0xFFFFC107, 0xFF2E7D32).map { it.toInt() }) for (mark in listOf(Color.WHITE, Color.BLACK, 0xFFFFEB3B.toInt())) {
            val icon = paint(tint, logo(ground, mark)).icon.asAndroidBitmap()
            var seen = 0
            for (x in 0 until icon.width) for (y in 0 until icon.height) {
                val pixel = icon.getPixel(x, y)
                if (Color.alpha(pixel) < 200) continue
                val (h, s, v) = hue(pixel)
                if (s < .1f || v < .1f) continue
                seen++
                assertTrue("%08x gives %08x".format(ground, pixel), apart(h, wanted) < 4)
            }
            assertTrue(seen > 1000)
        }
    }

    @Test
    fun lightAndDarkStay() {
        val icon = paint(tint, logo(0xFFE53935.toInt(), Color.WHITE)).icon.asAndroidBitmap()
        assertTrue(IconPaint.bright(icon.at(.5f, .5f)) > IconPaint.bright(icon.at(.2f, .5f)) + .2f)
    }

    @Test
    fun aVeryDarkIconIsNotBlackAndAVeryPaleOneIsNotWhite() {
        val plain = IconPaint.bright(BLUE)
        for (ground in listOf(0xFF000000, 0xFF0A0A0A, 0xFF101418, 0xFFFAFAFA, 0xFFF0F4FF).map { it.toInt() }) {
            val icon = paint(tint, logo(ground, if (IconPaint.bright(ground) < .5f) 0xFF303030.toInt() else 0xFFE0E0E0.toInt())).icon.asAndroidBitmap()
            val (h, s, v) = hue(icon.at(.2f, .5f))
            assertTrue("%08x".format(ground), apart(h, hue(BLUE)[0]) < 4 && s > .3f && v > .5f)
            assertTrue(IconPaint.bright(icon.at(.2f, .5f)) > plain * .6f)
        }
    }

    @Test
    fun theOtherWaysToTreatColours() {
        val logo = logo(Color.RED, Color.WHITE)
        val kept = paint(tint.copy(colored = Colored.KEEP), logo).icon.asAndroidBitmap()
        assertTrue(kept.sameAs(logo))
        val flat = paint(tint.copy(colored = Colored.FLAT), logo).icon.asAndroidBitmap()
        assertEquals(BLUE, flat.at(.5f, .5f))
        assertEquals(BLUE, flat.at(.2f, .5f))
        // Line icons are not "already in colours", whatever that choice is.
        for (way in Colored.entries) assertEquals(BLUE, paint(tint.copy(colored = way), logo(Color.WHITE, Color.WHITE)).icon.asAndroidBitmap().at(.5f, .5f))
    }

    @Test
    fun aMovingGradientIsTheStillOneInTwoParts() {
        val style = tint.copy(ink = Ink.GRADIENT, second = 0xFFFFC42E.toInt())
        for (picture in listOf(logo(Color.RED, Color.WHITE), logo(Color.WHITE, Color.WHITE))) {
            val still = paint(style, picture)
            assertNull(still.mask)
            val moving = paint(style.copy(flow = true), picture)
            assertEquals(picture.width, moving.mask!!.width)
            assertEquals(moving.colored, moving.added)
        }
    }

    @Test
    fun aSolidShapeIsReadable() {
        for (color in listOf(Color.WHITE, 0xFFFFC42E.toInt(), 0xFF16202B.toInt(), BLUE)) {
            val ink = paint(tint.copy(color = color, fill = Fill.SOLID), logo(Color.WHITE, Color.WHITE), IconShape.ROUND).icon.asAndroidBitmap().at(.5f, .5f)
            assertTrue(abs(IconPaint.bright(ink) - IconPaint.bright(color)) > .4f)
        }
    }

    @Test
    fun theColourOfAnApp() {
        assertTrue(apart(hue(IconPaint.dominant(logo(0xFFE53935.toInt(), Color.WHITE)))[0], hue(0xFFE53935.toInt())[0]) < 6)
        // Too dark to be read: lighter, but the same hue.
        val navy = 0xFF0B1E6B.toInt()
        assertTrue(IconPaint.bright(IconPaint.legible(navy)) > .5f)
        assertTrue(apart(hue(IconPaint.legible(navy))[0], hue(navy)[0]) < 4)
        assertEquals(0f, hue(IconPaint.dominant(logo(Color.GRAY, Color.WHITE)))[1])
    }

    @Test
    fun theColoursOfTheWallpaperAreReadOverIt() {
        val some = listOf(0xFF224466.toInt(), 0xFFAA3322.toInt(), 0xFFEEEEEE.toInt())
        assertTrue(IconPaint.over(some, light = false).all { IconPaint.bright(it) > .6f })
        assertTrue(IconPaint.over(some, light = true).all { IconPaint.bright(it) < .45f })
    }

    @Test
    fun linesGetThickerAndThinner() {
        fun covered(stroke: Float): Int {
            val lines = LineVector.read(app.resources, R.drawable.g_x, Color.BLACK)!!
            val bitmap = createBitmap(96, 96).also { lines.draw(Canvas(it), 96f, stroke, 1.5f) }
            return IntArray(96 * 96).also { bitmap.getPixels(it, 0, 96, 0, 0, 96, 96) }.sumOf { Color.alpha(it) }
        }
        val usual = covered(1.5f)
        assertEquals(2f, covered(3f) / usual.toFloat(), .15f)
        assertEquals(.5f, covered(.75f) / usual.toFloat(), .08f)
        assertNull("anything else is left to Android", LineVector.read(app.resources, R.drawable.g_x))
    }

    @Test
    fun nothingChangesUntilTheUserTouchesAStyle() = runBlocking {
        WithPack.there = true
        val old = """{"layout":"FRAME","shape":"DROP","iconPack":"${SindryPack.PACKAGE}","iconOverrides":{"a.a/a.a.Main":"white"},"homes":{},"welcomed":true}"""
        assertTrue(app.store.restore(old))
        val config = app.store.config.value
        assertEquals(IconStyle(), config.iconStyle)
        assertEquals(IconShape.DROP, config.shape)
        val one = entry(app, "a.a")
        val usual = app.icons.load(one, config)
        assertNull(usual.halo)
        assertNull(usual.mask)
        // The path that every other style takes gives the same picture when nothing is asked of it.
        val other = app.icons.load(one, config.copy(iconStyle = IconStyle(color = BLUE)))
        assertFalse(usual === other)
        assertTrue(usual.icon.asAndroidBitmap().sameAs(other.icon.asAndroidBitmap()))
        // What is not drawn in the picture does not draw it again.
        for (same in listOf(IconStyle(opacity = 50), IconStyle(bounce = true), IconStyle(fill = Fill.GLASS))) assertTrue(usual === app.icons.load(one, config.copy(iconStyle = same)))
    }

    @Test
    fun iconsChosenByHandFollowTheStyle() = runBlocking {
        val config = Config(iconOverrides = mapOf("a.a/a.a.Main" to "original"), iconStyle = tint)
        val icon = app.icons.load(entry(app, "a.a"), config)
        assertTrue(icon.colored)
        assertFalse(icon.icon.asAndroidBitmap().sameAs(app.icons.load(entry(app, "a.a"), config.copy(iconStyle = IconStyle())).icon.asAndroidBitmap()))
        assertEquals(icon.icon.width * 3 / 2f, app.icons.load(entry(app, "a.a"), config.copy(iconStyle = tint.copy(size = 150))).icon.width.toFloat(), 1f)
    }

    @Test
    fun aStyleIsKeptAndComesBackWithABackup() {
        val gold = ReadyStyle.GOLD.on(Config(welcomed = true)).keepStyle("s1", "  Le mien ")
        app.store.edit { gold }
        val text = app.store.export()
        app.store.edit { Config() }
        assertTrue(app.store.restore(text))
        val back = app.store.config.value
        assertEquals(gold.iconStyle, back.iconStyle)
        assertEquals("Le mien", back.myStyles.single().name)
        assertEquals(gold.iconStyle to IconShape.ROUND, back.myStyles.single().run { style to shape })
        assertEquals("Autre", back.renameStyle("s1", "Autre").myStyles.single().name)
        assertEquals("an empty name changes nothing", back, back.renameStyle("s1", " "))
        // The same name again: the old one is replaced.
        val twice = ReadyStyle.NEON.on(back).keepStyle("s2", "le mien")
        assertEquals(ReadyStyle.NEON.style.copy(colored = twice.iconStyle.colored), twice.myStyles.single().style)
    }

    @Test
    fun aBackupCannotHideTheIcons() {
        assertTrue(app.store.restore("""{"homes":{},"iconStyle":{"size":9000,"stroke":-4,"opacity":0,"glow":99,"color":255,"ink":"FUTURE"}}"""))
        assertEquals(IconStyle(size = 160, stroke = .75f, opacity = 30, glow = 10, color = 0xFF0000FF.toInt()), app.store.config.value.iconStyle)
    }

    /** Written by hand, or by a version with other limits. */
    @Test
    fun theFileOfTheLauncherIsBroughtBackWithinItsLimits() {
        java.io.File(app.filesDir, "launcher.json").writeText("""{"homes":{},"iconStyle":{"glow":100,"halo":true},"myStyles":[{"id":"a","name":"A","style":{"size":900}}],"ownStyle":{"style":{"opacity":1}}}""")
        val config = io.github.burnout293.launcher.data.ConfigStore(app, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Job())).config.value
        assertEquals(listOf(10, 160, 30), listOf(config.iconStyle.glow, config.myStyles.single().style.size, config.ownStyle!!.style.opacity))
    }

    @Test
    fun iconsNeverTouchEachOther() {
        fun items(count: Int) = (1..count).map { HomeItem(ItemKind.APP, "app$it") }
        for (layout in HomeLayout.entries - HomeLayout.MINIMAL) for (width in listOf(320f, 360f, 411f, 600f)) for (shape in IconShape.entries) {
            val height = width * 2.1f
            val plan = if (layout == HomeLayout.FRAME) Homes.firstPlan(layout, items(20).map { it.ref }, emptyList()) else HomePlan(items(19), items(5).map { it.ref + "d" })
            val label = if (layout == HomeLayout.GRID || layout == HomeLayout.NO_DRAWER) 32f else 0f
            val placement = Homes.place(layout, plan, width, height)
            for (wanted in listOf(.6f, 1f, 1.3f, 1.6f)) {
                val scales = IconFit.scales(layout, placement, width, shape, wanted, label)
                val icons = placement.slots.filter { it.item.kind == ItemKind.APP }
                assertTrue(icons.all { scales.getValue(it.item.id) in minOf(1f, wanted)..wanted })
                if (wanted <= 1f) continue
                for ((i, a) in icons.withIndex()) for (b in icons.drop(i + 1)) {
                    if (a.page != b.page || a.docked != b.docked) continue
                    val (one, two) = scales.getValue(a.item.id) to scales.getValue(b.item.id)
                    if (one == 1f && two == 1f) continue // As close as they always were.
                    val needed = IconFit.extent(ItemKind.APP, shape) * (one + two) / 2
                    val (dx, dy) = abs(a.x - b.x) to abs(a.y - b.y)
                    val room = if (shape == IconShape.ROUND) kotlin.math.hypot(dx, dy) else maxOf(dx, dy)
                    assertTrue("$layout $width $shape $wanted: $room < $needed", room >= needed - .01f)
                }
            }
        }
    }

    @Test
    fun stepsOfASlider() {
        assertEquals(105f, stepped(106.9f, 60f..160f, 5f))
        assertEquals(1.75f, stepped(1.7f, .75f..3f, .25f))
        assertEquals(160f, stepped(500f, 60f..160f, 5f))
    }
}

/** The page of the settings, and what moves on the home. */
@RunWith(RobolectricTestRunner::class)
@Setup(application = LauncherApp::class, qualifiers = "fr-w411dp-h891dp-xhdpi", sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StyleTest {
    @get:Rule val screen = createAndroidComposeRule<MainActivity>()

    private val app get() = screen.activity.application as LauncherApp
    private val shell get() = screen.activity.shell!!
    private val config get() = app.store.config.value

    @Before
    fun welcomed() {
        screen.runOnUiThread {
            app.store.edit { Config(welcomed = true) }
            shell.home()
        }
        screen.waitForIdle()
    }

    private fun touch(text: String) {
        screen.onAllNodesWithText(text).onLast().performScrollTo().performClick()
        screen.waitForIdle()
    }

    private fun open() {
        screen.runOnUiThread { shell.openSettings(Topic.ICONS) }
        screen.waitForIdle()
    }

    @Test
    fun everyChoiceIsKept() {
        open()
        touch("Néon")
        assertEquals(ReadyStyle.NEON.style, config.iconStyle)
        touch("Une couleur")
        screen.onNodeWithContentDescription("Corail").performScrollTo().performClick()
        assertEquals(0xFFFF8F78.toInt(), config.iconStyle.color)
        touch("Dégradé")
        assertEquals(Ink.GRADIENT, config.iconStyle.ink)
        touch("Aplat")
        assertEquals(Colored.FLAT, config.iconStyle.colored)
        touch("Goutte")
        touch("Filet")
        assertEquals(IconShape.DROP to Fill.LINE, config.shape to config.iconStyle.fill)
        touch("Relief")
        assertTrue(config.iconStyle.relief)
        touch("Dégradé qui bouge")
        assertTrue(config.iconStyle.flows)
        touch("Simple")
        assertEquals(IconStyle(colored = Colored.FLAT), config.iconStyle)
        assertEquals(IconShape.NONE, config.shape)
        touch("Halo qui respire")
        assertTrue("there must be a halo to breathe", config.iconStyle.breathes)
    }

    @Test
    fun slidersFollowTheFingerAndKeepWhatItChose() {
        open()
        val size = screen.onNodeWithContentDescription("Taille des icônes").performScrollTo()
        size.performTouchInput { down(center) }
        size.performTouchInput { moveTo(center.copy(x = width * .7f)); moveTo(center.copy(x = width - 1f)) }
        screen.waitForIdle()
        assertEquals("not kept yet", 100, config.iconStyle.size)
        assertEquals(160, shell.trying?.size)
        size.performTouchInput { up() }
        screen.waitForIdle()
        assertEquals(160, config.iconStyle.size)
        assertNull(shell.trying)
        size.performTouchInput { click(centerLeft.copy(x = 1f)) }
        screen.waitForIdle()
        assertEquals(60, config.iconStyle.size)
        size.performSemanticsAction(SemanticsActions.SetProgress) { it(120f) }
        assertEquals(120, config.iconStyle.size)
        // Without Sindry Icon Pack, there are no lines to make thicker.
        val stroke = SemanticsMatcher("stroke") { "Épaisseur du trait" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
        assertTrue(screen.onNode(stroke).fetchSemanticsNode().config.getOrNull(SemanticsProperties.Disabled) != null)
    }

    @Test
    fun aStyleIsNamedUsedRenamedAndRemoved() {
        open()
        touch("Encre dorée")
        touch("Enregistrer ce style")
        screen.onAllNodes(hasSetTextAction()).onLast().performTextInput("Soirée")
        touch("Enregistrer")
        assertEquals("Soirée", config.myStyles.single().name)
        touch("Discret")
        touch("Soirée")
        assertEquals(ReadyStyle.GOLD.style to IconShape.ROUND, config.iconStyle to config.shape)
        screen.onNodeWithContentDescription("Renommer Soirée").performScrollTo().performClick()
        screen.waitForIdle()
        assertTrue(shell.sheets.last() is Sheet.StyleName)
        screen.runOnUiThread { shell.closeSheet() }
        screen.waitForIdle()
        screen.onNodeWithContentDescription("Supprimer Soirée").performScrollTo().performClick()
        screen.waitForIdle()
        assertTrue(config.myStyles.isEmpty())
        screen.runOnUiThread { shell.message!!.act!!() }
        assertEquals("Soirée", config.myStyles.single().name)
    }

    @Test
    fun aFreeColour() {
        screen.runOnUiThread { app.store.edit { it.copy(iconStyle = IconStyle(ink = Ink.ONE)) } }
        open()
        touch("Couleur libre")
        screen.onNodeWithContentDescription("Intensité").performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        screen.waitForIdle()
        screen.onNodeWithContentDescription("Teinte").performSemanticsAction(SemanticsActions.SetProgress) { it(120f) }
        screen.waitForIdle()
        assertEquals(Color.GREEN, config.iconStyle.color)
        assertNotEquals(IconStyle(), config.iconStyle)
    }

    @Test
    fun theHomeIsAloneOnlyWhenNothingIsOverIt() {
        fun after(change: suspend () -> Unit): Boolean {
            screen.runOnUiThread { runBlocking { change() } }
            screen.waitForIdle()
            return shell.homeAlone
        }
        assertTrue(shell.homeAlone)
        assertFalse(after { shell.openSettings(Topic.ICONS) })
        assertTrue(after { shell.home() })
        assertFalse(after { shell.show(Sheet.HomeMenu) })
        assertTrue(after { shell.closeSheet() })
        assertFalse(after { shell.drawer.snapTo(.5f) })
        assertTrue(after { shell.drawer.snapTo(0f) })
        assertFalse(after { shell.x.snapTo(shell.searchPage.toFloat()) })
    }

    @Test
    fun movementsStopAsSoonAsTheHomeLeaves() {
        var seen by mutableStateOf(true)
        var style by mutableStateOf(IconStyle(halo = true, breathe = true))
        lateinit var motion: IconMotion
        val power = app.getSystemService(PowerManager::class.java)
        screen.runOnUiThread { screen.activity.addContentView(androidx.compose.ui.platform.ComposeView(screen.activity).apply { setContent { motion = rememberIconMotion(style, seen) } }, android.view.ViewGroup.LayoutParams(1, 1)) }
        fun moves(): Boolean {
            screen.waitForIdle()
            screen.mainClock.advanceTimeBy(100)
            val before = motion.time
            screen.mainClock.advanceTimeBy(500)
            return (motion.time != before).also { if (!it) assertEquals("at rest, not stopped halfway", 1f to 0f, motion.breath to motion.turn) }
        }
        fun save(on: Boolean) {
            shadowOf(power).setIsPowerSaveMode(on)
            app.sendBroadcast(Intent(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED))
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        screen.mainClock.autoAdvance = false
        screen.mainClock.advanceTimeBy(100)
        assertTrue(moves())
        seen = false
        assertFalse("another page", moves())
        seen = true
        assertTrue(moves())
        save(true)
        assertFalse("power saver", moves())
        save(false)
        assertTrue(moves())
        screen.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        assertFalse("another app, or the screen is off", moves())
        screen.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        assertTrue(moves())
        style = IconStyle(halo = true)
        assertFalse("nothing asked", moves())
    }
}
