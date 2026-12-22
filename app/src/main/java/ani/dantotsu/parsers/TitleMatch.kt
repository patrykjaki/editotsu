package ani.dantotsu.parsers

import me.xdrop.fuzzywuzzy.FuzzySearch

/** Synonym searches autoSearch tries at most, after the main and romaji titles. */
internal const val MAX_SYNONYM_SEARCHES = 4

/**
 * How well an extension's [candidate] title matches [target], 0-100, ignoring case
 * and word order ("Kimetsu no Yaiba Demon Slayer" = "Demon Slayer Kimetsu no Yaiba").
 *
 * Unlike upstream, this does not use FuzzySearch.tokenSetRatio: it scores 100
 * whenever one title's words are all in the other, so "Attack on Titan" would
 * match "Attack on Titan Season 2" as well as the exact title.
 */
internal fun titleMatchScore(candidate: String, target: String): Int {
    val a = candidate.lowercase().trim()
    val b = target.lowercase().trim()
    if (a == b) return 100
    val alike = maxOf(FuzzySearch.ratio(a, b), FuzzySearch.tokenSortRatio(a, b))
    val score = if (a == b.substringBefore(": ")) maxOf(alike, SHORT_NAME_SCORE) else alike
    return if (isOtherWord(a, b)) score - OTHER_WORD_PENALTY else score
}

/**
 * A source that lists "Demon Slayer: Kimetsu no Yaiba" as "Demon Slayer": letter by letter its
 * "Demon Slayer: Mugen Train Arc" (71) looks closer. Real arc titles score 77 and up and stay ahead.
 */
private const val SHORT_NAME_SCORE = 74

/** Enough to put a real "Berserk ..." title ahead of "Berserking". */
private const val OTHER_WORD_PENALTY = 25

/**
 * One-word titles where one only continues the other ("Berserk", "Berserking") look alike letter
 * by letter but are different works. One letter more is a spelling ("Haikyu", "Haikyuu").
 */
private fun isOtherWord(a: String, b: String): Boolean {
    fun word(s: String) = s.filter { it.isLetterOrDigit() || it.isWhitespace() }.trim()
    val (short, long) = listOf(word(a), word(b)).sortedBy { it.length }
    return short.isNotEmpty() && ' ' !in long && long.startsWith(short) && long.length - short.length >= 2
}
