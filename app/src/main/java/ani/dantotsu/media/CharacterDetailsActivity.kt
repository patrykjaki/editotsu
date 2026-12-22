package ani.dantotsu.media

import android.os.Bundle
import androidx.core.view.isVisible
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.ConcatAdapter
import androidx.recyclerview.widget.GridLayoutManager
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.AnilistMutations
import ani.dantotsu.loadImage
import ani.dantotsu.others.getSerialized
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class CharacterDetailsActivity : PersonActivity() {
    private lateinit var character: Character

    override fun readPerson(): Person? {
        binding.authorCharactersRecycler.isVisible = false
        binding.AuthorCharactersText.isVisible = false
        binding.authorBioContainer.isVisible = false
        character = intent.getSerialized("character") ?: return null
        return Person(
            id = character.id,
            name = character.name,
            image = character.image,
            banner = character.banner,
            favType = AnilistMutations.FavType.CHARACTER,
            anilistPath = "character",
            malPath = "character",
            isFav = character.isFav,
            setFav = { character.isFav = it },
        )
    }

    override fun onPersonShown(savedInstanceState: Bundle?) {
        model.getCharacter().observe(this) { if (it != null && !loaded) show(it) }
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            lifecycleScope.launch(Dispatchers.IO) { model.loadCharacter(character) }
        }
    }

    private fun show(details: Character) {
        val oldBanner = character.banner
        val oldImage = character.image
        details.isFav = character.isFav
        character = details
        loaded = true
        binding.characterRecyclerView.isVisible = true
        showDetails(character.name, character.image, oldImage)
        showFavourites(character.favourites)
        if (oldBanner.isNullOrBlank()) {
            val better = character.roles?.firstOrNull { !it.banner.isNullOrBlank() }?.banner ?: character.image
            if (!better.isNullOrBlank()) banner.loadImage(better)
        }

        val roles = character.roles ?: arrayListOf()
        val mediaAdaptor = MediaAdaptor(0, roles, this, matchParent = true)
        val concatAdaptor =
            ConcatAdapter(CharacterDetailsAdapter(character, this), mediaAdaptor)

        val gridSize = (resources.displayMetrics.run { widthPixels / density } / 124f).toInt().coerceAtLeast(2)
        val gridLayoutManager = GridLayoutManager(this, gridSize)
        gridLayoutManager.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int): Int {
                return when (position) {
                    0 -> gridSize
                    else -> 1
                }
            }
        }
        binding.characterRecyclerView.adapter = concatAdaptor
        binding.characterRecyclerView.layoutManager = gridLayoutManager
    }
}
