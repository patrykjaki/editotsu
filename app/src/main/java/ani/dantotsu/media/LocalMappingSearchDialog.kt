package ani.dantotsu.media

import android.os.Bundle
import android.view.View
import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.snackString
import ani.dantotsu.tryWithSuspend

/** Which AniList entry a local folder is. */
class LocalMappingSearchDialog : TitleSearchSheet() {

    // From the arguments, so they are still there after the screen was recreated.
    private val folderName get() = arguments?.getString(ARG_FOLDER)
    private val searchType get() = arguments?.getString(ARG_TYPE) ?: "ANIME" // ANIME or MANGA
    private val searchFormat get() = arguments?.getString(ARG_FORMAT) // NOVEL for local novels

    /** Lost with the screen: whoever opened the sheet sets it again. */
    var onMappingSelected: ((Int) -> Unit)? = null

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) =
        start(R.string.title_search_map_heading, folderName, folderName.orEmpty())

    override suspend fun search(query: String): List<Result>? {
        val found = tryWithSuspend {
            Anilist.query.searchAniManga(type = searchType, search = query, format = searchFormat)
        } ?: return null
        return found.results.map { media ->
            val year = media.anime?.seasonYear ?: media.startDate?.year
            Result(
                name = media.userPreferredName,
                cover = media.cover?.let { FileUrl(it) },
                meta = listOfNotNull(MediaInfoFormatter.formatMediaLabel(media.format), year?.toString()).joinToString(", "),
                pick = { map(media) },
            )
        }
    }

    private fun map(media: Media) {
        val key = folderName ?: return
        PrefManager.setCustomVal("local_mapping_$key", media.id)
        snackString("Linked to ${media.userPreferredName}")
        onMappingSelected?.invoke(media.id)
    }

    companion object {
        const val TAG = "localMapping"
        private const val ARG_FOLDER = "folder"
        private const val ARG_TYPE = "type"
        private const val ARG_FORMAT = "format"

        fun newInstance(
            folderName: String,
            isAnime: Boolean,
            isNovel: Boolean = false,
            onMappingSelected: (Int) -> Unit
        ): LocalMappingSearchDialog {
            return LocalMappingSearchDialog().apply {
                arguments = Bundle().apply {
                    putString(ARG_FOLDER, folderName)
                    putString(ARG_TYPE, if (isAnime) "ANIME" else "MANGA")
                    putString(ARG_FORMAT, if (isNovel) "NOVEL" else null)
                }
                this.onMappingSelected = onMappingSelected
            }
        }
    }
}
