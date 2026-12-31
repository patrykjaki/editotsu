package ani.dantotsu.parsers

import ani.dantotsu.Lazier
import ani.dantotsu.extensions.Extensions

/** The installed anime extensions, in the order the pages show them. */
object AnimeSources : WatchSources() {
    override val list: List<Lazier<BaseParser>>
        get() = Extensions.anime.value.map { extension -> parsers.getOrPut(extension) { Lazier({ DynamicAnimeParser(extension) }, extension.name) } }

    private val parsers = java.util.concurrent.ConcurrentHashMap<Any, Lazier<BaseParser>>()
}

object MangaSources : MangaReadSources() {
    override val list: List<Lazier<BaseParser>>
        get() = Extensions.manga.value.map { extension -> parsers.getOrPut(extension) { Lazier({ DynamicMangaParser(extension) }, extension.name) } }

    private val parsers = java.util.concurrent.ConcurrentHashMap<Any, Lazier<BaseParser>>()
}
