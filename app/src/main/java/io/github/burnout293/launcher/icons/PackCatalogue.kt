package io.github.burnout293.launcher.icons

import java.text.Normalizer

/** A drawing of a pack. [words] say what it shows, [near] what else it can stand for: plain words, each with a space on both sides. */
class PackIcon(val name: String, val category: String, val title: String, val words: String, val near: String, val generic: Boolean)

/** Everything a pack lets the user choose, by categories (identifier, title), and the search over it. */
class PackCatalogue(val categories: List<Pair<String, String>>, val icons: List<PackIcon>) {
    private val vocabulary by lazy { icons.flatMapTo(HashSet()) { (it.words + it.near).split(' ') }.filter { it.length >= 3 } }

    /**
     * The icons that answer to every word of [query], best first. When none does, those that answer to the most words,
     * unless [strict]. A word that is hardly found is also looked for with a typing mistake.
     */
    fun find(query: String, strict: Boolean = false): List<PackIcon> {
        val typed = words(query).distinct()
        val asked = typed.filter { it !in SMALL }.ifEmpty { typed }
        if (asked.isEmpty()) return emptyList()
        val total = IntArray(icons.size)
        val met = IntArray(icons.size)
        for (word in asked) {
            val costs = IntArray(icons.size) { cost(word, icons[it]) }
            if (costs.count { it != NO } < FEW) {
                for (other in alike(word)) icons.forEachIndexed { i, icon ->
                    val cost = if (" $other " in icon.words) 6 else if (" $other " in icon.near) 7 else NO
                    if (cost < costs[i]) costs[i] = cost
                }
            }
            for (i in costs.indices) if (costs[i] != NO) {
                total[i] += costs[i]
                met[i]++
            }
        }
        // "wi fi" is also "wifi".
        val joined = asked.joinToString("")
        if (asked.size > 1) icons.forEachIndexed { i, icon ->
            if (" $joined " in icon.words && (met[i] < asked.size || total[i] > 0)) {
                total[i] = 0
                met[i] = asked.size
            }
        }
        val most = if (strict) asked.size else met.max()
        if (most == 0) return emptyList()
        val found = icons.indices.filter { met[it] == most }
        // At equal worth: what stands for a thing before an app, then what is called by the words typed.
        val called = found.associateWith { i -> words(icons[i].title).let { title -> asked.count { it in title } } }
        return found.sortedWith(compareBy({ total[it] }, { !icons[it].generic }, { -called.getValue(it) }, { icons[it].title.length }, { it })).map(icons::get)
    }

    private fun cost(word: String, icon: PackIcon): Int = when {
        " $word " in icon.words -> 0
        " $word" in icon.words -> 1
        " $word " in icon.near -> 2
        word.length >= 2 && " $word" in icon.near -> 3
        word.length >= 3 && word in icon.words -> 4
        else -> NO
    }

    private fun alike(word: String): List<String> {
        val most = if (word.length >= 8) 2 else if (word.length >= 4) 1 else return emptyList()
        return vocabulary.filter { it != word && near(word, it, most) }
    }

    companion object {
        private const val NO = 100
        private const val FEW = 6
        private val SMALL = setOf("de", "du", "des", "le", "la", "les", "un", "une", "et", "ou", "en", "au", "aux", "pour", "avec", "sur", "d", "l", "the", "of", "a", "an", "and", "or", "for", "to", "with", "in", "on")

        /** What Sindry Icon Pack does not count among the icons that stand for a thing. */
        private val NAMED = setOf("applis", "jeux_android", "calendriers", "marques")

        private val LETTERS = mapOf('œ' to "oe", 'æ' to "ae", 'ß' to "ss", 'ø' to "o", 'ł' to "l", 'đ' to "d")
        private val CUT = Regex("[^a-z0-9]+")

        /** [text] cut into words, without accents or capitals. */
        fun words(text: String): List<String> {
            val simple = buildString { text.lowercase().forEach { append(LETTERS[it] ?: it) } }
            return Normalizer.normalize(simple, Normalizer.Form.NFD).filterNot { it in '\u0300'..'\u036f' }.split(CUT).filter { it.isNotEmpty() }
        }

        private fun framed(text: String) = if (text.isBlank()) "" else " ${text.trim()} "

        /** The lists of Sindry Icon Pack: columns may be added at the end, and a line that cannot be read is left out. */
        fun sindry(icons: Sequence<String>, categories: Sequence<String>): PackCatalogue {
            val all = icons.mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size < 4 || parts[0].isBlank()) null
                else PackIcon(parts[0], parts[1].intern(), parts[2].ifBlank { parts[0] }, framed(parts[3]), framed(parts.getOrElse(4) { "" }), parts[1] !in NAMED)
            }.toList()
            val titles = categories.filter { '\t' in it }.map { it.substringBefore('\t') to it.substringAfter('\t').substringBefore('\t') }.toList()
            return ordered(titles, all)
        }

        /** Any other pack: [listed] is each category with its drawings, [more] those that are only given to apps. */
        fun of(listed: List<Pair<String, List<String>>>, more: Collection<String>): PackCatalogue {
            val seen = HashSet<String>()
            fun icons(names: Collection<String>, category: String) = names.filter(seen::add).map { PackIcon(it, category, it.replace('_', ' ').trim(), framed(words(it).joinToString(" ")), "", true) }
            val all = listed.flatMap { (category, names) -> icons(names, category) } + icons(more.sorted(), "")
            return ordered(listed.map { it.first to it.first }.distinct(), all)
        }

        /** Only the categories that have something; one that has no title is still shown, last. */
        private fun ordered(titles: List<Pair<String, String>>, icons: List<PackIcon>): PackCatalogue {
            val used = icons.mapTo(LinkedHashSet()) { it.category }
            return PackCatalogue(titles.filter { it.first in used } + (used - titles.mapTo(HashSet()) { it.first }).map { it to it.replace('_', ' ').replaceFirstChar(Char::uppercase) }, icons)
        }

        /** Whether [most] mistakes at most lead from one word to the other: a letter more, less, changed, or two swapped. */
        fun near(one: String, other: String, most: Int): Boolean {
            if (kotlin.math.abs(one.length - other.length) > most) return false
            var before = IntArray(other.length + 1)
            var last = IntArray(other.length + 1) { it }
            for (i in 1..one.length) {
                val now = IntArray(other.length + 1)
                now[0] = i
                var best = i
                for (j in 1..other.length) {
                    val same = one[i - 1] == other[j - 1]
                    now[j] = minOf(last[j] + 1, now[j - 1] + 1, last[j - 1] + if (same) 0 else 1)
                    if (i > 1 && j > 1 && one[i - 1] == other[j - 2] && one[i - 2] == other[j - 1]) now[j] = minOf(now[j], before[j - 2] + 1)
                    best = minOf(best, now[j])
                }
                if (best > most) return false
                before = last
                last = now
            }
            return last[other.length] <= most
        }
    }
}
