package ani.dantotsu.media

import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistMutations
import ani.dantotsu.databinding.ActivityCharacterBinding
import ani.dantotsu.initActivity
import ani.dantotsu.loadImage
import ani.dantotsu.navBarHeight
import ani.dantotsu.openLinkInBrowser
import ani.dantotsu.others.getSerialized
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.statusBarOverArtwork
import com.google.android.material.appbar.AppBarLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class StudioActivity : AppCompatActivity(), AppBarLayout.OnOffsetChangedListener {
    private lateinit var binding: ActivityCharacterBinding
    private lateinit var worksController: WorksSectionController
    private val scope = lifecycleScope
    private val model: OtherDetailsViewModel by viewModels()
    private var studio: Studio? = null
    private var loaded = false
    private var isCollapsed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        statusBarOverArtwork(true)
        binding = ActivityCharacterBinding.inflate(layoutInflater)
        setContentView(binding.root)

        initActivity(this)
        if (PrefManager.getVal(PrefName.ImmersiveMode)) {
            this.window.statusBarColor = ContextCompat.getColor(this, R.color.transparent)
        }

        val bannerAnimations: Boolean = PrefManager.getVal(PrefName.BannerAnimations)
        val banner = if (bannerAnimations) binding.characterBanner else binding.characterBannerNoKen
        binding.characterBanner.isVisible = bannerAnimations
        binding.characterBannerNoKen.isVisible = !bannerAnimations

        banner.updateLayoutParams { height = 220f.px + statusBarHeight }
        binding.characterClose.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
        binding.characterCollapsing.minimumHeight = statusBarHeight
        binding.characterScrollContent.updatePadding(bottom = 64f.px + navBarHeight)
        binding.characterTitle.isSelected = true
        binding.characterAppBar.addOnOffsetChangedListener(this)

        // Studios have no portrait cover, bio, or voiced characters row.
        binding.characterCover.isVisible = false
        binding.authorBioContainer.isVisible = false
        binding.AuthorCharactersText.isVisible = false
        binding.authorCharactersRecycler.isVisible = false
        binding.characterFav.isVisible = false

        studio = intent.getSerialized("studio")
        binding.characterTitle.text = studio?.name
        studio?.imageUrl?.takeIf { it.isNotBlank() }?.let { banner.loadImage(it) }

        binding.characterClose.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)
        val link = if (rescueMode) {
            "https://myanimelist.net/anime/producer/${studio?.id}"
        } else {
            "https://anilist.co/studio/${studio?.id}"
        }
        binding.characterShare.setOnClickListener {
            val i = Intent(Intent.ACTION_SEND)
            i.type = "text/plain"
            i.putExtra(Intent.EXTRA_TEXT, link)
            startActivity(Intent.createChooser(i, studio?.name))
        }
        binding.characterShare.setOnLongClickListener {
            openLinkInBrowser(link)
            true
        }

        var isFav = studio?.isFavourite == true
        // Like a like button: heart + how many people favourited it; signed out or in rescue mode it only shows the count.
        var favCount = studio?.favourites ?: 0
        val canToggleFav = !rescueMode && Anilist.token != null
        binding.characterFavCount.isClickable = canToggleFav
        binding.characterFavCount.visibility = if (canToggleFav || favCount > 0) View.VISIBLE else View.GONE
        showFav(isFav, favCount)

        if (canToggleFav) {
            scope.launch(Dispatchers.IO) {
                val studioId = studio?.id?.toIntOrNull() ?: return@launch
                isFav = Anilist.query.isUserFav(AnilistMutations.FavType.STUDIO, studioId)
                withContext(Dispatchers.Main) {
                    showFav(isFav, favCount)
                }
            }
            binding.characterFavCount.setOnClickListener {
                val studioId = studio?.id?.toIntOrNull() ?: return@setOnClickListener
                scope.launch(Dispatchers.IO) {
                    val success = Anilist.mutation.toggleFav(AnilistMutations.FavType.STUDIO, studioId)
                    withContext(Dispatchers.Main) {
                        if (success) {
                            isFav = !isFav
                            favCount = (favCount + if (isFav) 1 else -1).coerceAtLeast(0)
                            showFav(isFav, favCount)
                        }
                    }
                }
            }
        }

        val initialSort = savedInstanceState?.getString(STATE_SORT)
            ?.let { name -> WorksSort.entries.firstOrNull { it.name == name } }
            ?: WorksSort.POPULAR
        worksController = WorksSectionController(
            activity = this,
            headerView = binding.worksHeader,
            sortChip = binding.worksSortChip,
            recyclerView = binding.characterRecyclerView,
            showAllButton = binding.worksShowAll,
            initialSort = initialSort,
        )

        model.getStudio().observe(this) {
            if (it != null) {
                studio = it
                loaded = true
                binding.characterProgress.visibility = View.GONE

                val map = studio!!.yearMedia
                if (!map.isNullOrEmpty()) {
                    WorksOrganizer.pickPopularBanner(map, rescueMode)?.let { workBanner ->
                        banner.loadImage(workBanner)
                    }
                }
                worksController.submit(map)
            }
        }
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                scope.launch {
                    if (studio != null) {
                        withContext(Dispatchers.IO) { model.loadStudio(studio!!) }
                    }
                    live.postValue(false)
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        if (::worksController.isInitialized) {
            outState.putString(STATE_SORT, worksController.currentSort.name)
        }
    }

    override fun onDestroy() {
        if (Refresh.activity.containsKey(this.hashCode())) {
            Refresh.activity.remove(this.hashCode())
        }
        super.onDestroy()
    }

    override fun onResume() {
        if (::binding.isInitialized) {
            binding.characterProgress.isGone = loaded
        }
        super.onResume()
    }

    override fun onOffsetChanged(appBar: AppBarLayout, i: Int) {
        val maxScrollSize = appBar.totalScrollRange
        if (maxScrollSize == 0) return
        val percentage = abs(i) * 100 / maxScrollSize
        val immersiveMode: Boolean = PrefManager.getVal(PrefName.ImmersiveMode)
        if (percentage >= STUDIO_ICONS_AT && !isCollapsed) {
            isCollapsed = true
            statusBarOverArtwork(false)
            if (immersiveMode) {
                this.window.statusBarColor = ContextCompat.getColor(this, R.color.nav_bg)
            }
        }
        if (percentage < STUDIO_ICONS_AT && isCollapsed) {
            isCollapsed = false
            statusBarOverArtwork(true)
            if (immersiveMode) {
                this.window.statusBarColor = ContextCompat.getColor(this, R.color.transparent)
            }
        }
    }

    // Filled heart = favourite, like the character page; state by shape, not colour.
    private fun showFav(fav: Boolean, count: Int) {
        binding.characterFavCount.setIconResource(
            if (fav) R.drawable.ic_round_favorite_24 else R.drawable.ic_round_favorite_border_24
        )
        binding.characterFavCount.text = if (count > 0) compactCount(count) else ""
        binding.characterFavCount.contentDescription =
            getString(if (fav) R.string.theme_favourite_remove else R.string.add_fav)
    }

    companion object {
        private const val STATE_SORT = "studio_works_sort"
    }
}

private const val STUDIO_ICONS_AT = 90

/** 950, 1.2k, 38k, 1.4M: the way like counts read. */
internal fun compactCount(n: Int): String = when {
    n < 1_000 -> n.toString()
    n < 10_000 -> "%.1fk".format(java.util.Locale.US, n / 1_000.0).replace(".0k", "k")
    n < 1_000_000 -> "${n / 1_000}k"
    else -> "%.1fM".format(java.util.Locale.US, n / 1_000_000.0).replace(".0M", "M")
}
