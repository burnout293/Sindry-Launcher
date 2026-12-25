package io.github.burnout293.launcher.search

import io.github.burnout293.launcher.apps.plain

/** How well [query] finds [text]; null when it does not. Lower is better. Both must be [plain]. */
fun match(query: String, text: String): Int? = when {
    query.isEmpty() -> 0
    text.startsWith(query) -> 0
    text.split(' ', '-', '.', '_', '\'', '’').any { it.startsWith(query) } -> 1
    text.replace(" ", "").startsWith(query.replace(" ", "")) -> 2
    query.length >= 3 && query in text -> 3
    // Initials: "gp" finds Google Photos.
    query.length in 2..4 && text.split(' ').mapNotNull { it.firstOrNull() }.joinToString("").startsWith(query) -> 4
    else -> null
}

fun <T> List<T>.matching(query: String, text: (T) -> String): List<T> {
    val key = plain(query.trim())
    return mapNotNull { item -> match(key, text(item))?.let { it to item } }.sortedBy { it.first }.map { it.second }
}

/** Keeps digits only, so that "06 39" finds "+33 6 39": both ways of writing a French number are tried. */
fun phoneMatches(query: String, number: String): Boolean {
    val wanted = query.filter(Char::isDigit)
    if (wanted.length < 3 || query.any(Char::isLetter)) return false
    val digits = number.filter(Char::isDigit)
    val national = if (digits.startsWith("33")) "0" + digits.drop(2) else digits
    return wanted in digits || wanted in national
}
