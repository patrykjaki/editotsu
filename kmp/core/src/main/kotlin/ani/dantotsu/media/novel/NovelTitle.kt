package ani.dantotsu.media.novel

import ani.dantotsu.media.Media
import ani.dantotsu.media.SourceChoice
import ani.dantotsu.media.SourcedTitle
import ani.dantotsu.media.novel.novelreader.NovelPlace
import ani.dantotsu.parsers.NovelSources
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.settings.saving.PrefManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update

/** The chapters of one novel, from the chosen extension. Follows the Android app's read page. */
class NovelTitle(media: Media, scope: CoroutineScope) : SourcedTitle<ShowResponse>(media, scope, NovelSources) {
    data class State(val from: SourceChoice = SourceChoice(), val chapters: List<ShowResponse> = emptyList())

    private val now = MutableStateFlow(State())
    val state: StateFlow<State> = now
    override val from get() = now.value.from
    override fun change(by: (SourceChoice) -> SourceChoice) = now.update { it.copy(from = by(it.from)) }

    /** From the first to the last, whatever way round they are shown. */
    var order: List<ShowResponse> = emptyList()
        private set

    /** The one that was read last, or the one after it when that was read to its end, or the first. */
    fun next(): ShowResponse? {
        val name = PrefManager.getNullableCustomVal(lastRead, null, String::class.java)
        val last = order.indexOfFirst { it.name == name }
        return order.getOrNull(if (last >= 0 && part(order[last]) >= NovelRecord.READ) minOf(last + 1, order.lastIndex) else maxOf(last, 0))
    }

    /** How much of [chapter] was read, from 0 to 1. */
    fun part(chapter: ShowResponse): Double = NovelRecord.place(NovelPlace.key(NovelPlace.identifier(chapter.link)))?.part ?: 0.0

    fun remember(chapter: ShowResponse) = PrefManager.setCustomVal(lastRead, chapter.name)
    private val lastRead = "${media.id}_last_read_volume"

    override suspend fun ask(source: Int, kept: ((Map<String, ShowResponse>) -> Unit)?): MutableMap<String, ShowResponse> {
        val parser = NovelSources[source] ?: return mutableMapOf()
        return found(source) { parser.autoSearch(media) }
    }

    override suspend fun pick(source: Int, show: ShowResponse): MutableMap<String, ShowResponse> {
        NovelSources.saveResponse(source, media.id, show)
        return found(source) { show }
    }

    private suspend fun found(source: Int, show: suspend () -> ShowResponse?): MutableMap<String, ShowResponse> {
        val parser = NovelSources[source] ?: return mutableMapOf()
        val chapters = runCatching { show()?.let { parser.chaptersOf(it) }.orEmpty() }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
        parser.searchFailed = chapters.isFailure
        return chapters.getOrDefault(emptyList()).withIndex().associateTo(LinkedHashMap()) { "${it.index} ${it.value.link}" to it.value }
    }

    override suspend fun search(source: Int, words: String) = NovelSources[source]?.search(words).orEmpty()

    @Synchronized
    override fun show() {
        order = found?.values.orEmpty().toList()
        now.update { it.copy(chapters = if (it.from.newestFirst) order.reversed() else order) }
    }
}
