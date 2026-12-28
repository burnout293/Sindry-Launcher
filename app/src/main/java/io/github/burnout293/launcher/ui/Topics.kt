package io.github.burnout293.launcher.ui

import android.content.res.Resources
import io.github.burnout293.launcher.BuildConfig
import io.github.burnout293.launcher.R
import io.github.burnout293.launcher.apps.plain
import io.github.burnout293.launcher.data.Config
import io.github.burnout293.launcher.update.UpdateMode

/** The pages of the settings, in their order. [common]: the ones that all Sindry apps have. */
enum class Topic(val title: Int, val glyph: Int, val common: Boolean, private vararg val all: Part) {
    SETUP(R.string.setup, R.drawable.g_check, false, Part.STEPS, Part.NOW, Part.MOVE),
    HOME(R.string.home, R.drawable.g_house, false, Part.LAYOUT, Part.WALLPAPER),
    GESTURES(R.string.gestures, R.drawable.g_move, false, Part.GESTURES),
    ICONS(R.string.icons, R.drawable.g_shapes, false, Part.ATELIER, Part.STYLES, Part.SIZE, Part.INK, Part.COLORED, Part.SHAPE, Part.EFFECTS, Part.MOTION, Part.PACK, Part.HAND, Part.UNCOVERED, Part.BADGES),
    APPS(R.string.apps, R.drawable.g_layout_grid, false, Part.CATEGORIES, Part.HIDDEN),
    SEARCH(R.string.search, R.drawable.g_search, false, Part.SOURCES, Part.WEB, Part.KEYBOARD),
    NEWS(R.string.news, R.drawable.g_newspaper, false, Part.NEWS),
    LOOK(R.string.look, R.drawable.g_palette, true, Part.LOOK, Part.LOOK_CORE),
    UPDATES(R.string.updates, R.drawable.g_refresh_cw, true, Part.UPDATE_CORE, Part.UPDATE_MODE, Part.UPDATE_FOUND, Part.UPDATE_NEWS),
    BACKUP(R.string.backup, R.drawable.g_upload, true, Part.BACKUP, Part.BACKUP_FILE),
    ABOUT(R.string.about, R.drawable.g_info, true, Part.ABOUT, Part.LICENCES),
    ;

    fun parts(config: Config, core: ByCore = ByCore()): List<Part> = all.filter { it.here(config, core) }
}

/** What Sindry Core does in the place of the launcher, when it is there. */
data class ByCore(val updates: Boolean = false, val look: Boolean = false)

private infix fun Int.why(text: Int?) = this to text

/**
 * The parts of these pages. The pages are built from this list, and the search reads it: [settings]
 * are the names that can be found, each with its explanation if it has one, and [more] is the rest of the text.
 */
enum class Part(val title: Int, val why: Int?, val settings: List<Pair<Int, Int?>> = emptyList(), val more: List<Int> = emptyList()) {
    STEPS(
        R.string.setup, R.string.setup_why,
        listOf(
            R.string.step_home why R.string.step_home_why, R.string.step_pack why R.string.step_pack_why, R.string.step_badges why R.string.step_badges_why,
            R.string.step_lock why R.string.step_lock_why, R.string.step_contacts why R.string.step_contacts_why,
        ),
    ),
    NOW(R.string.gestures_now, R.string.gestures_now_why),
    MOVE(R.string.move_icon, R.string.move_icon_why),
    LAYOUT(
        R.string.layout, R.string.layout_why,
        listOf(
            R.string.layout_frame why R.string.layout_frame_why, R.string.layout_arc why R.string.layout_arc_why, R.string.layout_flower why R.string.layout_flower_why,
            R.string.layout_grid why R.string.layout_grid_why, R.string.layout_minimal why R.string.layout_minimal_why, R.string.layout_no_drawer why R.string.layout_no_drawer_why,
        ),
        listOf(R.string.layout_menu),
    ),
    WALLPAPER(R.string.wallpaper, R.string.wallpaper_why, listOf(R.string.change_wallpaper why null)),
    GESTURES(
        R.string.home_gestures, R.string.home_gestures_why,
        listOf(R.string.gesture_double, R.string.gesture_up, R.string.gesture_down, R.string.gesture_two_up, R.string.gesture_two_down, R.string.swipe_marks).map { it why null },
    ),
    ATELIER(R.string.atelier, R.string.atelier_why, listOf(R.string.atelier_open why null)),
    STYLES(
        R.string.styles, R.string.styles_why,
        listOf(
            R.string.ready_original why R.string.ready_original_why, R.string.ready_pure why R.string.ready_pure_why, R.string.ready_neon why R.string.ready_neon_why,
            R.string.ready_glass why R.string.ready_glass_why, R.string.ready_gold why R.string.ready_gold_why, R.string.ready_wallpaper why R.string.ready_wallpaper_why,
            R.string.ready_brands why R.string.ready_brands_why, R.string.ready_solid why R.string.ready_solid_why, R.string.ready_discreet why R.string.ready_discreet_why,
            R.string.style_keep why R.string.style_keep_why,
        ),
    ),
    SIZE(R.string.icon_sizes, null, listOf(R.string.icon_size why R.string.icon_size_why, R.string.icon_stroke why null)),
    INK(
        R.string.ink, null,
        listOf(
            R.string.ink_one why R.string.ink_one_why, R.string.ink_gradient why R.string.ink_gradient_why, R.string.ink_wallpaper why R.string.ink_wallpaper_why,
            R.string.ink_app why R.string.ink_app_why, R.string.paint_free why null,
        ),
    ),
    COLORED(
        R.string.colored, null,
        listOf(
            R.string.colored_keep why R.string.colored_keep_why, R.string.colored_tint why R.string.colored_tint_why, R.string.colored_flat why R.string.colored_flat_why,
            R.string.colored_outline why R.string.colored_outline_why,
        ),
    ),
    SHAPE(
        R.string.shape, null,
        listOf(R.string.shape_round, R.string.shape_squircle, R.string.shape_drop, R.string.fill_glass, R.string.fill_dark, R.string.fill_solid, R.string.fill_line).map { it why null },
    ),
    EFFECTS(R.string.effects, R.string.effects_why, listOf(R.string.effect_shadow, R.string.effect_halo, R.string.effect_relief, R.string.effect_opacity).map { it why null }),
    MOTION(R.string.motion, R.string.motion_why, listOf(R.string.motion_bounce, R.string.motion_breathe, R.string.motion_flow).map { it why null }),
    PACK(R.string.icon_pack, R.string.icon_pack_why, listOf(R.string.change_pack why null)),
    HAND(R.string.hand, R.string.hand_why, listOf(R.string.hand_reset why null)),
    UNCOVERED(R.string.uncovered, null, listOf(R.string.uncovered_white why null, R.string.icon_gray why null, R.string.icon_original why null)),
    BADGES(R.string.badges, null, listOf(R.string.badge_dot why null, R.string.badge_count why null)),
    CATEGORIES(R.string.categories, R.string.categories_why, listOf(R.string.edit_categories why null)),
    HIDDEN(R.string.hidden_apps, R.string.hidden_why),
    SOURCES(
        R.string.search_sources, null,
        listOf(R.string.contacts, R.string.direct_call, R.string.search_apps, R.string.search_calc, R.string.phone_settings, R.string.web).map { it why null },
    ),
    WEB(R.string.engine, null, listOf(R.string.suggestions why null)),
    KEYBOARD(R.string.keyboard, null, listOf(R.string.open_keyboard why null)),
    NEWS(R.string.news, R.string.news_why, listOf(R.string.news_page why null)),
    LOOK(
        R.string.look, null,
        listOf(
            R.string.style_glass why R.string.style_glass_why, R.string.style_ink why R.string.style_ink_why, R.string.style_wallpaper why R.string.style_wallpaper_why,
            R.string.immersive why R.string.immersive_why,
        ),
    ),
    LOOK_CORE(R.string.look, R.string.look_core, listOf(R.string.open_core why null, R.string.immersive why R.string.immersive_why)),
    UPDATE_CORE(R.string.updates, R.string.updates_core, listOf(R.string.open_core why null)),
    UPDATE_MODE(R.string.updates_mode, R.string.updates_why, listOf(R.string.updates_mobile why R.string.updates_mobile_why)),
    UPDATE_FOUND(R.string.updates_new, null, listOf(R.string.updates_check why null)),
    UPDATE_NEWS(R.string.updates_whats_new, null),
    BACKUP(R.string.backup, R.string.backup_why, listOf(R.string.export why null, R.string.restore why null)),
    BACKUP_FILE(R.string.backup_file, null, more = BACKED_UP + NOT_BACKED_UP),
    ABOUT(R.string.about, null, listOf(R.string.github why R.string.github_why), listOf(R.string.about_private)),
    LICENCES(R.string.licences, null, more = listOf(R.string.about_parts)),
    ;

    /** Badges need a service that the light edition does not have. */
    fun here(config: Config, core: ByCore): Boolean = when (this) {
        ATELIER -> config.packStyle != null
        BADGES -> BuildConfig.SERVICES
        WEB -> config.search.web
        LOOK -> !core.look
        LOOK_CORE -> core.look
        UPDATE_CORE -> core.updates
        UPDATE_MODE, UPDATE_FOUND -> !core.updates
        UPDATE_NEWS -> BuildConfig.NEWS.isNotEmpty()
        else -> true
    }
}

val BACKED_UP get() = listOf(R.string.backup_homes, R.string.backup_apps, R.string.backup_names, R.string.backup_rest)
val NOT_BACKED_UP get() = listOf(R.string.backup_no_widgets, R.string.backup_no_updates, R.string.backup_no_rights)

/** A setting found by the search: [text] is what the user reads, [part] where it is. */
data class Found(val topic: Topic, val part: Part, val text: String)

/** The settings that contain [query], best first: names of pages, then parts, settings, explanations. */
fun findSettings(query: String, resources: Resources, config: Config, core: ByCore = ByCore()): List<Found> {
    val key = tight(query.trim())
    if (key.isEmpty()) return emptyList()
    val absent = buildSet {
        if (!BuildConfig.SERVICES) addAll(listOf(R.string.step_badges, R.string.step_lock))
        if (!config.search.contacts) add(R.string.direct_call)
        if (config.search.engine.suggest == null) add(R.string.suggestions)
    }
    fun text(id: Int) = if (id == R.string.suggestions) resources.getString(id, config.search.engine.label) else resources.getString(id)
    return Topic.entries.flatMap { topic ->
        topic.parts(config, core).mapIndexedNotNull { i, part ->
            val title = text(part.title)
            val words = buildList {
                fun add(weight: Int, words: String, shown: String = words) = rank(key, tight(words))?.let { add(weight + it to shown) }
                if (i == 0) add(0, text(topic.title))
                add(2, title)
                part.settings.filter { it.first !in absent }.forEach { (name, why) ->
                    add(4, text(name))
                    if (why != null) add(6, text(why), text(name))
                }
                if (part == Part.UPDATE_MODE) UpdateMode.entries.forEach { add(4, it.label) }
                if (part == Part.UPDATE_NEWS) add(8, BuildConfig.NEWS, title)
                (listOfNotNull(part.why) + part.more).forEach { add(8, text(it), title) }
            }
            words.minByOrNull { it.first }?.let { (rank, shown) -> rank to Found(topic, part, shown) }
        }
    }.sortedBy { it.first }.map { it.second }.distinctBy { it.topic to it.text }
}

private val HYPHEN = Regex("(?<=[a-z0-9])-(?=[a-z0-9])")

/** Without what people do not type: accents, capitals, the hyphen of "Wi-Fi", curly apostrophes. */
private fun tight(text: String) = plain(text).replace(HYPHEN, "").replace('’', '\'')

/** 0 at the start of a word, 1 elsewhere or when the words are not next to each other. */
private fun rank(key: String, text: String): Int? = when {
    Regex("(?<![a-z0-9])" + Regex.escape(key)).containsMatchIn(text) -> 0
    key in text || key.split(' ').all { it in text } -> 1
    else -> null
}
