package io.github.burnout293.launcher

import android.content.ComponentName
import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherActivityInfo
import android.content.pm.PackageInfo
import android.content.pm.ProviderInfo
import android.content.res.Resources
import android.content.res.XmlResourceParser
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.UserHandle
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.core.graphics.createBitmap
import io.github.burnout293.launcher.apps.AppEntry
import io.github.burnout293.launcher.data.Colored
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.ReadyStyle
import io.github.burnout293.launcher.data.SavedStyle
import io.github.burnout293.launcher.data.IconLook
import io.github.burnout293.launcher.data.IconShape
import io.github.burnout293.launcher.data.IconStyle
import io.github.burnout293.launcher.data.Ink
import io.github.burnout293.launcher.data.iconLook
import io.github.burnout293.launcher.data.untold
import io.github.burnout293.launcher.data.withPack
import io.github.burnout293.launcher.data.withStyle
import io.github.burnout293.launcher.icons.StyleLink
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import io.github.burnout293.launcher.data.ConfigJson
import io.github.burnout293.launcher.data.Uncovered
import io.github.burnout293.launcher.icons.IconPacks
import io.github.burnout293.launcher.icons.PackCatalogue
import io.github.burnout293.launcher.icons.IconLoader
import io.github.burnout293.launcher.icons.PackFilter
import io.github.burnout293.launcher.icons.PackNotes
import io.github.burnout293.launcher.icons.SindryPack
import java.io.ByteArrayOutputStream
import java.io.File
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowLooper
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

/** Reading what a pack has, and finding in it. The lines are made up, in the shape that Sindry Icon Pack documents. */
class PackCatalogueTest {
    private val lines = """
        carte_id	papiers	Carte d'identité	carte identite identity cni id papiers	profile personal	x	a column to come
        badge	papiers	Badge	badge acces	identite employee	x
        identity_app	applis	Identity	identity	identite	x
        permis	papiers	Permis	permis conduire driving licence	carte	x
        wifi	internet	Wi-Fi	wifi reseau network		x
        coeur	symboles	Cœur	coeur heart	love	x
        clinique	sante	Clinique	clinique hopital	sante	x
        inconnue	futur	Inconnue	mystere		x
        coupee	papiers
    """.trimIndent().lines()
    private val pack = PackCatalogue.sindry(lines.asSequence(), sequenceOf("papiers\tPapiers", "vide\tVide", "sante\tSanté", "internet\tInternet", "symboles\tSymboles", "applis\tApplis"))

    private fun found(query: String) = pack.find(query).map { it.name }

    @Test fun `lines that are cut are left out, unknown categories are not`() {
        assertEquals(8, pack.icons.size)
        assertEquals(listOf("Papiers", "Santé", "Internet", "Symboles", "Applis", "Futur"), pack.categories.map { it.second })
        assertEquals("Carte d'identité", pack.icons.first().title)
    }

    @Test fun `found by what it shows, in two languages, generic ones first`() {
        for (query in listOf("identité", "IDENTITY", "Cni", "carte d'identité", "carte de l’identité")) assertEquals(query, "carte_id", found(query).first())
        assertEquals("the word itself, then what it may stand for", listOf("carte_id", "badge", "identity_app"), found("identité"))
        assertEquals("coeur", found("cœur").first())
        assertEquals("wifi", found("Wi-Fi").first())
    }

    @Test fun `small mistakes are forgiven, not large ones`() {
        assertEquals("carte_id", found("idantité").first())
        assertEquals("two swapped letters", "permis", found("perims").first())
        assertTrue(found("xylophone").isEmpty())
        assertTrue(found("  ").isEmpty())
    }

    @Test fun `without an answer to every word, the most are kept`() {
        assertEquals(listOf("permis"), found("permis xylophone"))
        assertTrue(pack.find("permis xylophone", strict = true).isEmpty())
    }

    @Test fun `mistakes are counted`() {
        assertTrue(PackCatalogue.near("carte", "caret", 1))
        assertTrue(PackCatalogue.near("carte", "cartes", 1))
        assertFalse(PackCatalogue.near("carte", "crates", 1))
    }
}

/** Answers as Sindry Icon Pack does. */
class PretendPack : ContentProvider() {
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        asked += method
        if (slow) Thread.sleep(3_000)
        if (method == "style" || method == "setStyle") return style(method, arg, extras)
        return Bundle().apply {
            putBoolean("ok", method != "outline" || arg == drawn)
            putInt("contract", contract)
            if (keepsStyle) putStringArray("methods", arrayOf("hello", "choices", "outline", "style", "setStyle"))
            putStringArray("components", choices.keys.toTypedArray())
            putStringArray("drawables", choices.values.toTypedArray())
            putBoolean("outlines", true)
            if (arg == drawn) putByteArray("png", ByteArrayOutputStream().also { out -> createBitmap(8, 8).apply { eraseColor(Color.GREEN) }.compress(Bitmap.CompressFormat.PNG, 100, out) }.toByteArray())
        }
    }

    /** Part 3 of its docs/LAUNCHER.md. */
    private fun style(method: String, arg: String?, extras: Bundle?) = Bundle().apply {
        val taken = method == "style" || extras!!.getLong("revision") == revision
        if (method == "setStyle" && taken) worn(arg!!)
        putBoolean("ok", taken && keepsStyle)
        putLong("revision", revision)
        style?.let { putString("style", it) }
    }

    override fun onCreate() = true
    override fun query(uri: Uri, projection: Array<String>?, selection: String?, args: Array<String>?, order: String?) = null
    override fun getType(uri: Uri) = null
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, selection: String?, args: Array<String>?) = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<String>?) = 0

    companion object {
        val asked = java.util.concurrent.CopyOnWriteArrayList<String>()
        var choices = emptyMap<String, String>()
        var contract = 1
        var slow = false
        var keepsStyle = false
        @Volatile var style: String? = null
        @Volatile var revision = 0L

        fun worn(text: String) {
            style = text
            revision += 7
        }
        var drawn: String? = null
    }
}

/** The resources of the pretend pack: its list of apps, and drawings of the launcher under other names. */
@Suppress("DEPRECATION")
class PackResources(from: Resources) : Resources(from.assets, from.displayMetrics, from.configuration) {
    override fun getIdentifier(name: String, type: String?, pkg: String?) = when (name) {
        "appfilter" -> 1
        "exact" -> R.drawable.g_check
        "other" -> R.drawable.g_x
        "chosen", "day_28" -> R.drawable.g_house
        "day_1" -> R.drawable.g_check
        else -> 0
    }

    override fun getXml(id: Int): XmlResourceParser {
        WithPack.read++
        val list = """<resources><item component="ComponentInfo{a.a/a.a.Main}" drawable="exact"/><item component="ComponentInfo{a.a/a.a.Old}" drawable="other"/><item component="ComponentInfo{b.b/b.b.Old}" drawable="${WithPack.forB}"/><item component="ComponentInfo{d.d/d.d.Main}" drawable="other"/><calendar component="ComponentInfo{d.d/d.d.Main}" prefix="day_"/></resources>"""
        val parser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(list.reader()) }
        return Proxy.newProxyInstance(javaClass.classLoader, arrayOf(XmlResourceParser::class.java)) { _, method, args ->
            if (method.name == "close") null else XmlPullParser::class.java.getMethod(method.name, *method.parameterTypes).invoke(parser, *args.orEmpty())
        } as XmlResourceParser
    }
}

@Implements(className = "android.app.ApplicationPackageManager")
class WithPack : Signed() {
    @Implementation
    override fun getResourcesForApplication(pkg: String): Resources =
        if (pkg == SindryPack.PACKAGE && there) PackResources(RuntimeEnvironment.getApplication().resources) else throw android.content.pm.PackageManager.NameNotFoundException()

    companion object {
        var there = true

        /** How many times the list of apps was read, and what it says for one of them. */
        @Volatile var read = 0
        var forB = "other"
    }
}

/** An app, as Android describes it to a launcher. */
fun entry(app: android.content.Context, pkg: String): AppEntry {
    val activity = ActivityInfo().apply {
        packageName = pkg
        name = "$pkg.Main"
        applicationInfo = ApplicationInfo().apply { packageName = pkg }
    }
    // What Android gives a launcher for each app; its constructors are not public.
    val states = Class.forName("android.content.pm.IncrementalStatesInfo")
    val inner = Class.forName("android.content.pm.LauncherActivityInfoInternal").getDeclaredConstructor(ActivityInfo::class.java, states, UserHandle::class.java)
        .newInstance(activity, org.robolectric.shadow.api.Shadow.newInstanceOf(states), Process.myUserHandle())
    val info = LauncherActivityInfo::class.java.declaredConstructors.first { it.parameterCount == 2 }.apply { isAccessible = true }.newInstance(app, inner) as LauncherActivityInfo
    return AppEntry("$pkg/$pkg.Main", pkg, ComponentName(pkg, "$pkg.Main"), Process.myUserHandle(), info, emptySet())
}

/** Which icon an app gets, with Sindry Icon Pack, without it, and when it does not answer. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.Config(application = LauncherApp::class, sdk = [34], shadows = [WithPack::class])
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class SindryPackTest {
    private val app get() = RuntimeEnvironment.getApplication() as LauncherApp

    @Before
    fun prepare() {
        PretendPack.asked.clear()
        PretendPack.choices = emptyMap()
        PretendPack.contract = 1
        PretendPack.slow = false
        PretendPack.keepsStyle = false
        PretendPack.style = null
        PretendPack.revision = 0
        PretendPack.drawn = null
        Signed.core = true
        WithPack.there = true
        WithPack.read = 0
        WithPack.forB = "other"
        app.shown.complete(Unit)
    }

    private fun install(updated: Long = 1) {
        shadowOf(app.packageManager).installPackage(PackageInfo().apply info@{
            packageName = SindryPack.PACKAGE
            lastUpdateTime = updated
            applicationInfo = ApplicationInfo().apply { packageName = SindryPack.PACKAGE }
            providers = arrayOf(ProviderInfo().apply {
                packageName = SindryPack.PACKAGE
                name = "LauncherLink"
                authority = SindryPack.AUTHORITY
                exported = true
                applicationInfo = this@info.applicationInfo
            })
        })
        Robolectric.buildContentProvider(PretendPack::class.java).create(SindryPack.AUTHORITY)
    }

    private fun entry(pkg: String) = entry(app, pkg)

    private fun until(done: () -> Boolean) {
        val end = System.currentTimeMillis() + 10_000
        while (!done()) {
            ShadowLooper.idleMainLooper()
            assertTrue("too long", System.currentTimeMillis() < end)
            Thread.sleep(5)
        }
    }

    @Test
    fun theListsOfAnyPack() {
        fun parser(text: String) = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(text.reader()) }
        val drawings = IconPacks.readDrawings(parser("""<resources><version>1</version><category title="Neuf"/><item drawable="red_car"/><category title="Vide"/><category title="Tout"/><item drawable="red_car"/><item drawable="bus"/><item/></resources>"""))
        val filter = """<resources><iconback img1="x"/><item component="ComponentInfo{a.b/a.b.C}" drawable="bus"/><item component="ComponentInfo{d.e/.F}" drawable="mail"/><item component=":CALENDAR" drawable="cal"/></resources>"""
        assertEquals(mapOf("d.e/d.e.F" to "mail"), IconPacks.readFilter(parser(filter)) { it.startsWith("d.e/") }.icons)
        val all = PackCatalogue.of(drawings, IconPacks.readFilter(parser(filter)) { true }.icons.values)
        assertEquals("also what no app has", listOf("red_car", "bus", "mail"), all.icons.map { it.name })
        assertEquals(listOf("red_car"), all.find("car").map { it.name })
        assertEquals("Neuf", all.categories.first().second)
    }

    @Test
    fun theOrderOfTheDrawings() {
        val pack = IconPacks.filter(IconPacks.open(app, SindryPack.PACKAGE)!!, setOf("a.a", "b.b", "c.c"))!!
        assertEquals(listOf("chosen", "exact"), pack.namesFor("a.a", "a.a.Main", 5, mapOf("a.a/a.a.Main" to "chosen")))
        assertEquals("the activity was renamed", listOf("other"), pack.namesFor("b.b", "b.b.Main", 5))
        assertTrue(pack.namesFor("c.c", "c.c.Main", 5).isEmpty())
        // Another pack keeps the rule it always had.
        val another = PackFilter(mapOf("b.b/b.b.Old" to "other"))
        assertTrue(another.namesFor("b.b", "b.b.Main", 5).isEmpty())
    }

    @Test
    fun whatThePackSaysIsKept() {
        install()
        PretendPack.choices = mapOf("a.a/a.a.Main" to "chosen")
        val link = SindryPack(app)
        assertTrue(link.refresh())
        assertFalse("nothing new", link.refresh())
        assertEquals("known at once the next time", PretendPack.choices, SindryPack(app).known.icons)
        PretendPack.contract = 2
        assertTrue(link.refresh())
        assertEquals("a contract that this version does not know", SindryPack.Choices(), link.known)
    }

    @Test
    fun absentOrFalseItIsNotListenedTo() {
        assertFalse(SindryPack(app).refresh())
        assertNull(SindryPack(app).outline("a.a/a.a.Main"))
        install()
        PretendPack.choices = mapOf("a.a/a.a.Main" to "chosen")
        assertTrue(SindryPack(app).refresh())
        PretendPack.asked.clear()
        Signed.core = false
        assertEquals("signed by someone else", SindryPack.Choices(), SindryPack(app).known)
        assertNull(SindryPack(app).outline("a.a/a.a.Main"))
        assertTrue(PretendPack.asked.isEmpty())
    }

    @Test
    fun silentItIsLeftAlone() {
        install()
        PretendPack.choices = mapOf("a.a/a.a.Main" to "chosen")
        SindryPack(app).refresh()
        PretendPack.slow = true
        val link = SindryPack(app, wait = 100)
        val start = System.nanoTime()
        assertFalse(link.refresh())
        assertEquals("the last answer stands", PretendPack.choices, link.known.icons)
        repeat(50) { assertNull(link.outline("c.c/c.c.Main")) }
        assertTrue("asked once, not fifty times", System.nanoTime() - start < 2_000_000_000)
    }

    @Test
    fun theProvisionalDrawingComesAfterwards() = runBlocking {
        install()
        PretendPack.drawn = "c.c/c.c.Main"
        val icons = app.icons
        val config = Config(iconPack = SindryPack.PACKAGE)
        app.store.edit { config }
        until { "choices" in PretendPack.asked }
        until { icons.version.value > 0 }
        val one = entry("c.c")
        val first = icons.load(one, config).icon.asAndroidBitmap()
        until { icons.isOutline(one, config) }
        assertFalse(first.sameAs(icons.cached(one, config)!!.icon.asAndroidBitmap()))
        assertEquals(Color.GREEN, icons.cached(one, config)!!.icon.asAndroidBitmap().run { getPixel(width / 2, height / 2) })
        // Not for an app that the pack knows, nor when the user wants the grey icon.
        PretendPack.asked.clear()
        icons.load(entry("a.a"), config)
        icons.load(one, config.copy(uncovered = Uncovered.GRAY))
        Thread.sleep(200)
        assertFalse("outline" in PretendPack.asked)
    }

    @Test
    fun aDrawingThatLeftGivesTheUsualIcon() = runBlocking {
        install()
        val config = Config(iconPack = SindryPack.PACKAGE)
        val usual = app.icons.load(entry("a.a"), config).icon.asAndroidBitmap()
        val lost = app.icons.load(entry("a.a"), config.copy(iconOverrides = mapOf("a.a/a.a.Main" to "pack:${SindryPack.PACKAGE}/gone"))).icon.asAndroidBitmap()
        val chosen = app.icons.load(entry("a.a"), config.copy(iconOverrides = mapOf("a.a/a.a.Main" to "pack:${SindryPack.PACKAGE}/chosen"))).icon.asAndroidBitmap()
        assertTrue(usual.sameAs(lost))
        assertFalse(usual.sameAs(chosen))
    }

    private val now get() = app.store.config.value
    private val blue = IconStyle(ink = Ink.ONE, color = 0xFF2266FF.toInt(), size = 120)
    private val theirs = IconLook(IconStyle(ink = Ink.APP, halo = true, glow = 8), IconShape.DROP)
    private val nothing = JsonObject(emptyMap())

    /** As the launcher does each time it starts, or hears that something changed. */
    private fun meet(wait: Long = 4_000) = SindryPack(app, wait).let { pack ->
        pack.refresh()
        runBlocking { StyleLink(app.store, pack, "Mon style du launcher").meet() }
    }

    private fun wearing(style: IconStyle) {
        install()
        PretendPack.keepsStyle = true
        app.store.edit { Config(iconPack = SindryPack.PACKAGE, iconStyle = style, shape = IconShape.ROUND, welcomed = true) }
    }

    @Test
    fun theFirstTimeOurStyleIsOnlyOffered() {
        wearing(blue)
        assertTrue(meet())
        assertEquals(IconLook(blue, IconShape.ROUND), IconLook.read(PretendPack.style!!)!!.first)
        assertEquals("nothing moved here", blue to IconShape.ROUND, now.iconStyle to now.shape)
        assertNull(now.untold)
        assertEquals(1, PretendPack.asked.count { it == "setStyle" })
        assertTrue(meet())
        assertEquals("already the same", 1, PretendPack.asked.count { it == "setStyle" })
    }

    @Test
    fun aStyleOfThePackIsNeverReplacedByTheFirstMeeting() {
        wearing(blue)
        PretendPack.worn(theirs.write(nothing))
        assertTrue(meet())
        assertEquals(theirs, now.iconLook)
        assertFalse("setStyle" in PretendPack.asked)
        // Another pack: the launcher has its own style again. Then the one of the pack again.
        app.store.edit { it.withPack("another.pack") }
        assertEquals(blue to IconShape.ROUND, now.iconStyle to now.shape)
        assertNull(now.packStyle)
        assertTrue(meet())
        assertEquals("not its business", blue, now.iconStyle)
        app.store.edit { it.withPack(SindryPack.PACKAGE) }
        assertTrue(meet())
        assertEquals(theirs, now.iconLook)
    }

    @Test
    fun aStyleMadeHereIsNotLostAtTheFirstMeeting() {
        wearing(blue)
        PretendPack.worn(theirs.write(nothing))
        // The name is taken by another style.
        val other = SavedStyle("x", "mon style du launcher", IconStyle(size = 70))
        app.store.edit { it.copy(myStyles = listOf(other)) }
        meet()
        assertEquals(listOf(other, SavedStyle("launcher2", "Mon style du launcher 2", blue, IconShape.ROUND)), now.myStyles)
        // Not when the pack wins later, nor when it is chosen again.
        app.store.edit { it.withStyle { style -> style.copy(size = 75) } }
        PretendPack.worn(IconLook(IconStyle(ink = Ink.ONE)).write(nothing))
        meet()
        app.store.edit { it.withPack("another.pack").withPack(SindryPack.PACKAGE) }
        meet()
        assertEquals(2, now.myStyles.size)
        // Nor what can be found again: a ready style, the first look, or the same as the pack.
        val usual = Config(iconPack = SindryPack.PACKAGE)
        for (config in listOf(usual, usual.copy(iconStyle = IconStyle(colored = Colored.FLAT)), ReadyStyle.NEON.on(usual), usual.copy(iconStyle = IconStyle(ink = Ink.ONE)))) {
            app.store.edit { config }
            meet()
            assertTrue("$config", now.packStyle != null && now.myStyles.isEmpty())
        }
    }

    @Test
    fun aChangeGoesBothWays() {
        wearing(blue)
        // A field that this version does not know comes back as it was.
        PretendPack.worn(theirs.write(JsonObject(mapOf("sparkle" to JsonPrimitive(3)))))
        meet()
        app.store.edit { it.withStyle { style -> style.copy(size = 80) } }
        assertEquals(80, now.untold!!.style.size)
        assertTrue(meet())
        val (look, more) = IconLook.read(PretendPack.style!!)!!
        assertEquals(theirs.copy(style = theirs.style.copy(size = 80)), look)
        assertEquals(JsonPrimitive(3), more["sparkle"])
        assertNull(now.untold)
        // Changed there.
        PretendPack.worn(IconLook(blue).write(more))
        assertTrue(meet())
        assertEquals(IconLook(blue), now.iconLook)
        // Changed on both sides: the pack is right.
        app.store.edit { it.withStyle { style -> style.copy(size = 70) } }
        PretendPack.worn(theirs.write(more))
        assertTrue(meet())
        assertEquals(theirs, now.iconLook)
    }

    @Test
    fun withoutAnAnswerNothingIsLost() {
        wearing(blue)
        PretendPack.worn(theirs.write(nothing))
        meet()
        app.store.edit { it.withStyle { style -> style.copy(size = 80) } }
        PretendPack.slow = true
        assertFalse(meet(wait = 100))
        assertEquals("still drawn, still to be told", 80, now.untold!!.style.size)
        PretendPack.slow = false
        assertTrue(meet())
        assertEquals(80, IconLook.read(PretendPack.style!!)!!.first.style.size)
        // Not a style: nothing is taken from it.
        PretendPack.worn("{\"size\":60}")
        assertFalse(meet())
        assertEquals(80, now.iconStyle.size)
    }

    @Test
    fun anOlderPackOrNoneLeavesTheLauncherItsOwn() {
        wearing(blue)
        PretendPack.keepsStyle = false
        assertTrue(meet())
        assertFalse("style" in PretendPack.asked)
        assertEquals(blue to null, now.iconStyle to now.packStyle)
        PretendPack.keepsStyle = true
        PretendPack.worn(theirs.write(nothing))
        meet()
        assertEquals(theirs, now.iconLook)
        shadowOf(app.packageManager).deletePackage(SindryPack.PACKAGE)
        Signed.core = false
        assertTrue(meet())
        assertEquals(blue to null, now.iconStyle to now.packStyle)
    }

    @Test
    fun aBackupBringsItsStyleToThePack() {
        wearing(blue)
        meet()
        val text = app.store.export()
        assertFalse("belongs to this phone", "packStyle" in text)
        PretendPack.worn(theirs.write(nothing))
        meet()
        assertTrue(app.store.restore(text))
        assertEquals(blue, now.untold!!.style)
        assertTrue(meet())
        assertEquals(blue, IconLook.read(PretendPack.style!!)!!.first.style)
    }

    @Test
    fun theStyleAsItIsWritten() {
        val written = Json.parseToJsonElement(IconLook().write(nothing)).jsonObject
        assertEquals(setOf("size", "stroke", "ink", "color", "second", "colored", "fill", "shadow", "halo", "glow", "relief", "opacity", "bounce", "breathe", "flow", "shape"), written.keys)
        assertEquals("AS_IS", written["ink"]!!.jsonPrimitive.content)
        val (look, more) = IconLook.read("""{"ink":"ONE","glow":100,"size":5,"colored":"FUTURE","shape":"FUTURE","new":[1]}""")!!
        assertEquals(IconLook(IconStyle(ink = Ink.ONE, glow = 10, size = 60)), look)
        assertEquals(setOf("new"), more.keys)
        for (bad in listOf("", "[]", "{}", "{\"size\":100}", "{\"ink\":\"ONE\",\"size\":\"big\"}")) assertNull(bad, IconLook.read(bad))
    }

    /** The whole way: chosen in the launcher, told by itself, then changed by the pack while the home is shown. */
    @Test
    fun theHomeFollowsByItself() {
        wearing(blue)
        app.icons
        until { now.packStyle != null }
        app.store.edit { it.withStyle { style -> style.copy(size = 90) } }
        until { ShadowLooper.idleMainLooper(500, java.util.concurrent.TimeUnit.MILLISECONDS); IconLook.read(PretendPack.style!!)!!.first.style.size == 90 }
        until { now.untold == null }
        PretendPack.worn(theirs.write(nothing))
        app.contentResolver.notifyChange(SindryPack.STYLE, null)
        until { now.iconLook == theirs }
    }

    private val folder get() = File(app.noBackupFilesDir, "packs")

    /** The launcher starts again: nothing is left in memory. */
    private fun again(shown: CompletableDeferred<Unit> = CompletableDeferred(Unit)) =
        IconLoader(app, app.apps, app.store, CoroutineScope(SupervisorJob() + Dispatchers.Default), shown, app.wallpaper.palette)

    @Test
    fun theListIsReadOnlyWhenSomethingChanged() = runBlocking {
        install()
        val config = Config(iconPack = SindryPack.PACKAGE)
        app.store.edit { config }
        val icon = again().load(entry("b.b"), config).icon.asAndroidBitmap()
        assertEquals(1, WithPack.read)
        assertTrue(icon.sameAs(again().load(entry("b.b"), config).icon.asAndroidBitmap()))
        assertEquals("noted the first time", 1, WithPack.read)
        // An app that the notes do not know: read again, and noted for the next time.
        until { again().run { runBlocking { load(entry("a.a"), config) } }; WithPack.read > 1 }
        until { PackNotes(folder).filter(SindryPack.PACKAGE)?.apps.orEmpty().containsAll(listOf("a.a", "b.b")) }
    }

    @Test
    fun anUpdatedPackIsReadAgainAfterwards() = runBlocking {
        install()
        val config = Config(iconPack = SindryPack.PACKAGE)
        app.store.edit { config }
        val before = again().load(entry("b.b"), config).icon.asAndroidBitmap()
        WithPack.forB = "exact"
        install(updated = 2)
        val shown = CompletableDeferred<Unit>()
        val icons = again(shown)
        assertTrue("the notes are enough for the home", before.sameAs(icons.load(entry("b.b"), config).icon.asAndroidBitmap()))
        assertEquals(1, WithPack.read)
        val version = icons.version.value
        shown.complete(Unit)
        until { icons.version.value > version && PackNotes(folder).filter(SindryPack.PACKAGE)?.stamp == 2L }
        assertFalse(before.sameAs(icons.load(entry("b.b"), config).icon.asAndroidBitmap()))
    }

    @Test
    fun nothingLongBeforeTheHomeIsShown() = runBlocking {
        install()
        PretendPack.drawn = "c.c/c.c.Main"
        val config = Config(iconPack = SindryPack.PACKAGE)
        app.store.edit { config }
        val shown = CompletableDeferred<Unit>()
        val icons = again(shown)
        PretendPack.asked.clear()
        val icon = async(Dispatchers.Default) { icons.load(entry("b.b"), config) }
        delay(500)
        assertTrue(WithPack.read == 0 && !icon.isCompleted && PretendPack.asked.isEmpty())
        shown.complete(Unit)
        icon.await()
        assertEquals(1, WithPack.read)
        until { "choices" in PretendPack.asked }
    }

    @Test
    fun damagedNotesAreMadeAgain() = runBlocking {
        val notes = PackNotes(folder)
        val filter = PackFilter(mapOf("a.a/a.a.Main" to "exact"), mapOf("d.d/d.d.Main" to "day_"), setOf("a.a", "d.d"), 7, true)
        notes.keep(SindryPack.PACKAGE, filter)
        notes.filter(SindryPack.PACKAGE)!!.let {
            assertEquals(listOf(filter.icons, filter.days, filter.apps, filter.stamp), listOf(it.icons, it.days, it.apps, it.stamp))
            assertEquals("still for the other activities", listOf("day_3"), it.namesFor("d.d", "d.d.New", 3))
        }
        val file = File(folder, "${SindryPack.PACKAGE}.tsv")
        val good = file.readText()
        for (bad in listOf("", "\n", good.dropLast(5), good.replace("exact", "other"), good.lines().first(), "du texte")) {
            file.writeText(bad)
            assertNull(bad, notes.filter(SindryPack.PACKAGE))
        }
        install()
        val config = Config(iconPack = SindryPack.PACKAGE)
        app.store.edit { config }
        again().load(entry("a.a"), config)
        assertEquals(1, WithPack.read)
        assertEquals(1L, notes.filter(SindryPack.PACKAGE)!!.stamp)
    }

    @Test
    fun withoutThePackTheUsualIconAndNoNotes() = runBlocking {
        install()
        val config = Config(iconPack = SindryPack.PACKAGE)
        app.store.edit { config }
        again().load(entry("a.a"), config)
        PackNotes(folder).keepOutline("c.c/c.c.Main", "x", 1, byteArrayOf(1))
        WithPack.there = false
        shadowOf(app.packageManager).deletePackage(SindryPack.PACKAGE)
        val icons = again()
        val usual = icons.load(entry("a.a"), Config()).icon.asAndroidBitmap()
        assertTrue(usual.sameAs(icons.load(entry("a.a"), config).icon.asAndroidBitmap()))
        until { folder.walk().none { it.isFile } }
    }

    @Test
    fun theProvisionalDrawingIsThereAtOnceTheNextTime() = runBlocking {
        install()
        PretendPack.drawn = "c.c/c.c.Main"
        val config = Config(iconPack = SindryPack.PACKAGE)
        app.store.edit { config }
        val one = entry("c.c")
        val first = again()
        first.load(one, config)
        until { runBlocking { first.load(one, config) }; first.isOutline(one, config) }
        PretendPack.asked.clear()
        val next = again(CompletableDeferred())
        val picture = next.load(one, config).icon.asAndroidBitmap()
        assertTrue(next.isOutline(one, config))
        assertEquals(Color.GREEN, picture.getPixel(picture.width / 2, picture.height / 2))
        assertFalse("outline" in PretendPack.asked)
        // Another version of the app, or of the pack, has to be drawn again.
        val notes = PackNotes(folder)
        notes.keepOutline("x.x/x.x.Main", "v1", 1, byteArrayOf(1))
        assertNull(notes.outlineOf("x.x/x.x.Main", "v2", 1))
        assertNull(notes.outlineOf("x.x/x.x.Main", "v1", 2))
        notes.forgetOutlines("x")
        assertTrue("another app with a name that starts alike", notes.outlineOf("x.x/x.x.Main", "v1", 1) != null)
        notes.forgetOutlines("x.x")
        assertNull(notes.outlineOf("x.x/x.x.Main", "v1", 1))
    }

    @Test
    fun theDayPassesBeforeTheFixedDrawing() {
        fun days(loose: Boolean) = PackFilter(mapOf("d.d/d.d.Main" to "other"), mapOf("d.d/d.d.Main" to "day_"), loose = loose)
        for (loose in listOf(true, false)) {
            val pack = days(loose)
            assertEquals(listOf("day_1", "other"), pack.namesFor("d.d", "d.d.Main", 1))
            assertEquals("the choice of the user first", "chosen", pack.namesFor("d.d", "d.d.Main", 1, mapOf("d.d/d.d.Main" to "chosen")).first())
            assertFalse(pack.followsDay("a.a", "a.a.Main"))
        }
        assertEquals("a renamed activity", listOf("day_31", "other"), days(true).namesFor("d.d", "d.d.New", 31))
    }

    @Test
    fun onlyTheCalendarIsDrawnAgainTheNextDay() = runBlocking {
        val icons = app.icons
        val config = Config(iconPack = SindryPack.PACKAGE)
        val calendar = entry("d.d")
        val other = entry("a.a")
        suspend fun now(day: Int): Bitmap {
            icons.today = { day }
            icons.checkDay()
            return icons.load(calendar, config).icon.asAndroidBitmap()
        }
        val last = now(28)
        val still = icons.load(other, config)
        val version = icons.version.value
        assertTrue("the same day", last === now(28) && icons.version.value == version)
        val first = now(1)
        assertFalse(last.sameAs(first))
        assertEquals(version + 1, icons.version.value)
        assertTrue("the others are left alone", still === icons.cached(other, config))
        val fixed = config.copy(iconOverrides = mapOf(calendar.key to "pack:${SindryPack.PACKAGE}/other"))
        assertTrue("no drawing for this day", now(2).sameAs(icons.load(calendar, fixed).icon.asAndroidBitmap()))
        // An icon chosen by hand never moves.
        val chosen = icons.load(calendar, fixed)
        now(3)
        assertTrue(chosen === icons.cached(calendar, fixed))
    }

    @Test
    fun theChoicesAlreadyMadeAreKept() {
        val before = """{"iconPack":"some.pack","iconOverrides":{"a/b":"pack:some.pack/x","c/d":"gray","e/f":"original"},"homes":{},"welcomed":true}"""
        val config = ConfigJson.decodeFromString(Config.serializer(), before)
        assertEquals("some.pack", config.iconPack)
        assertEquals(mapOf("a/b" to "pack:some.pack/x", "c/d" to "gray", "e/f" to "original"), config.iconOverrides)
    }
}
