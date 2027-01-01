package ani.dantotsu.media

private const val FEWEST_LETTERS = 3

/**
 * The names of one series without the beginning they share with the first one: "Season 2" instead of "K-ON! Season 2".
 * All stay whole when fewer than half of the others begin like that, and a name does when hardly anything would be left of it.
 */
fun watchOrderShortNames(names: List<String>): List<String> {
    val series = names.firstOrNull()?.trim().orEmpty()
    if (series.isEmpty()) return names
    val others = names.drop(1).map { it to rest(it.trim(), series) }
    if (others.count { it.second != null } * 2 < others.size) return names
    return names.take(1) + others.map { (name, rest) -> rest?.takeIf(::saysEnough) ?: name }
}

/** What follows [series] in [name]; null if it doesn't begin with that as whole words. */
private fun rest(name: String, series: String): String? {
    if (!name.startsWith(series, ignoreCase = true)) return null
    val after = name.drop(series.length)
    if (after.firstOrNull()?.isLetterOrDigit() == true) return null
    return after.trimStart { !it.isLetterOrDigit() && it !in "([" }
}

/** Not for "!", "2" or "III", which are nothing without the series. */
private fun saysEnough(rest: String) = rest.filter(Char::isLetterOrDigit).let { it.length >= FEWEST_LETTERS && it.any { letter -> letter !in "IVX0123456789" } }
