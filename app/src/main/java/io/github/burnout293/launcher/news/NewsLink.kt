package io.github.burnout293.launcher.news

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.Log

/** What Sindry News lets the launcher change; only what it announces is offered. */
data class NewsOptions(val methods: Set<String>, val themes: List<Theme>) {
    data class Theme(val id: String, val name: String, val on: Boolean)

    operator fun contains(method: String) = method in methods

    /** True when an article has a menu. */
    val onArticles: Boolean get() = tags || HIDE in this
    val tags: Boolean get() = TAGS in this && (MORE in this || LESS in this)

    companion object {
        const val OPTIONS = "options"
        const val TAGS = "tags"
        const val MORE = "more"
        const val LESS = "less"
        const val HIDE = "hide_source"
        const val THEME = "set_theme"
        const val UNDO = "undo"
        const val REFRESH = "refresh"

        fun themes(ids: List<String>, names: List<String>, on: List<Boolean>): List<Theme> =
            if (ids.size != names.size || ids.size != on.size) emptyList() else ids.indices.map { Theme(ids[it], names[it], on[it]) }
    }
}

/** [message] says why not, in a short sentence for the user; null when Sindry News gave no reason. */
data class NewsAnswer(val ok: Boolean, val message: String? = null, val tags: List<String> = emptyList())

/** Asks Sindry News for changes, as described in docs/SINDRY-NEWS.md. To be used away from the main thread. */
class NewsLink(private val context: Context) {
    private fun call(method: String, arg: String?, extras: Bundle?): Bundle? = try {
        context.contentResolver.call(FEED, method, arg, extras)?.apply { classLoader = NewsLink::class.java.classLoader }
    } catch (e: RuntimeException) {
        // Absent, older, or not signed with the same key.
        Log.w("News", "Sindry News refused $method", e)
        null
    }

    fun options(): NewsOptions? = call(NewsOptions.OPTIONS, null, null)?.takeIf { it.getBoolean("ok") }?.let { b ->
        NewsOptions(
            b.getStringArray("methods").orEmpty().toSet(),
            NewsOptions.themes(b.getStringArray("theme_ids").orEmpty().toList(), b.getStringArray("theme_names").orEmpty().toList(), b.getBooleanArray("theme_on")?.toList().orEmpty()),
        )
    }

    fun ask(method: String, arg: String?, extras: Bundle? = null): NewsAnswer {
        val b = call(method, arg, extras) ?: return NewsAnswer(false)
        return NewsAnswer(b.getBoolean("ok"), b.getString("message"), b.getStringArray("tags").orEmpty().toList())
    }

    companion object {
        val FEED: Uri = Uri.parse("content://${NewsRepository.SINDRY_NEWS}.feed")
    }
}
