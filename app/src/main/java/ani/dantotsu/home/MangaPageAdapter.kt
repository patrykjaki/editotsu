package ani.dantotsu.home

import android.content.Intent
import android.view.LayoutInflater
import android.view.ViewGroup
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.HomeRail
import ani.dantotsu.databinding.ItemMangaPageBinding
import ani.dantotsu.loadImage
import ani.dantotsu.media.SearchActivity
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.settings.saving.PrefName

class MangaPageAdapter : HomePageAdapter<ItemMangaPageBinding>(
    "MANGA", SettingsDialogFragment.Companion.PageType.MANGA, PrefName.PopularMangaList,
) {
    override val popularHeadingWith = HomeRail.MOST_FAVOURITE

    override fun inflate(inflater: LayoutInflater, parent: ViewGroup) =
        ItemMangaPageBinding.inflate(inflater, parent, false)

    override fun ItemMangaPageBinding.includeList() = mangaIncludeList
    override fun ItemMangaPageBinding.shortcuts() = mangaListContainer
    override fun ItemMangaPageBinding.popularHeading() = mangaPopular
    override fun ItemMangaPageBinding.rails() = mapOf(
        HomeRail.MANGA to RailViews(
            mangaTrendingMangaRecyclerView, mangaTrendingMangaProgressBar, mangaTrendingManga, mangaTrendingMangaMore,
        ),
        HomeRail.MANHWA to RailViews(
            mangaTrendingManhwaRecyclerView, mangaTrendingManhwaProgressBar, mangaTrendingManhwa, mangaTrendingManhwaMore,
        ),
        HomeRail.NOVEL to RailViews(mangaNovelRecyclerView, mangaNovelProgressBar, mangaNovel, mangaNovelMore),
        HomeRail.TOP_RATED to RailViews(mangaTopRatedRecyclerView, mangaTopRatedProgressBar, mangaTopRated, mangaTopRatedMore),
        HomeRail.MOST_FAVOURITE to RailViews(mangaMostFavRecyclerView, mangaMostFavProgressBar, mangaMostFav, mangaMostFavMore),
    )

    override fun onBind(binding: ItemMangaPageBinding) {
        binding.mangaGenreImage.loadImage("https://s4.anilist.co/file/anilistcdn/media/manga/banner/105778-wk5qQ7zAaTGl.jpg")
        binding.mangaTopScoreImage.loadImage("https://s4.anilist.co/file/anilistcdn/media/manga/banner/30002-3TuoSMl20fUX.jpg")
        binding.mangaGenre.setOnClickListener { openGenres(it.context) }
        binding.mangaTopScore.setOnClickListener {
            it.context.startActivity(
                Intent(it.context, SearchActivity::class.java)
                    .putExtra("type", "MANGA")
                    .putExtra("sortBy", Anilist.sortBy[0])
                    .putExtra("search", true)
            )
        }
    }
}
