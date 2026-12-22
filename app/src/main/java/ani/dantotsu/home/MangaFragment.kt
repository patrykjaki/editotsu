package ani.dantotsu.home

import androidx.fragment.app.activityViewModels
import ani.dantotsu.connections.anilist.AnilistMangaViewModel
import ani.dantotsu.settings.saving.PrefName

class MangaFragment : MediaPageFragment<MangaPageAdapter>(tab = 2, PrefName.PopularMangaList) {
    override val model: AnilistMangaViewModel by activityViewModels()

    override fun createHeader() = MangaPageAdapter()
}
