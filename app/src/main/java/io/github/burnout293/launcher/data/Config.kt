package io.github.burnout293.launcher.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

enum class HomeLayout { FRAME, ARC, FLOWER, GRID, MINIMAL, NO_DRAWER }

enum class LookStyle { GLASS, INK, WALLPAPER }

enum class IconShape { NONE, ROUND, SQUIRCLE, DROP }

/** What to do with apps the icon pack does not cover. */
enum class Uncovered { WHITE, GRAY, ORIGINAL }

enum class BadgeMode { DOT, COUNT, NONE }

enum class HomeGesture { DOUBLE_TAP, UP, DOWN, TWO_UP, TWO_DOWN }

enum class Direction { UP, DOWN, LEFT, RIGHT }

enum class Engine(val label: String, val search: String, val suggest: String?) {
    GOOGLE("Google", "https://www.google.com/search?q=", "https://suggestqueries.google.com/complete/search?client=firefox&hl=fr&q="),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q=", "https://duckduckgo.com/ac/?type=list&q="),
    QWANT("Qwant", "https://www.qwant.com/?q=", null),
    BING("Bing", "https://www.bing.com/search?q=", "https://api.bing.com/osjson.aspx?query="),
}

/** [glyph] is the name of one of the first icons, or a whole drawing of the library. */
@Serializable
data class Category(val id: String, val name: String, val glyph: String)

enum class ItemKind { APP, GROUP, CLOCK, WIDGET }

/**
 * Something on the home screen. [x] and [y] are the centre, as fractions of the screen; only
 * the free layout uses them, the others place items in order. [w] and [h] are in dp, for widgets.
 */
@Serializable
data class HomeItem(
    val kind: ItemKind,
    /** App key, category id or widget id. */
    val ref: String = "",
    val x: Float = 0f,
    val y: Float = 0f,
    val w: Float = 0f,
    val h: Float = 0f,
) {
    val id: String get() = "$kind:$ref"
}

@Serializable
data class HomePlan(val items: List<HomeItem> = emptyList(), val dock: List<String> = emptyList())

@Serializable
data class SearchOptions(
    val contacts: Boolean = true,
    val apps: Boolean = true,
    val web: Boolean = true,
    val suggestions: Boolean = true,
    val calculator: Boolean = true,
    val system: Boolean = true,
    val engine: Engine = Engine.GOOGLE,
    val openKeyboard: Boolean = true,
    val directCall: Boolean = false,
)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Config(
    val layout: HomeLayout = HomeLayout.FRAME,
    val style: LookStyle = LookStyle.GLASS,
    val shape: IconShape = IconShape.NONE,
    val iconStyle: IconStyle = IconStyle(),
    val myStyles: List<SavedStyle> = emptyList(),
    /** The launcher's own style, put aside while Sindry Icon Pack keeps the one in use. */
    val ownStyle: IconLook? = null,
    /** Belongs to one phone: not in the backups. */
    val packStyle: PackStyle? = null,
    val uncovered: Uncovered = Uncovered.WHITE,
    val badges: BadgeMode = BadgeMode.DOT,
    val swipeMarks: Boolean = true,
    val immersive: Boolean = false,
    val news: Boolean = true,
    val iconPack: String = "",
    /** App key to icon: "pack:<package>/<drawable>", "original", "gray", "white", or a drawing of the library. */
    val iconOverrides: Map<String, String> = emptyMap(),
    /** App key to the name the user gave it. */
    val names: Map<String, String> = emptyMap(),
    val gestures: Map<HomeGesture, String> = DEFAULT_GESTURES,
    /** App key to the action of each direction. */
    val swipes: Map<String, Map<Direction, String>> = emptyMap(),
    val categories: List<Category> = DEFAULT_CATEGORIES,
    /** App key to its categories, once the user has chosen them; other apps are sorted automatically. */
    val sorted: Map<String, List<String>> = emptyMap(),
    val hidden: Set<String> = emptySet(),
    val drawerSort: DrawerSort = DrawerSort.NAME,
    /** Category, or "" for all the apps, to the order the user gave: app keys and folder keys. */
    val drawerOrder: Map<String, List<String>> = emptyMap(),
    val folders: List<AppFolder> = emptyList(),
    /** Always written: this is how a backup is recognised. */
    @EncodeDefault val homes: Map<HomeLayout, HomePlan> = emptyMap(),
    val search: SearchOptions = SearchOptions(),
    val welcomed: Boolean = false,
) {
    val home: HomePlan get() = homes[layout] ?: HomePlan()

    fun withHome(change: (HomePlan) -> HomePlan): Config = copy(homes = homes + (layout to change(home)))

    fun gesture(gesture: HomeGesture): String = gestures[gesture] ?: DEFAULT_GESTURES.getValue(gesture)

    fun withSwipe(app: String, direction: Direction, action: String): Config {
        val next = swipes[app].orEmpty().let { if (action == Action.NONE) it - direction else it + (direction to action) }
        return copy(swipes = if (next.isEmpty()) swipes - app else swipes + (app to next))
    }

    /** An empty [name], or the [own] name of the app, undoes the change. */
    fun withName(app: String, name: String, own: String): Config {
        val next = name.trim().take(60)
        return copy(names = if (next.isEmpty() || next == own) names - app else names + (app to next))
    }

    fun withoutCategory(id: String): Config = copy(
        categories = categories.filterNot { it.id == id },
        sorted = sorted.mapValues { (_, list) -> list - id },
        drawerOrder = drawerOrder - id,
        folders = folders.filterNot { it.tab == id },
        homes = homes.mapValues { (_, plan) ->
            plan.copy(items = plan.items.filterNot { it.kind == ItemKind.GROUP && it.ref == id })
        },
    )

    /** Widgets belong to one phone, as what its icon pack said: they mean nothing on another one. */
    fun portable(): Config = copy(
        packStyle = null,
        homes = homes.mapValues { (_, plan) -> plan.copy(items = plan.items.filterNot { it.kind == ItemKind.WIDGET }) },
    )

    companion object {
        val DEFAULT_GESTURES = mapOf(
            HomeGesture.DOUBLE_TAP to Action.LOCK,
            HomeGesture.UP to Action.DRAWER,
            HomeGesture.DOWN to Action.SHADE,
            HomeGesture.TWO_UP to Action.HIDDEN,
            HomeGesture.TWO_DOWN to Action.NEXT_WALLPAPER,
        )

        val DEFAULT_CATEGORIES = listOf(
            Category("com", "Communication", "message-circle"),
            Category("media", "Médias", "image"),
            Category("google", "Google", "folder"),
            Category("web", "Internet", "globe"),
            Category("money", "Finances", "banknote"),
            Category("travel", "Trajets", "navigation"),
            Category("work", "Travail", "briefcase"),
            Category("shop", "Achats", "shopping-bag"),
            Category("house", "Maison", "house"),
            Category("health", "Santé", "heart"),
            Category("games", "Jeux", "gamepad-2"),
            Category("tools", "Utilitaires", "shapes"),
        )
    }
}

/** What a gesture does, written as one line of text so that it is easy to store. */
object Action {
    const val NONE = "none"
    const val LOCK = "lock"
    const val DRAWER = "drawer"
    const val SEARCH = "search"
    const val NEWS = "news"
    const val SHADE = "shade"
    const val HIDDEN = "hidden"
    const val NEXT_WALLPAPER = "nextwallpaper"
    const val SETTINGS = "settings"

    val SIMPLE = listOf(NONE, LOCK, DRAWER, SEARCH, NEWS, SHADE, HIDDEN, NEXT_WALLPAPER, SETTINGS)

    fun app(key: String) = "app:$key"
    fun category(id: String) = "cat:$id"

    /** [label] is kept for display: shortcuts can only be read while we are the default launcher. */
    fun shortcut(pkg: String, id: String, user: Long, label: String) = "sc:$pkg|$user|${label.replace('|', ' ')}|$id"

    data class Shortcut(val pkg: String, val user: Long, val label: String, val id: String)

    fun appOf(action: String): String? = action.removePrefix("app:").takeIf { it != action }
    fun categoryOf(action: String): String? = action.removePrefix("cat:").takeIf { it != action }
    fun shortcutOf(action: String): Shortcut? {
        if (!action.startsWith("sc:")) return null
        val parts = action.substring(3).split('|', limit = 4)
        return if (parts.size == 4) Shortcut(parts[0], parts[1].toLongOrNull() ?: 0, parts[2], parts[3]) else null
    }
}
