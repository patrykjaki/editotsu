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

    var folderName: String? = null
    var searchType: String = "ANIME" // ANIME or MANGA
    var searchFormat: String? = null // NOVEL for local novels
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
        snackString("Mapped to: ${media.userPreferredName}")
        onMappingSelected?.invoke(media.id)
    }

    companion object {
        fun newInstance(
            folderName: String,
            isAnime: Boolean,
            isNovel: Boolean = false,
            onMappingSelected: (Int) -> Unit
        ): LocalMappingSearchDialog {
            return LocalMappingSearchDialog().apply {
                this.folderName = folderName
                this.searchType = if (isAnime) "ANIME" else "MANGA"
                this.searchFormat = if (isNovel) "NOVEL" else null
                this.onMappingSelected = onMappingSelected
            }
        }
    }
}
