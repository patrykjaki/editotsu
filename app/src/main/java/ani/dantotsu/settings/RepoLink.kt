package ani.dantotsu.settings

import ani.dantotsu.media.MediaType

/** Links on web pages that add an extension repository: `scheme://add-repo?url=…` or `scheme://extension-store?url=…`. */
object RepoLink {
    /** The apps whose links are understood, with what they read; null = the link says so itself (`type=`). */
    private val SCHEMES = mapOf(
        "tachiyomi" to MediaType.MANGA,
        "mihon" to MediaType.MANGA,
        "aniyomi" to MediaType.ANIME,
        "novelyomi" to MediaType.NOVEL,
        "editotsu" to null,
        "dantotsu" to null,
    )
    private val HOSTS = setOf("add-repo", "extension-store")

    fun matches(scheme: String?, host: String?): Boolean =
        scheme?.lowercase() in SCHEMES && host?.lowercase() in HOSTS

    /** What the repository holds; null when a link of our own names no known type. */
    fun mediaType(scheme: String?, type: String?): MediaType? = SCHEMES[scheme?.lowercase()]
        ?: when (type?.lowercase()) {
            "anime" -> MediaType.ANIME
            "manga" -> MediaType.MANGA
            "novel" -> MediaType.NOVEL
            else -> null
        }
}
