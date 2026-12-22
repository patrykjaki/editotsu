package ani.dantotsu.home

import android.content.Intent
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.LifecycleCoroutineScope
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistAnimeViewModel
import ani.dantotsu.media.CarouselLogoResolver
import ani.dantotsu.media.Media
import ani.dantotsu.media.SearchActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AnimeFragment : MediaPageFragment<AnimePageAdapter>(tab = 0, PrefName.PopularAnimeList) {
    override val model: AnilistAnimeViewModel by activityViewModels()

    override fun createHeader() = AnimePageAdapter()

    override fun onHeaderCreated(scope: LifecycleCoroutineScope) {
        var seasonJob: Job? = null
        header.onSeasonClick = { i ->
            seasonJob?.cancel()
            seasonJob = scope.launch(Dispatchers.IO) {
                if (model.loadTrending(i)) return@launch
                withContext(Dispatchers.Main) {
                    header.showSeason(model.shownSeason)
                    snackString(getString(R.string.season_load_failed))
                }
            }
        }
        header.onSeasonLongClick = { i ->
            val (season, year) = Anilist.currentSeasons[i]
            startActivity(
                Intent(requireContext(), SearchActivity::class.java)
                    .putExtra("type", "ANIME")
                    .putExtra("season", season)
                    .putExtra("seasonYear", year.toString())
                    .putExtra("search", true)
            )
            true
        }
    }

    override fun onTrending(media: MutableList<Media>, scope: LifecycleCoroutineScope) {
        header.showSeason(model.shownSeason)
        if (PrefManager.getVal(PrefName.CarouselClearLogo)) {
            scope.launch(Dispatchers.IO) { CarouselLogoResolver.preload(media) }
        }
    }
}
