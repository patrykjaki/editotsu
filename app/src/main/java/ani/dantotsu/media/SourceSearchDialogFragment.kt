package ani.dantotsu.media

import android.os.Bundle
import android.view.View
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.media.anime.EpisodeTitles
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.BaseParser
import ani.dantotsu.parsers.HAnimeSources
import ani.dantotsu.parsers.HMangaSources
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.parsers.ShowResponse
import ani.dantotsu.tryWithSuspend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** "Wrong title?": which of the source's titles this media is. */
class SourceSearchDialogFragment : TitleSearchSheet() {

    val model: MediaDetailsViewModel by activityViewModels()
    var media: Media? = null
    private val isNovel get() = arguments?.getBoolean(ARG_NOVEL) == true

    /** Lost with the screen: the novel page sets it again. */
    var onSourceSelected: ((ShowResponse) -> Unit)? = null
    private var source: BaseParser? = null
    private var index = 0

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        var started = false
        model.getMedia().observe(viewLifecycleOwner) {
            media = it ?: return@observe
            if (started) return@observe
            started = true
            index = it.selected?.sourceIndex ?: 0
            source = when {
                isNovel -> {
                    if (index >= model.novelSources.names.size) index = 0
                    model.novelSources[index]
                }
                it.anime != null -> (if (it.isAdult) HAnimeSources else AnimeSources)[index]
                else -> (if (it.isAdult) HMangaSources else MangaSources)[index]
            }
            start(R.string.title_search_heading, source?.name, it.mangaName())
        }
    }

    override suspend fun search(query: String): List<Result>? {
        val source = source ?: return null
        val media = media ?: return null
        val found = tryWithSuspend { source.search(query) } ?: return null
        val inUse = tryWithSuspend { source.loadSavedShowResponse(media.id) }
        return found.map { show ->
            val count = show.total?.takeIf { it > 0 }?.let {
                val plural = if (media.anime != null) R.plurals.downloads_episode_count else R.plurals.downloads_chapter_count
                resources.getQuantityString(plural, it, it)
            }
            val other = show.otherNames.firstOrNull { it.isNotBlank() && !it.equals(show.name, ignoreCase = true) }
            Result(
                name = EpisodeTitles.clean(show.name) ?: show.name,
                cover = show.coverUrl,
                meta = listOfNotNull(count, other).joinToString(", "),
                current = inUse != null && inUse.link == show.link,
                pick = { use(show, media) },
            )
        }
    }

    override fun otherName(query: String) = media?.let { m ->
        listOfNotNull(m.nameRomaji, m.name, m.nameMAL)
            .firstOrNull { it.isNotBlank() && it != "null" && !it.equals(query, ignoreCase = true) }
    }

    private fun use(show: ShowResponse, media: Media) {
        onSourceSelected?.let { return it(show) }
        if (isNovel) return
        requireActivity().lifecycleScope.launch(Dispatchers.IO) {
            if (media.anime != null) model.overrideEpisodes(index, show, media.id)
            else model.overrideMangaChapters(index, show, media.id)
        }
    }

    companion object {
        const val NOVEL_TAG = "SourceSearchDialogFragment"
        private const val ARG_NOVEL = "novel"

        fun forNovel(onSourceSelected: (ShowResponse) -> Unit) = SourceSearchDialogFragment().apply {
            arguments = Bundle().apply { putBoolean(ARG_NOVEL, true) }
            this.onSourceSelected = onSourceSelected
        }
    }
}
