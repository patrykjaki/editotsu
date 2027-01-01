package ani.dantotsu.settings.paging

/** How the list reads an extension of any kind. */
data class AvailableExtensionMeta<T>(
    val pkgName: (T) -> String,
    val name: (T) -> String,
    val lang: (T) -> String,
    val repository: (T) -> String,
    val repoName: (T) -> String?,
    val isNsfw: (T) -> Boolean,
    val iconUrl: (T) -> String,
    val displayVersion: (T) -> String,
    val isLanguage: (T, code: String) -> Boolean = { ext, code -> lang(ext) == code },
    /** Listed first and labelled, whatever language is picked. */
    val isRecommended: (T) -> Boolean = { false },
) {
    /** What is left of [available] by the search, the chosen language and the 18+ setting. */
    fun shown(available: List<T>, query: String, lang: String, adult: Boolean): List<T> = available
        .filter { query.isEmpty() || name(it).contains(query, ignoreCase = true) }
        .filter { lang == "all" || isLanguage(it, lang) || isRecommended(it) }
        .filter { adult || !isNsfw(it) }
        .sortedByDescending(isRecommended)
}
