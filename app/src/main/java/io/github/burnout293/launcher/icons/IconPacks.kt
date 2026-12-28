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

/** An installed icon pack, with the drawings it gives to [apps]: a pack knows tens of thousands of others. */
class IconPack(val pkg: String, private val resources: Resources, val apps: Set<String>, private val byComponent: Map<String, String>) {
    private val sindry get() = pkg == SindryPack.PACKAGE

    // An app often only renames its activity. The drawing its other activities have most often is the best guess.
    private val byApp: Map<String, String> = if (!sindry) emptyMap() else byComponent.entries.groupBy({ it.key.substringBefore('/') }, { it.value })
        .mapValues { (_, names) -> names.groupingBy { it }.eachCount().maxBy { it.value }.key }

    /** The drawings that suit an app, best first. [choices]: those the user made in the pack itself. */
    fun namesFor(app: String, cls: String, choices: Map<String, String> = emptyMap()): List<String> =
        listOfNotNull(choices["$app/$cls"], byComponent["$app/$cls"], byApp[app]).distinct()

    fun drawable(name: String): Drawable? {
        val id = resources.getIdentifier(name, "drawable", pkg)
        if (id == 0) return null
        return try {
            ResourcesCompat.getDrawable(resources, id, null)
        } catch (_: Resources.NotFoundException) {
            null
        }
    }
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

    fun load(context: Context, pkg: String, apps: Set<String>): IconPack? {
        val resources = resources(context, pkg) ?: return null
        return filter(resources, pkg) { it.substringBefore('/') in apps }?.let { IconPack(pkg, resources, apps, it) }
    }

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
        val named = filter(resources, pkg) { true }?.values.orEmpty()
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

    fun readFilter(parser: XmlPullParser, keep: (String) -> Boolean): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.name != "item") continue
            val key = componentKey(parser.getAttributeValue(null, "component") ?: continue) ?: continue
            if (keep(key)) map.putIfAbsent(key, parser.getAttributeValue(null, "drawable") ?: continue)
        }
        return map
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
