package ani.dantotsu.cloudstream

private val SEEDERS = Regex("""(?i)^seed(?:er)?s?\s*[:=]?\s*(\d+)$""")
private val SIZE = Regex("""(?i)^(?:size\s*[:=]?\s*)?(\d+(?:\.\d+)?\s*[KMGT]B)$""")

/**
 * Plugins put all they know about a torrent on one line, "Site | [Group] | [1080p] | Seeder: 13".
 * Written the way the torrent sources do it, the source list shows the group and the seeders
 * instead of cutting the line off. Any other name stays as it is.
 */
internal fun torrentRowName(name: String): String {
    val parts = name.split('|').map { it.trim() }.filter { it.isNotEmpty() }
    val seeders = parts.firstNotNullOfOrNull { SEEDERS.find(it) }?.groupValues?.get(1) ?: return name
    val size = parts.firstNotNullOfOrNull { SIZE.find(it) }?.groupValues?.get(1)
    val told = parts.filterNot { SEEDERS.matches(it) || SIZE.matches(it) }
    val site = told.firstOrNull()?.takeIf { told.size > 1 && '[' !in it }
    val release = (if (site == null) told else told.drop(1)).joinToString(" ")
    if (release.isEmpty()) return name
    val facts = listOfNotNull("👤 $seeders", size?.let { "💾 $it" }, site?.let { "⚙️ $it" })
    return release + "\n" + facts.joinToString(" ")
}
