package io.github.burnout293.launcher

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.vector.PathParser
import io.github.burnout293.launcher.apps.AutoCategories
import io.github.burnout293.launcher.apps.plain
import io.github.burnout293.launcher.data.Action
import io.github.burnout293.launcher.data.AppFolder
import io.github.burnout293.launcher.data.Cell
import io.github.burnout293.launcher.data.Category
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.data.ConfigJson
import io.github.burnout293.launcher.data.Direction
import io.github.burnout293.launcher.data.DrawerSort
import io.github.burnout293.launcher.data.Drop
import io.github.burnout293.launcher.data.HomeGesture
import io.github.burnout293.launcher.data.HomeItem
import io.github.burnout293.launcher.data.HomeLayout
import io.github.burnout293.launcher.data.HomePlan
import io.github.burnout293.launcher.data.ItemKind
import io.github.burnout293.launcher.data.arranged
import io.github.burnout293.launcher.data.dropAt
import io.github.burnout293.launcher.data.joinedInDrawer
import io.github.burnout293.launcher.data.movedInDrawer
import io.github.burnout293.launcher.data.withInFolder
import io.github.burnout293.launcher.data.withoutFolder
import io.github.burnout293.launcher.home.Homes
import io.github.burnout293.launcher.home.Magnet
import io.github.burnout293.launcher.icons.IconLibrary
import io.github.burnout293.launcher.icons.IconPacks
import io.github.burnout293.launcher.news.Article
import io.github.burnout293.launcher.news.NewsOptions
import io.github.burnout293.launcher.news.Rss
import io.github.burnout293.launcher.news.answerWithin
import io.github.burnout293.launcher.search.Calculator
import io.github.burnout293.launcher.search.WebSuggestions
import io.github.burnout293.launcher.search.match
import io.github.burnout293.launcher.search.matching
import io.github.burnout293.launcher.search.phoneMatches
import io.github.burnout293.launcher.ui.Look
import java.io.File
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigTest {
    @Test fun `the configuration survives being written and read`() {
        val config = Config()
            .withSwipe("a/.B", Direction.UP, Action.app("c/.D"))
            .withHome { HomePlan(listOf(HomeItem(ItemKind.APP, "a/.B", .1f, .2f)), listOf("c/.D")) }
            .copy(gestures = mapOf(HomeGesture.DOUBLE_TAP to Action.SEARCH), sorted = mapOf("a/.B" to listOf("com", "google")))
        assertEquals(config, ConfigJson.decodeFromString(Config.serializer(), ConfigJson.encodeToString(Config.serializer(), config)))
    }

    @Test fun `unknown fields and values from another version are ignored`() {
        val config = ConfigJson.decodeFromString(Config.serializer(), """{"layout":"SPIRAL","hologram":1,"news":false}""")
        assertEquals(HomeLayout.FRAME, config.layout)
        assertFalse(config.news)
    }

    @Test fun `choosing nothing removes the swipe`() {
        val config = Config().withSwipe("a", Direction.UP, Action.LOCK).withSwipe("a", Direction.UP, Action.NONE)
        assertTrue(config.swipes.isEmpty())
    }

    @Test fun `gestures missing from an old file keep their default`() =
        assertEquals(Action.DRAWER, Config(gestures = emptyMap()).gesture(HomeGesture.UP))

    @Test fun `removing a category cleans up everything that named it`() {
        val config = Config(
            categories = listOf(Category("x", "X", "folder"), Category("y", "Y", "folder")), sorted = mapOf("a" to listOf("x", "y")),
            homes = mapOf(HomeLayout.GRID to HomePlan(listOf(HomeItem(ItemKind.GROUP, "x"), HomeItem(ItemKind.APP, "a")))),
        ).withoutCategory("x")
        assertEquals(listOf("y"), config.categories.map { it.id })
        assertEquals(listOf("y"), config.sorted["a"])
        assertEquals(listOf("a"), config.homes.getValue(HomeLayout.GRID).items.map { it.ref })
    }

    @Test fun `widgets are left out of a backup`() {
        val config = Config().withHome { HomePlan(listOf(HomeItem(ItemKind.WIDGET, "12"), HomeItem(ItemKind.CLOCK))) }
        assertEquals(listOf(ItemKind.CLOCK), config.portable().home.items.map { it.kind })
    }

    @Test fun `actions are written and read back`() {
        assertEquals("c/.D", Action.appOf(Action.app("c/.D")))
        assertNull(Action.appOf(Action.LOCK))
        val shortcut = Action.shortcutOf(Action.shortcut("com.x", "id|with|bars", 10, "Selfie | avant"))!!
        assertEquals(listOf("com.x", "id|with|bars", 10L, "Selfie   avant"), listOf(shortcut.pkg, shortcut.id, shortcut.user, shortcut.label))
    }
}

class PlacementTest {
    private val usual = List(18) { "u$it" }
    private val others = List(60) { "o$it" }

    /** Icons are 52 dp wide: closer than 44 dp, they would be hard to tell apart with a thumb. */
    private fun check(layout: HomeLayout, width: Float, height: Float) {
        val plan = Homes.firstPlan(layout, usual, others).let { if (layout == HomeLayout.NO_DRAWER) Homes.complete(it, usual + others) else it }
        val placement = Homes.place(layout, plan, width, height)
        val icons = placement.slots.filter { it.item.kind == ItemKind.APP || it.item.kind == ItemKind.GROUP }
        assertTrue("$layout has icons", icons.size >= 5)
        icons.forEach { slot ->
            assertTrue("$layout ${slot.item.ref} x=${slot.x}", slot.x in 26f..(width - 26f))
            assertTrue("$layout ${slot.item.ref} y=${slot.y}", slot.y in 40f..(height - 24f))
            assertTrue(slot.page in 0 until placement.pages)
        }
        if (layout == HomeLayout.MINIMAL) return
        for (a in icons) for (b in icons) if (a !== b && (a.page == b.page || a.docked || b.docked)) {
            assertTrue("$layout ${a.item.ref} over ${b.item.ref} at $width x $height", hypot(a.x - b.x, a.y - b.y) >= 44f)
        }
    }

    @Test fun `icons stay on screen and apart on every phone`() {
        for (layout in HomeLayout.entries) for ((w, h) in listOf(411f to 918f, 360f to 740f, 393f to 852f, 360f to 640f)) check(layout, w, h)
    }

    @Test fun `without a drawer every app is somewhere, once`() {
        val plan = Homes.complete(HomePlan(listOf(HomeItem(ItemKind.APP, "o3"), HomeItem(ItemKind.APP, "gone")), listOf("u0")), usual + others)
        val all = plan.items.map { it.ref } + plan.dock
        assertEquals((usual + others).sorted(), all.sorted())
        assertEquals("the user's order comes first", "o3", plan.items.first().ref)
    }

    @Test fun `a new icon goes to a free spot`() {
        var plan = Homes.firstPlan(HomeLayout.FRAME, usual, others)
        repeat(6) { i ->
            val (x, y) = Homes.freeSpot(plan)
            assertTrue("spot $i", plan.items.filter { it.kind == ItemKind.APP }.none { hypot((it.x - x) * 411, (it.y - y) * 918) < 44 })
            plan = plan.copy(items = plan.items + HomeItem(ItemKind.APP, "n$i", x, y))
        }
    }

    @Test fun `moving in a list`() {
        assertEquals(listOf("b", "c", "a"), Homes.moved(listOf("a", "b", "c"), 0, 2))
        assertEquals(listOf("c", "a", "b"), Homes.moved(listOf("a", "b", "c"), 2, 0))
    }
}

class MagnetTest {
    private val column = listOf(Offset(50f, 100f), Offset(50f, 190f))
    private fun pull(x: Float, y: Float, icons: List<Offset> = column) = Magnet.pull(Offset(x, y), icons, icons, 400f, 900f)

    @Test fun `the third icon of a column repeats the gap of the first two`() {
        val pull = pull(54f, 286f)
        assertEquals(Offset(50f, 280f), pull.at)
        assertEquals(listOf(Magnet.Gap(100f, 190f), Magnet.Gap(190f, 280f)), pull.columnGaps)
        assertEquals("above too", Offset(50f, 10f), pull(48f, 5f).at)
    }

    @Test fun `a row works like a column`() {
        val pull = pull(247f, 803f, listOf(Offset(60f, 800f), Offset(150f, 800f)))
        assertEquals(Offset(240f, 800f), pull.at)
        assertEquals(2, pull.rowGaps.size)
    }

    @Test fun `a new column takes the gap of the others`() =
        assertEquals(Offset(300f, 490f), pull(303f, 494f, column + Offset(300f, 400f)).at)

    @Test fun `half-way between two icons`() = assertEquals(Offset(50f, 200f), pull(50f, 205f, listOf(Offset(50f, 100f), Offset(50f, 300f))).at)

    @Test fun `far from everything, nothing pulls`() {
        val pull = pull(120f, 330f)
        assertEquals(Offset(120f, 330f), pull.at)
        assertTrue(pull.guideX == null && pull.guideY == null && pull.columnGaps.isEmpty() && pull.rowGaps.isEmpty())
    }

    @Test fun `never over another icon`() = assertEquals(emptyList<Magnet.Gap>(), pull(50f, 150f).columnGaps)

    private fun items(vararg at: Pair<Float, Float>) = at.mapIndexed { i, (x, y) -> HomeItem(ItemKind.APP, "a$i", x / 400, y / 900) }

    @Test fun `gaps are shared out, and what stands apart stays apart`() {
        // A column of four placed by eye, then the bottom row, whose first icon is in the same column.
        val evened = Magnet.even(items(50f to 100f, 53f to 180f, 48f to 290f, 50f to 370f, 50f to 800f, 130f to 803f, 250f to 800f), 400f, 900f)
        assertEquals(listOf(100, 190, 280, 370), evened.take(4).map { (it.y * 900).roundToInt() })
        assertEquals(1, evened.take(4).map { (it.x * 400).roundToInt() }.toSet().size)
        assertEquals(listOf(50, 150, 250), evened.drop(4).map { (it.x * 400).roundToInt() })
        assertEquals(listOf(800, 800, 800), evened.drop(4).map { (it.y * 900).roundToInt() })
        assertEquals("doing it again changes nothing", evened, Magnet.even(evened, 400f, 900f))
    }

    @Test fun `widgets, the clock and lone icons do not move`() {
        val plan = listOf(HomeItem(ItemKind.CLOCK, "", .5f, .2f), HomeItem(ItemKind.WIDGET, "7", .5f, .45f, 200f, 100f)) + items(50f to 100f, 53f to 180f)
        assertEquals(plan, Magnet.even(plan, 400f, 900f))
    }
}

class CategoriesTest {
    private fun of(pkg: String, label: String = "", declared: Int = -1, roles: Set<String> = emptySet()) = AutoCategories.of(pkg, label, declared, roles)

    @Test fun `an app can be in several categories`() {
        assertEquals(setOf("media", "google"), of("com.google.android.apps.photos", "Photos"))
        assertEquals(setOf("com", "google"), of("com.google.android.gm", "Gmail", roles = setOf("com")))
    }

    @Test fun `what an app declares is used`() = assertEquals(setOf("games"), of("fr.studio.truc", "Truc", AutoCategories.GAME))

    @Test fun `names help when nothing else does`() {
        assertEquals(setOf("money"), of("fr.exemple.appli", "Ma Banque"))
        assertEquals(setOf("health"), of("fr.exemple.appli", "Carnet de santé"))
        assertTrue("travel" in of("fr.exemple.appli", "Itinéraires vélo"))
    }

    @Test fun `short words must match whole`() = assertEquals(setOf("tools"), of("com.exemple.business", "Businessplan"))

    @Test fun `everything lands somewhere`() = assertEquals(setOf("tools"), of("x.y.z", "Zzz"))

    @Test fun `our default categories exist`() {
        val known = Config.DEFAULT_CATEGORIES.map { it.id }.toSet()
        listOf(of("com.whatsapp"), of("com.waze"), of("fr.leboncoin"), of("io.homeassistant.companion"), of("com.netflix.mediaclient"), of("org.mozilla.firefox")).forEach {
            assertTrue("$it", known.containsAll(it))
        }
    }
}

class SearchTest {
    @Test fun `calculations`() {
        assertEquals("50", Calculator.evaluate("12,5*4"))
        assertEquals("14", Calculator.evaluate("(3+4)×2"))
        assertEquals("7", Calculator.evaluate("1+2x3"))
        assertEquals("0,3", Calculator.evaluate("0.1+0.2"))
        assertEquals("-6", Calculator.evaluate("2*-3"))
        assertEquals("1\u202f000\u202f000", Calculator.evaluate("10^6"))
        assertEquals("0,33333333", Calculator.evaluate("1/3"))
    }

    @Test fun `what is not a calculation is left to the search`() {
        for (text in listOf("06 39 98 01 23", "12", "3+", "(2+3", "1/0", "whatsapp", "2..3+1", "9^9999", "+")) assertNull(text, Calculator.evaluate(text))
    }

    @Test fun `matching prefers beginnings and ignores accents`() {
        assertEquals(listOf("Météo", "La météo", "Thermomètre"), listOf("Thermomètre", "La météo", "Météo", "Photos").matching("mete") { plain(it) }.plus("Thermomètre").distinct())
        assertEquals(4, match("gp", plain("Google Photos")))
        assertNull(match("zz", "google photos"))
    }

    @Test fun `phone numbers are found however they are written`() {
        assertTrue(phoneMatches("06 39", "+33 6 39 98 01 23"))
        assertTrue(phoneMatches("0639980123", "06.39.98.01.23"))
        assertFalse(phoneMatches("06", "+33 6 39 98 01 23"))
        assertFalse(phoneMatches("mars 2023", "06 39 98 20 23"))
    }

    @Test fun `suggestions are read, and rubbish is not`() {
        assertEquals(listOf("météo paris", "météo lyon"), WebSuggestions.parse("""["meteo",["météo paris","météo lyon"],[],{"x":1}]"""))
        assertEquals(emptyList<String>(), WebSuggestions.parse("<html>"))
        assertEquals(emptyList<String>(), WebSuggestions.parse("{}"))
    }
}

class NewsTest {
    private val rss = """<?xml version="1.0" encoding="UTF-8"?>
        <rss version="2.0" xmlns:media="http://search.yahoo.com/mrss/"><channel><title>Le site</title><link>https://site.fr</link>
        <item><title><![CDATA[L&#039;été & la mer]]></title><link>https://site.fr/1</link><pubDate>Fri, 25 Dec 2026 10:00:00 +0100</pubDate>
          <media:content url="http://img.fr/s.jpg" width="300"/><media:content url="http://img.fr/l.jpg" width="1200"/><media:content url="http://img.fr/xxl.jpg" width="4000"/></item>
        <item><title>Avec pièce jointe</title><link>https://site.fr/2</link><pubDate>Fri, 25 Dec 2026 09:00:00 GMT</pubDate><enclosure url="https://img.fr/2.jpg" type="image/jpeg"/></item>
        <item><title>Son</title><link>https://site.fr/3</link><pubDate>Fri, 25 Dec 2026 08:00:00 GMT</pubDate><enclosure url="https://img.fr/3.mp3" type="audio/mpeg"/><description>&lt;img src="https://img.fr/3.png"&gt; texte</description></item>
        <item><title>Sans date</title><link>https://site.fr/4</link></item>
        </channel></rss>"""

    @Test fun `rss articles, their dates and their best picture`() {
        val list = Rss.parse(rss.byteInputStream(), "Site")
        assertEquals(listOf("L'été & la mer", "Avec pièce jointe", "Son"), list.map { it.title })
        assertEquals(listOf("https://img.fr/l.jpg", "https://img.fr/2.jpg", "https://img.fr/3.png"), list.map { it.image })
        assertEquals("both dates are the same instant", list[0].time, list[1].time)
    }

    @Test fun `a feed cut short keeps its first articles`() = assertEquals(1, Rss.parse(rss.substringBefore("<item><title>Son").substringBefore("<item><title>Avec").byteInputStream(), "Site").size)

    @Test fun `atom`() {
        val atom = """<feed xmlns="http://www.w3.org/2005/Atom"><entry><title>Un</title><link rel="alternate" href="https://a.fr/1"/><updated>2026-12-25T09:00:00Z</updated></entry></feed>"""
        assertEquals("https://a.fr/1", Rss.parse(atom.byteInputStream(), "A").single().link)
    }

    @Test fun `one talkative source does not fill the page`() {
        fun list(source: String, start: Long, count: Int) = List(count) { Article("$source $it", source, "https://$source/$it", start - it) }
        val mixed = Rss.mix(listOf(list("a", 1000, 6), list("b", 500, 3), list("b", 500, 3)))
        assertEquals(9, mixed.size)
        assertEquals(listOf("a", "a", "b", "a", "a", "b", "a", "a", "b"), mixed.map { it.source })
    }

    @Test fun `sindry news absent or too slow leaves the standard feed, but not when it has nothing to show`() = runBlocking {
        val scope = CoroutineScope(SupervisorJob())
        val one = Article("Un", "A", "https://a.fr/1", 1)
        assertNull(scope.answerWithin(5_000) { null })
        assertEquals("everything is hidden: that is an answer", emptyList<Article>(), scope.answerWithin(5_000) { emptyList() })
        val start = System.nanoTime()
        assertNull(scope.answerWithin(100) { Thread.sleep(3_000); listOf(one) })
        assertTrue("a blocked read is not waited for", System.nanoTime() - start < 2_000_000_000)
        assertEquals("a link given twice is kept once", listOf(one), scope.answerWithin(5_000) { listOf(one, one.copy(title = "Bis")) })
    }
}

class SmallThingsTest {
    @Test fun `components of icon packs`() {
        assertEquals("com.a/com.a.Main", IconPacks.componentKey("ComponentInfo{com.a/com.a.Main}"))
        assertEquals("com.a/com.a.Main", IconPacks.componentKey("ComponentInfo{com.a/.Main}"))
        assertNull(IconPacks.componentKey(":CALENDAR"))
    }

    @Test fun `the tint follows the wallpaper, and a grey one gives no colour`() {
        assertEquals(240f, Look.tint(0xFF0000FF.toInt()).first, 1f)
        assertEquals(120f, Look.tint(0xFF00FF00.toInt()).first, 1f)
        assertEquals(0f, Look.tint(0xFF808080.toInt()).second, .001f)
    }
}

class NamesTest {
    @Test fun `an app is renamed, and gets its own name back`() {
        val renamed = Config().withName("a/.B", "  Banque ", "My Bank")
        assertEquals("Banque", renamed.names["a/.B"])
        assertEquals(renamed, ConfigJson.decodeFromString(Config.serializer(), ConfigJson.encodeToString(Config.serializer(), renamed)))
        assertTrue(renamed.withName("a/.B", " ", "My Bank").names.isEmpty())
        assertTrue(renamed.withName("a/.B", "My Bank", "My Bank").names.isEmpty())
    }
}

class IconLibraryTest {
    private fun lines(name: String) = File("src/main/assets/icons/$name.txt").readLines()
    private val library = IconLibrary(IconLibrary.icons(lines("brands")), IconLibrary.icons(lines("lines")), IconLibrary.icons(lines("solid")), IconLibrary.words(lines("words")))
    private val all = library.brands + library.lines + library.solid

    @Test fun `every icon can be drawn, and none is there twice`() {
        assertTrue("${all.size} icons", all.size > 20_000)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        for (icon in all) for (part in icon.text.substringAfter(';').split('|')) {
            assertTrue("${icon.id}: Android misplaces a relative move after a closed shape", 'm' !in part)
            assertTrue(icon.id, part[0] in "SFE" && PathParser().parsePathString(part.drop(1)).toNodes().isNotEmpty())
        }
    }

    @Test fun `icons are found in french and in english`() {
        fun first(query: String, count: Int = 5) = library.find(query, all).take(count).map { it.name }
        assertTrue("home" in first("maison"))
        assertTrue("home" in first("Maisons"))
        assertTrue("train" in first("train"))
        assertTrue("dog" in first("chien"))
        assertTrue("car" in first("car"))
        assertEquals("whatsapp", first("WhatsApp").first())
        assertTrue("phone-call" in first("telephone appel", 20))
        assertTrue("nothing but what was asked", first("zzzz").isEmpty())
        assertEquals("the logo in one word", "homeassistant", library.find("Home Assistant", library.brands).first().name)
    }

    @Test fun `every french word leads somewhere`() {
        val lost = IconLibrary.words(lines("words")).keys.filter { library.find(it, all).isEmpty() }
        assertTrue("$lost", lost.isEmpty())
    }
}

class ArrangementTest {
    private val apps = listOf("a", "b", "c", "d")
    private fun Config.show(tab: String = "com", list: List<String> = apps, recents: List<String> = emptyList()) = arranged(tab, list, recents)
    private fun Config.move(key: String, target: String, place: Drop.Place, tab: String = "com") = movedInDrawer(tab, show(tab), key, Drop(target, place))

    @Test fun `by name, then by last use`() {
        assertEquals(apps, Config().show())
        assertEquals(listOf("c", "a", "b", "d"), Config(drawerSort = DrawerSort.RECENT).show(recents = listOf("c", "gone", "a")))
    }

    @Test fun `moving an app makes the order the user's own, in this tab only`() {
        val moved = Config().move("d", "b", Drop.Place.BEFORE)
        assertEquals(DrawerSort.CUSTOM, moved.drawerSort)
        assertEquals(listOf("a", "d", "b", "c"), moved.show())
        assertEquals(apps, moved.show(""))
        assertEquals("a new app comes last", listOf("a", "d", "b", "c", "aa"), moved.show(list = listOf("a", "aa", "b", "c", "d")))
        assertEquals("the order is kept while another sort is used", moved.show(), moved.copy(drawerSort = DrawerSort.NAME).copy(drawerSort = DrawerSort.CUSTOM).show())
        assertEquals("dropped where it was", Config(), Config().move("b", "a", Drop.Place.AFTER))
    }

    @Test fun `folders are made, filled, sorted and undone`() {
        val made = Config().joinedInDrawer("com", apps, "d", "b", "1", "Dossier")
        assertEquals(listOf("folder:1", "a", "c"), made.show())
        assertEquals("only in its category", apps, made.show(""))
        assertEquals(listOf("b", "d"), made.show("folder:1", listOf("b", "d")))
        val inside = made.movedInDrawer("folder:1", listOf("b", "d"), "d", Drop("b", Drop.Place.BEFORE))
        assertEquals(listOf("d", "b"), inside.show("folder:1", listOf("b", "d")))
        val more = made.joinedInDrawer("com", made.show(), "a", "folder:1", "x", "x")
        assertEquals(listOf("folder:1", "c"), more.show())
        assertEquals(listOf("folder:1", "a", "c", "d"), more.withInFolder("1", "a", false).withInFolder("1", "d", false).show())
        assertEquals(apps, more.withoutFolder("1").show())
        assertEquals(more, ConfigJson.decodeFromString(Config.serializer(), ConfigJson.encodeToString(Config.serializer(), more)))
        assertTrue(more.withoutCategory("com").folders.isEmpty())
    }

    @Test fun `in the user's order, a folder takes the place of its first app and gives it back`() {
        val own = Config().move("d", "a", Drop.Place.BEFORE) // d a b c
        val made = own.joinedInDrawer("com", own.show(), "c", "a", "1", "Dossier")
        assertEquals(listOf("d", "folder:1", "b"), made.show())
        assertEquals(listOf("d", "folder:1", "c", "b"), made.withInFolder("1", "c", false).show())
        assertEquals(listOf("d", "a", "c", "b"), made.withoutFolder("1").show())
        assertEquals("a folder moves like an app", listOf("d", "b", "folder:1"), made.move("folder:1", "b", Drop.Place.AFTER).show())
    }

    @Test fun `an app is in one folder at most in each tab`() {
        val two = Config(folders = listOf(AppFolder("1", "Un", "com", listOf("a")), AppFolder("2", "Deux", "com"), AppFolder("3", "Trois", "", listOf("a"))))
        assertEquals(listOf(emptyList(), listOf("a"), listOf("a")), two.withInFolder("2", "a", true).folders.map { it.apps })
    }

    @Test fun `the middle of an icon joins, its sides move`() {
        val cells = listOf(Cell("a", 0f, 0f, 100f, 100f), Cell("b", 100f, 0f, 100f, 100f), Cell("c", 0f, 110f, 100f, 100f))
        assertEquals(Drop("b", Drop.Place.INTO), dropAt(cells, 150f, 50f, "a", true))
        assertEquals(Drop("b", Drop.Place.BEFORE), dropAt(cells, 110f, 50f, "a", true))
        assertEquals(Drop("b", Drop.Place.AFTER), dropAt(cells, 150f, 50f, "folder:1", false))
        assertEquals("past the end of the last line", Drop("c", Drop.Place.AFTER), dropAt(cells, 180f, 160f, "a", true))
        assertNull(dropAt(cells, 50f, 50f, "a", true))
    }
}

class OptionsTest {
    @Test fun `only what sindry news announces is offered`() {
        assertFalse(NewsOptions(emptySet(), emptyList()).onArticles)
        assertFalse("tags alone change nothing", NewsOptions(setOf("tags"), emptyList()).onArticles)
        assertTrue(NewsOptions(setOf("tags", "less"), emptyList()).onArticles)
        assertTrue(NewsOptions(setOf("hide_source"), emptyList()).onArticles)
        assertEquals("lists that do not match are ignored", 0, NewsOptions.themes(listOf("a", "b"), listOf("A"), listOf(true, false)).size)
        assertEquals("B", NewsOptions.themes(listOf("a", "b"), listOf("A", "B"), listOf(true, false))[1].name)
    }

    @Test fun `the clean home comes and goes`() {
        val clean = Config(layout = HomeLayout.ARC).cleanToggled()
        assertEquals(HomeLayout.MINIMAL, clean.layout)
        assertEquals(HomeLayout.ARC, clean.cleanToggled().layout)
        assertEquals("changed by hand in the meantime", HomeLayout.GRID, clean.copy(layout = HomeLayout.GRID).cleanToggled().cleanToggled().layout)
        assertEquals("never stuck in the minimal layout", HomeLayout.FRAME, Config(layout = HomeLayout.MINIMAL).cleanToggled().layout)
    }
}
