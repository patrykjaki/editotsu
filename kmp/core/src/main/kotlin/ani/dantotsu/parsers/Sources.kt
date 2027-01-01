package ani.dantotsu.parsers

import ani.dantotsu.Lazier
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.parsers.novel.LnReaderNovelParser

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

object NovelSources : NovelReadSources() {
    override val list: List<Lazier<BaseParser>>
        get() = Extensions.novels.value.map { plugin -> parsers.getOrPut(plugin) { Lazier({ LnReaderNovelParser(plugin) }, plugin.name) } }

    private val parsers = java.util.concurrent.ConcurrentHashMap<Any, Lazier<BaseParser>>()
}
