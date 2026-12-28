package io.github.burnout293.launcher.icons

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.drawable.Drawable
import android.util.Log
import androidx.core.content.res.ResourcesCompat
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import org.xmlpull.v1.XmlPullParserFactory

data class PackInfo(val pkg: String, val label: String)

/**
 * What a pack gives to [apps], "package/activity" to a drawing: it knows tens of thousands of others.
 * [days]: to the start of the name of 31 drawings, one for each day of the month. [stamp]: when the pack was last updated.
 * [loose]: what it has for one activity of an app suits the others.
 */
class PackFilter(
    val icons: Map<String, String>, val days: Map<String, String> = emptyMap(), val apps: Set<String> = emptySet(), val stamp: Long = 0, loose: Boolean = false,
) {
    // An app often only renames its activity. The drawing its other activities have most often is the best guess.
    private val byApp = if (loose) mostly(icons) else emptyMap()
    private val daysByApp = if (loose) mostly(days) else emptyMap()

    private fun mostly(names: Map<String, String>) = names.entries.groupBy({ it.key.substringBefore('/') }, { it.value })
        .mapValues { (_, all) -> all.groupingBy { it }.eachCount().maxBy { it.value }.key }

    /** The drawings that suit an app on this [day] of the month, best first. [choices]: those the user made in the pack itself. */
    fun namesFor(app: String, cls: String, day: Int, choices: Map<String, String> = emptyMap()): List<String> {
        val key = "$app/$cls"
        return listOfNotNull(choices[key], days[key]?.let { it + day }, icons[key], daysByApp[app]?.let { it + day }, byApp[app]).distinct()
    }

    /** Whether its icon may change from one day to the next. */
    fun followsDay(app: String, cls: String) = "$app/$cls" in days || app in daysByApp
}

/** An installed icon pack. [stamp]: when it was last updated. */
class IconPack(val pkg: String, val resources: Resources, val stamp: Long) {
    fun drawable(name: String): Drawable? {
        val id = resources.getIdentifier(name, "drawable", pkg)
        if (id == 0) return null
        return try {
            ResourcesCompat.getDrawable(resources, id, null)
        } catch (_: Resources.NotFoundException) {
            null
        }
    }

    /** The same drawing as lines, to choose their thickness; null when it is not made that way. */
    fun lines(name: String): LineVector? = resources.getIdentifier(name, "drawable", pkg).takeIf { it != 0 }?.let { LineVector.read(resources, it) }
}

object IconPacks {
    // Packs announce themselves with the marks of the launchers they were first made for.
    private val MARKS = listOf(
        "org.adw.launcher.THEMES", "org.adw.launcher.icons.ACTION_PICK_ICON", "com.gau.go.launcherex.theme", "com.novalauncher.THEME",
        "com.anddoes.launcher.THEME", "com.teslacoilsw.launcher.THEME", "com.fede.launcher.THEME_ICONPACK", "ginlemon.smartlauncher.THEMES",
    )

    fun installed(context: Context): List<PackInfo> {
        val packages = context.packageManager
        return MARKS.flatMap { packages.queryIntentActivities(Intent(it), 0) + if (it.endsWith("THEME")) packages.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(it), 0) else emptyList() }
            .map { PackInfo(it.activityInfo.packageName, it.activityInfo.applicationInfo.loadLabel(packages).toString()) }
            .distinctBy { it.pkg }.sortedBy { it.label.lowercase() }
    }

    private fun resources(context: Context, pkg: String): Resources? = try {
        context.packageManager.getResourcesForApplication(pkg)
    } catch (_: PackageManager.NameNotFoundException) {
        null
    }

    fun open(context: Context, pkg: String): IconPack? = resources(context, pkg)?.let { IconPack(pkg, it, stamp(context, pkg)) }

    private fun stamp(context: Context, pkg: String) = try {
        context.packageManager.getPackageInfo(pkg, 0).lastUpdateTime
    } catch (_: PackageManager.NameNotFoundException) {
        0
    }

    /** What the pack has for [apps]. Seconds of work on a slow phone: see [PackNotes]. Null when it says nothing of apps. */
    fun filter(pack: IconPack, apps: Set<String>): PackFilter? =
        filter(pack.resources, pack.pkg) { it.substringBefore('/') in apps }?.let { PackFilter(it.icons, it.days, apps, pack.stamp, pack.pkg == SindryPack.PACKAGE) }

    /** Everything the pack lets the user choose. Up to several megabytes: only while an icon is being chosen. */
    fun catalogue(context: Context, pkg: String): PackCatalogue? {
        val resources = resources(context, pkg) ?: return null
        if (pkg == SindryPack.PACKAGE) try {
            fun <T> lines(name: String, use: (Sequence<String>) -> T) = resources.assets.open("sindry/$name.tsv").bufferedReader().useLines(use)
            val categories = lines("categories") { it.toList() }
            return lines("icones") { PackCatalogue.sindry(it, categories.asSequence()) }
        } catch (e: java.io.IOException) {
            Log.w("IconPacks", "$pkg has no list of words", e)
        }
        val named = filter(resources, pkg) { true }?.icons?.values.orEmpty()
        val listed = xml(resources, pkg, "drawable", ::readDrawings).orEmpty()
        return PackCatalogue.of(listed, named).takeIf { it.icons.isNotEmpty() }
    }

    private fun filter(resources: Resources, pkg: String, keep: (String) -> Boolean) = xml(resources, pkg, "appfilter") { readFilter(it, keep) }

    /** Reads a list of the pack, wherever it put it. Null when it has none. */
    private fun <T> xml(resources: Resources, pkg: String, name: String, read: (XmlPullParser) -> T): T? {
        return try {
            val id = resources.getIdentifier(name, "xml", pkg)
            if (id != 0) {
                resources.getXml(id).use(read)
            } else {
                resources.assets.open("$name.xml").use { stream ->
                    read(XmlPullParserFactory.newInstance().newPullParser().apply { setInput(stream, null) })
                }
            }
        } catch (e: java.io.IOException) {
            Log.w("IconPacks", "$pkg has no $name: ${e.message}")
            null
        } catch (e: XmlPullParserException) {
            Log.w("IconPacks", "$pkg has an unreadable $name", e)
            null
        }
    }

    fun readFilter(parser: XmlPullParser, keep: (String) -> Boolean): PackFilter {
        val icons = LinkedHashMap<String, String>()
        val days = HashMap<String, String>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            val tag = parser.name
            if (tag != "item" && tag != "calendar") continue
            val key = componentKey(parser.getAttributeValue(null, "component") ?: continue) ?: continue
            if (!keep(key)) continue
            if (tag == "item") icons.putIfAbsent(key, parser.getAttributeValue(null, "drawable") ?: continue)
            else days.putIfAbsent(key, parser.getAttributeValue(null, "prefix")?.ifEmpty { null } ?: continue)
        }
        return PackFilter(icons, days)
    }

    /** drawable.xml: titles of categories, each followed by its drawings. */
    fun readDrawings(parser: XmlPullParser): List<Pair<String, List<String>>> {
        val all = LinkedHashMap<String, MutableList<String>>()
        var title = ""
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG) continue
            if (parser.name == "category") title = parser.getAttributeValue(null, "title").orEmpty().trim()
            if (parser.name == "item") all.getOrPut(title) { ArrayList() } += parser.getAttributeValue(null, "drawable") ?: continue
        }
        return all.map { it.key to it.value }
    }

    /** "ComponentInfo{package/class}" to "package/class", with the full class name. */
    fun componentKey(text: String): String? {
        val inside = text.substringAfter('{', "").substringBefore('}', "")
        val pkg = inside.substringBefore('/', "")
        val cls = inside.substringAfter('/', "")
        if (pkg.isEmpty() || cls.isEmpty()) return null
        return "$pkg/" + if (cls.startsWith('.')) pkg + cls else cls
    }
}
