package ani.dantotsu.home

import android.content.Intent
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import ani.dantotsu.connections.anilist.HomeRail
import ani.dantotsu.databinding.ItemAnimePageBinding
import ani.dantotsu.loadImage
import ani.dantotsu.media.CalendarActivity
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.settings.saving.PrefName

class AnimePageAdapter : HomePageAdapter<ItemAnimePageBinding>(
    "ANIME", SettingsDialogFragment.Companion.PageType.ANIME, PrefName.PopularAnimeList,
) {
    lateinit var onSeasonClick: ((Int) -> Unit)
    lateinit var onSeasonLongClick: ((Int) -> Boolean)
    private var selectedSeasonIndex = 1

    override val popularHeadingWith = HomeRail.UPDATED

    override fun inflate(inflater: LayoutInflater, parent: ViewGroup) =
        ItemAnimePageBinding.inflate(inflater, parent, false)

    override fun ItemAnimePageBinding.includeList() = animeIncludeList
    override fun ItemAnimePageBinding.shortcuts() = animeListContainer
    override fun ItemAnimePageBinding.popularHeading() = animePopular
    override fun ItemAnimePageBinding.rails() = mapOf(
        HomeRail.UPDATED to RailViews(animeUpdatedRecyclerView, animeUpdatedProgressBar, animeRecently, animeRecentlyMore),
        HomeRail.MOVIES to RailViews(animeMoviesRecyclerView, animeMoviesProgressBar, animeMovies, animeMoviesMore),
        HomeRail.TOP_RATED to RailViews(animeTopRatedRecyclerView, animeTopRatedProgressBar, animeTopRated, animeTopRatedMore),
        HomeRail.MOST_FAVOURITE to RailViews(animeMostFavRecyclerView, animeMostFavProgressBar, animeMostFav, animeMostFavMore),
    )

    private fun ItemAnimePageBinding.seasonButtons() = listOf(animePreviousSeason, animeThisSeason, animeNextSeason)

    override fun onBind(binding: ItemAnimePageBinding) {
        val seasonButtons = binding.seasonButtons()
        binding.animeSeasonsCont.clearOnButtonCheckedListeners()
        binding.animeSeasonsCont.check(seasonButtons[selectedSeasonIndex.coerceIn(0, 2)].id)
        binding.animeSeasonsCont.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked) return@addOnButtonCheckedListener
            val index = seasonButtons.indexOfFirst { it.id == checkedId }
            if (index >= 0 && index != selectedSeasonIndex) {
                selectedSeasonIndex = index
                if (this::onSeasonClick.isInitialized) onSeasonClick.invoke(index)
            }
        }
        seasonButtons.forEachIndexed { i, button ->
            button.setOnLongClickListener {
                if (this::onSeasonLongClick.isInitialized) onSeasonLongClick.invoke(i) else false
            }
        }

        binding.animeGenreImage.loadImage("https://s4.anilist.co/file/anilistcdn/media/anime/banner/16498-8jpFCOcDmneX.jpg")
        binding.animeCalendarImage.loadImage("https://s4.anilist.co/file/anilistcdn/media/anime/banner/125367-hGPJLSNfprO3.jpg")
        binding.animeGenre.setOnClickListener { openGenres(it.context) }
        binding.animeCalendar.setOnClickListener {
            it.context.startActivity(Intent(it.context, CalendarActivity::class.java))
        }
    }

    /** Marks the season the carousel shows; does not load anything. */
    fun showSeason(index: Int) {
        selectedSeasonIndex = index
        bindingOrNull?.let { it.animeSeasonsCont.check(it.seasonButtons()[index].id) }
    }

    override fun updateRail(rail: HomeRail, adaptor: MediaAdaptor, media: MutableList<Media>) {
        super.updateRail(rail, adaptor, media)
        if (rail == HomeRail.UPDATED && adaptor.itemCount == 0) bindingOrNull?.animeRecentlyContainer?.isVisible = false
    }
}
