package ani.dantotsu.parsers

import ani.dantotsu.torrent.BatchEpisode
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

/** Below this two names are different works, whatever their season words say. */
private const val RELATED_SCORE = 50

/** Minimum score for automatic matching when neither name contains the other cleanly. */
private const val AUTO_MATCH_SCORE = 60

/**
 * The [closest] result, unless only its season looks like the show ("RIN-NE 3rd Season" for
 * "[Oshi no Ko] 3rd Season"). A source that knows the show by a name we don't ("My Star Season 3")
 * lists it first when asked for the main title, so its first result of the same season is taken then.
 */
internal fun sameShowOrFirst(closest: String, listed: List<String>, titles: List<String>): String {
    if (titles.any { isRelated(closest, it) }) return closest
    val season = titles.firstNotNullOfOrNull(BatchEpisode::seasonIn) ?: 1
    return listed.firstOrNull()?.takeIf { (BatchEpisode.seasonIn(it) ?: 1) == season } ?: closest
}

/**
 * Whether [candidate] can be matched automatically to a show known as [titles].
 * Rejects clearly different titles and explicit season mismatches, while keeping short names,
 * translations and spelling variations.
 */
internal fun isAutoMatch(candidate: String, titles: List<String>): Boolean {
    val nonBlank = titles.filter { it.isNotBlank() }
    if (candidate.isBlank() || nonBlank.isEmpty()) return false
    val candidateSeason = BatchEpisode.seasonIn(candidate)
    val targetSeason = nonBlank.firstNotNullOfOrNull(BatchEpisode::seasonIn) ?: 1
    if (candidateSeason != null && candidateSeason != targetSeason) return false
    return nonBlank.any { isCloseTitle(candidate, it) }
}

private fun normalizedTitle(s: String): String = BatchEpisode.withoutSeason(s).lowercase()
    .map { if (it.isLetterOrDigit()) it else ' ' }.joinToString("").trim().replace(Regex(" +"), " ")

private fun isRelated(candidate: String, title: String): Boolean {
    val a = normalizedTitle(candidate)
    val b = normalizedTitle(title)
    if (a.isEmpty() || b.isEmpty()) return false
    return (a.length >= 3 && " $a " in " $b ") || (b.length >= 3 && " $b " in " $a ") || titleMatchScore(a, b) >= RELATED_SCORE
}

private fun isCloseTitle(candidate: String, title: String): Boolean {
    val a = normalizedTitle(candidate)
    val b = normalizedTitle(title)
    if (a.isEmpty() || b.isEmpty()) return false
    if (a == b) return true
    val shorter = if (a.length <= b.length) a else b
    val longer = if (a.length <= b.length) b else a
    if (shorter.length >= 4 && longer.startsWith("$shorter ")) return true
    if ((shorter.length >= 6 || ' ' in shorter) && longer.endsWith(" $shorter")) return true
    val score = titleMatchScore(a, b)
    if (score < AUTO_MATCH_SCORE) return false
    // Multi-word titles sharing only one word ("Atelier Ryza" vs "Witch Hat Atelier") are different works.
    val wordsA = a.split(' ').filter { it.length > 1 }.toSet()
    val wordsB = b.split(' ').filter { it.length > 1 }.toSet()
    if (wordsA.size >= 2 && wordsB.size >= 2) {
        val shared = wordsA.intersect(wordsB).size
        if (shared == 1 && score < 75) return false
    }
    return true
}

/**
 * The folder named like one of the show's [titles], for files the user put on the phone. Only case
 * and signs may differ, since ":" and "?" can't be in a folder name: "Show 2" is never "Show".
 */
internal fun folderNamedLike(titles: List<String>, folders: List<String>): String? {
    fun plain(s: String) = s.lowercase().filter { it.isLetterOrDigit() }
    val byName = folders.associateBy(::plain) - ""
    return titles.firstNotNullOfOrNull { byName[plain(it)] }
}
