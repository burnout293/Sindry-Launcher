package io.github.burnout293.launcher.icons

import android.content.Context
import io.github.burnout293.launcher.apps.plain
import java.lang.ref.SoftReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** [id] is "set:name", [data] the paths. */
class LibraryIcon(val id: String, private val data: String) {
    val name: String get() = id.substringAfter(':')
    val text: String get() = "${Drawing.PREFIX}$id;$data"
}

/** Thousands of free icons that come with the launcher; tools/icons.mjs writes them. */
class IconLibrary(val brands: List<LibraryIcon>, val lines: List<LibraryIcon>, val solid: List<LibraryIcon>, private val words: Map<String, List<String>>) {
    fun find(query: String, among: List<LibraryIcon>): List<LibraryIcon> {
        val search = IconSearch(query, words)
        return among.mapNotNull { icon -> search.rank(icon.name)?.let { it to icon } }
            .sortedWith(compareBy({ it.first }, { it.second.name.length })).map { it.second }
    }

    companion object {
        private val lock = Mutex()

        // Several megabytes, only useful while an icon is being chosen.
        private var kept = SoftReference<IconLibrary>(null)

        suspend fun get(context: Context): IconLibrary = lock.withLock {
            kept.get() ?: withContext(Dispatchers.IO) {
                fun lines(name: String) = context.assets.open("icons/$name.txt").bufferedReader().useLines { it.toList() }
                IconLibrary(icons(lines("brands")), icons(lines("lines")), icons(lines("solid")), words(lines("words"))).also { kept = SoftReference(it) }
            }
        }

        fun icons(lines: List<String>): List<LibraryIcon> = lines.map { LibraryIcon(it.substringBefore('\t'), it.substringAfter('\t')) }

        fun words(lines: List<String>): Map<String, List<String>> = lines.associate { it.substringBefore('=') to it.substringAfter('=').split(' ') }
    }
}

/** Finds icons by their English name, or by a French word that [words] translates. */
class IconSearch(query: String, words: Map<String, List<String>>) {
    private class Option(val word: String, val cost: Int)

    private val typed = plain(query).split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
    private val whole = typed.joinToString("")
    private val options: List<List<Option>> = typed.map { word ->
        val exact = words[word] ?: words[word.dropLast(1)].takeIf { word.endsWith('s') || word.endsWith('x') }
        val begun = if (exact == null && word.length >= 3) words.filterKeys { it.startsWith(word) }.values.flatten() else emptyList()
        // An unfinished French word comes last: "car" is a car before the start of "carotte".
        listOf(Option(word, 0)) + exact.orEmpty().map { Option(it, 0) } + begun.distinct().map { Option(it, 4) }
    }

    /** Null when [name] does not match. Lower is better. */
    fun rank(name: String): Int? {
        if (typed.isEmpty()) return 0
        val joined = name.replace("-", "")
        if (joined == whole) return 0
        var total = 1
        for (choices in options) {
            total += choices.mapNotNull { o -> fit(o.word, name)?.plus(o.cost) }.minOrNull()
                ?: return if (whole.length >= 3 && joined.startsWith(whole)) 3 else null
        }
        return total
    }

    private fun fit(word: String, name: String): Int? {
        if (name == word) return 0
        val framed = "-$name-"
        return when {
            "-$word-" in framed -> 1
            word.length >= 3 && "-$word" in framed -> 2
            else -> null
        }
    }
}
