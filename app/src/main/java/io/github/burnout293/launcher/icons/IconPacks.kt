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

/** An installed icon pack: the list of its drawables, and which app each is for. */
class IconPack(val pkg: String, private val resources: Resources, private val byComponent: Map<String, String>) {
    /** Everything it draws, for the icon picker. */
    val names: List<String> = byComponent.values.distinct().sorted()

    fun nameFor(pkg: String, cls: String): String? = byComponent["$pkg/$cls"]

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

    fun load(context: Context, pkg: String): IconPack? {
        val resources = try {
            context.packageManager.getResourcesForApplication(pkg)
        } catch (_: PackageManager.NameNotFoundException) {
            return null
        }
        return try {
            val id = resources.getIdentifier("appfilter", "xml", pkg)
            val map = if (id != 0) {
                resources.getXml(id).use(::readFilter)
            } else {
                resources.assets.open("appfilter.xml").use { stream ->
                    readFilter(XmlPullParserFactory.newInstance().newPullParser().apply { setInput(stream, null) })
                }
            }
            IconPack(pkg, resources, map)
        } catch (e: java.io.IOException) {
            Log.w("IconPacks", "$pkg has no list of icons", e)
            null
        } catch (e: XmlPullParserException) {
            Log.w("IconPacks", "$pkg has an unreadable list of icons", e)
            null
        }
    }

    private fun readFilter(parser: XmlPullParser): Map<String, String> {
        val map = HashMap<String, String>()
        while (parser.next() != XmlPullParser.END_DOCUMENT) {
            if (parser.eventType != XmlPullParser.START_TAG || parser.name != "item") continue
            val key = componentKey(parser.getAttributeValue(null, "component") ?: continue) ?: continue
            map.putIfAbsent(key, parser.getAttributeValue(null, "drawable") ?: continue)
        }
        return map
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
