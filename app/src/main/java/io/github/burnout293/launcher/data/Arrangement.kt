package io.github.burnout293.launcher.data

import kotlinx.serialization.Serializable

/** How the apps are sorted in the drawer, its categories and its folders. */
enum class DrawerSort { NAME, RECENT, CUSTOM }

/** Some apps of one tab of the drawer, behind a single icon. [tab] is a category, or "" for all the apps. */
@Serializable
data class AppFolder(val id: String, val name: String, val tab: String, val apps: List<String> = emptyList()) {
    val key: String get() = PREFIX + id

    companion object {
        const val PREFIX = "folder:"

        fun idOf(key: String): String? = key.removePrefix(PREFIX).takeIf { it != key }
    }
}

/** Where something is dropped: beside [target], or on it. */
data class Drop(val target: String, val place: Place) {
    enum class Place { BEFORE, AFTER, INTO }
}

/** A cell of the grid on the screen. */
data class Cell(val key: String, val x: Float, val y: Float, val w: Float, val h: Float)

/** The middle of an icon joins it, its sides are for going between two icons. Null when nothing would change. */
fun dropAt(cells: List<Cell>, x: Float, y: Float, dragged: String, joins: Boolean): Drop? {
    val cell = cells.minByOrNull { c ->
        val dx = maxOf(c.x - x, 0f, x - c.x - c.w)
        // Rows come first: at the end of a line, the closest cell is the last of this line.
        val dy = maxOf(c.y - y, 0f, y - c.y - c.h)
        dx + dy * 100
    } ?: return null
    if (cell.key == dragged) return null
    val across = (x - cell.x) / cell.w
    val inside = y in cell.y..cell.y + cell.h
    return Drop(cell.key, if (joins && inside && across in .27f.. .73f) Drop.Place.INTO else if (across < .5f) Drop.Place.BEFORE else Drop.Place.AFTER)
}

private fun Config.order(tab: String): List<String>? =
    AppFolder.idOf(tab)?.let { id -> folders.firstOrNull { it.id == id }?.apps } ?: drawerOrder[tab]

/**
 * What a tab, or the inside of a folder, shows from top to bottom: keys of apps and of folders.
 * [apps] are the visible ones, by name; [recents] the last ones opened.
 */
fun Config.arranged(tab: String, apps: List<String>, recents: List<String>): List<String> {
    val here = folders.filter { it.tab == tab }
    val away = here.flatMapTo(HashSet()) { it.apps }
    val loose = apps.filter { it !in away }
    val plain = here.sortedBy { it.name.lowercase() }.map { it.key } + loose
    return when (drawerSort) {
        DrawerSort.NAME -> plain
        DrawerSort.RECENT -> {
            val rank = recents.withIndex().associate { it.value to it.index }
            plain.sortedBy { if (AppFolder.idOf(it) != null) -1 else rank[it] ?: Int.MAX_VALUE }
        }
        DrawerSort.CUSTOM -> {
            val rank = order(tab)?.withIndex()?.associate { it.value to it.index } ?: return plain
            plain.sortedBy { rank[it] ?: Int.MAX_VALUE } // New apps come last.
        }
    }
}

/** Puts [key] beside [drop]. [shown] is what the tab shows now; moving anything makes this order the user's own. */
fun Config.movedInDrawer(tab: String, shown: List<String>, key: String, drop: Drop): Config {
    val rest = shown - key
    val at = rest.indexOf(drop.target)
    if (at < 0) return this
    val next = rest.toMutableList().apply { add(if (drop.place == Drop.Place.BEFORE) at else at + 1, key) }
    if (next == shown) return this
    val folder = AppFolder.idOf(tab)
    return if (folder != null) copy(drawerSort = DrawerSort.CUSTOM, folders = folders.map { if (it.id == folder) it.copy(apps = next + (it.apps - next.toSet())) else it })
    else copy(drawerSort = DrawerSort.CUSTOM, drawerOrder = drawerOrder + (tab to next))
}

/** Drops the app [key] on [target]: into this folder, or into a new one with this app. */
fun Config.joinedInDrawer(tab: String, shown: List<String>, key: String, target: String, id: String, name: String): Config {
    AppFolder.idOf(target)?.let { return withInFolder(it, key, true) }
    val folder = AppFolder(id, name, tab, listOf(target, key))
    val others = folders.map { if (it.tab == tab) it.copy(apps = it.apps - setOf(target, key)) else it }
    val order = if (tab in drawerOrder || drawerSort == DrawerSort.CUSTOM) drawerOrder + (tab to (shown - key).map { if (it == target) folder.key else it }) else drawerOrder
    return copy(folders = others + folder, drawerOrder = order)
}

fun Config.withInFolder(id: String, app: String, inside: Boolean): Config {
    val folder = folders.firstOrNull { it.id == id } ?: return this
    val next = folders.map {
        when {
            it.id == id -> it.copy(apps = if (inside) it.apps - app + app else it.apps - app)
            // An app is in one folder at most in each tab.
            inside && it.tab == folder.tab -> it.copy(apps = it.apps - app)
            else -> it
        }
    }
    val order = drawerOrder[folder.tab]?.minus(app)?.flatMap { if (it == folder.key && !inside) listOf(it, app) else listOf(it) }
    return copy(folders = next, drawerOrder = if (order == null) drawerOrder else drawerOrder + (folder.tab to order))
}

/** The apps go back where the folder was. */
fun Config.withoutFolder(id: String): Config {
    val folder = folders.firstOrNull { it.id == id } ?: return this
    val order = drawerOrder[folder.tab]?.flatMap { if (it == folder.key) folder.apps else listOf(it) }
    return copy(folders = folders - folder, drawerOrder = if (order == null) drawerOrder else drawerOrder + (folder.tab to order))
}
