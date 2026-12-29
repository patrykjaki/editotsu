package ani.dantotsu.home

import ani.dantotsu.others.NavTab

/** Pages of the offline shell ([NoInternet]): 0 offline anime, 1 local media, 2 offline manga. */
object OfflinePages {
    const val ANIME = 0
    const val LOCAL = 1
    const val MANGA = 2

    /**
     * Page to open: the one named by the FRAGMENT_CLASS_NAME extra when it names an
     * offline page, else the default start tab (the middle one for a tab that needs the internet).
     */
    fun startPage(fragmentClassName: String?, defaultTab: Int): Int = when (fragmentClassName) {
        "ani.dantotsu.download.anime.OfflineAnimeFragment" -> ANIME
        "ani.dantotsu.offline.LocalFragment" -> LOCAL
        "ani.dantotsu.download.manga.OfflineMangaFragment" -> MANGA
        else -> defaultTab.takeIf { page -> NavTab.entries.any { it.page == page && !it.needsInternet } } ?: LOCAL
    }
}
