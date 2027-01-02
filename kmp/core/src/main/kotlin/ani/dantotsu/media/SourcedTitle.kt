package ani.dantotsu.media

import ani.dantotsu.parsers.BaseParser
import ani.dantotsu.parsers.BaseSources
import ani.dantotsu.parsers.DynamicAnimeParser
import ani.dantotsu.parsers.DynamicMangaParser
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.settings.saving.PrefManager
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

enum class SourceSearch { NONE, RUNNING, FOUND, NOTHING, FAILED }

/** Where a title's episodes or chapters come from. [match] is what the source calls it. [dub] is null where a source doesn't keep dubbed episodes apart. */
data class SourceChoice(
    val sources: List<String> = emptyList(), val source: Int = 0, val languages: List<String> = emptyList(), val language: Int = 0,
    val dub: Boolean? = null, val search: SourceSearch = SourceSearch.NONE, val match: String? = null, val newestFirst: Boolean = false,
)

/**
 * A title and the extension its [T]s come from. Which one was chosen is kept under the same names as in the Android app.
 * Whoever extends this has the state that pages show, with [from] in it.
 */
abstract class SourcedTitle<T>(val media: Media, protected val scope: CoroutineScope, private val all: BaseSources) {
    abstract val from: SourceChoice
    protected abstract fun change(by: (SourceChoice) -> SourceChoice)

    /** Puts what was [found] into the state. */
    protected abstract fun show()

    /** What the source has. [kept] hears first of what it had the last time. */
    protected abstract suspend fun ask(source: Int, kept: ((Map<String, T>) -> Unit)?): MutableMap<String, T>

    /** What the source has under [show], which is the right title from now on. */
    protected abstract suspend fun pick(source: Int, show: ShowResponse): MutableMap<String, T>
    protected abstract suspend fun search(source: Int, words: String): List<ShowResponse>

    protected open fun canAutoSearch() = true
    protected open fun firstChoice() = Selected(langIndex = DefaultLanguage.of(all.list.firstOrNull()?.get?.value))
    protected open fun prepare(parser: BaseParser?, selected: Selected) = Unit
    protected open fun dub(parser: BaseParser?, selected: Selected?): Boolean? = null

    /** [new] is about to replace what was [found]. */
    protected open fun take(new: MutableMap<String, T>) = Unit
    protected open fun sourceChanged(before: Int, now: Int) = Unit

    protected var found: Map<String, T>? = null
    private var loading: Job? = null

    internal fun selected(): Selected = PrefManager.getNullableCustomVal("Selected-${media.id}", null, Selected::class.java) ?: firstChoice()

    internal fun save(selected: Selected) {
        media.selected = selected
        PrefManager.setCustomVal("Selected-${media.id}", selected)
        SelectedSource.nameFor(selected.sourceIndex, all.names, listReady = true)?.let { PrefManager.setCustomVal("${SelectedSource.KEY}${media.id}", it) }
    }

    private var loadedWith: Any? = null

    /** Asks the source the first time, and again when [extensions] came or went. */
    fun follow(extensions: Any) {
        if (loadedWith == extensions) return
        loadedWith = extensions
        load()
    }

    /** Asks the chosen source. */
    open fun load(again: Boolean = false) {
        val names = all.names
        val order = EpisodeOrder.of(media.id, selected().recyclerReversed)
        loading?.cancel()
        found = null
        if (names.isEmpty()) {
            change { SourceChoice(newestFirst = order) }
            return show()
        }
        val saved = PrefManager.getNullableCustomVal("${SelectedSource.KEY}${media.id}", null, String::class.java)
        val selected = selected().apply { sourceIndex = SelectedSource.resolve(saved, sourceIndex, names).takeIf { it in names.indices } ?: 0 }
        val parser = all[selected.sourceIndex]
        // The first choice is made for the title here; nothing is written before somebody chooses.
        if (SelectedSource.isUnnamed(saved) && selected.langIndex == 0) selected.langIndex = DefaultLanguage.of(parser)
        media.selected = selected
        prepare(parser, selected)
        // Keep manual correction available, but don't consult a saved match or cached episodes before release.
        val auto = canAutoSearch()
        val search = if (auto) SourceSearch.RUNNING else SourceSearch.NONE
        change { SourceChoice(names, selected.sourceIndex, languages(parser), selected.langIndex, dub(parser, selected), search, null, order) }
        show()
        if (!auto) return
        loading = scope.launch(Dispatchers.IO) {
            val source = selected.sourceIndex
            arrived(source, ask(source, if (again) null else { kept -> found = kept; show() }))
        }
    }

    private suspend fun arrived(source: Int, new: MutableMap<String, T>) {
        val parser = all[source]
        take(new)
        found = new.ifEmpty { null }
        val match = parser?.loadSavedShowResponse(media.id)?.name
        change { it.copy(
            search = if (new.isNotEmpty()) SourceSearch.FOUND else if (parser?.searchFailed == true) SourceSearch.FAILED else SourceSearch.NOTHING,
            match = match, dub = dub(parser, media.selected),
        ) }
        show()
    }

    fun chooseSource(index: Int) {
        val selected = selected()
        val before = from.source
        if (before != index) selected.langIndex = DefaultLanguage.of(all[index])
        selected.sourceIndex = index
        selected.server = null
        save(selected)
        sourceChanged(before, index)
        load()
    }

    fun chooseLanguage(index: Int) {
        save(selected().apply { sourceIndex = from.source; langIndex = index })
        load(again = true)
    }

    fun turnAround() {
        EpisodeOrder.choose(media.id, !from.newestFirst)
        change { it.copy(newestFirst = !it.newestFirst) }
        show()
    }

    /** What the source finds for [words]. Throws when it can't be reached. */
    suspend fun search(words: String): List<ShowResponse> = search(from.source, words)

    /** [show] is the right title. */
    fun correct(show: ShowResponse) {
        loading?.cancel()
        val source = from.source
        found = null
        change { it.copy(search = SourceSearch.RUNNING, match = show.name) }
        show()
        loading = scope.launch(Dispatchers.IO) { arrived(source, pick(source, show)) }
    }

    private fun languages(parser: BaseParser?): List<String> = when (parser) {
        is DynamicAnimeParser -> parser.extension.sources.map { it.lang }
        is DynamicMangaParser -> parser.extension.sources.map { it.lang }
        else -> emptyList()
    }.map { code -> if (code.isBlank() || code == "all" || code == "multi") "Multi" else Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code } }
}
