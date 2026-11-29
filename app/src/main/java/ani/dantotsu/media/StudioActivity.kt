package ani.dantotsu.media

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isGone
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.MutableLiveData
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.databinding.ActivityStudioBinding
import ani.dantotsu.initActivity
import ani.dantotsu.navBarHeight
import ani.dantotsu.others.getSerialized
import ani.dantotsu.px
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ThemeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StudioActivity : AppCompatActivity() {
    private lateinit var binding: ActivityStudioBinding
    private val scope = lifecycleScope
    private val model: OtherDetailsViewModel by viewModels()
    private var studio: Studio? = null
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        ThemeManager(this).applyTheme()
        binding = ActivityStudioBinding.inflate(layoutInflater)
        setContentView(binding.root)

        initActivity(this)

        binding.root.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
        binding.studioRecycler.updatePadding(bottom = 64f.px + navBarHeight)
        binding.studioTitle.isSelected = true

        studio = intent.getSerialized("studio")
        binding.studioTitle.text = studio?.name

        binding.studioClose.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        var isFav = studio?.isFavourite == true
        // like a like button: heart + how many people favourited it; signed out it only shows the count
        var favCount = studio?.favourites ?: 0
        val signedIn = ani.dantotsu.connections.anilist.Anilist.token != null
        binding.studioFav.isClickable = signedIn
        binding.studioFav.visibility = if (signedIn || favCount > 0) View.VISIBLE else View.GONE
        showFav(isFav, favCount)
        scope.launch(Dispatchers.IO) {
            if (!signedIn) return@launch
            val studioId = studio?.id?.toIntOrNull() ?: return@launch
            isFav = ani.dantotsu.connections.anilist.Anilist.query.isUserFav(
                ani.dantotsu.connections.anilist.AnilistMutations.FavType.STUDIO,
                studioId
            )
            withContext(Dispatchers.Main) {
                showFav(isFav, favCount)
            }
        }
        binding.studioFav.setOnClickListener {
            val studioId = studio?.id?.toIntOrNull() ?: return@setOnClickListener
            scope.launch(Dispatchers.IO) {
                val success = ani.dantotsu.connections.anilist.Anilist.mutation.toggleFav(
                    ani.dantotsu.connections.anilist.AnilistMutations.FavType.STUDIO,
                    studioId
                )
                withContext(Dispatchers.Main) {
                    if (success) {
                        isFav = !isFav
                        favCount = (favCount + if (isFav) 1 else -1).coerceAtLeast(0)
                        showFav(isFav, favCount)
                    }
                }
            }
        }

        model.getStudio().observe(this) {
            if (it != null) {
                studio = it
                loaded = true
                binding.studioProgressBar.visibility = View.GONE
                binding.studioRecycler.visibility = View.VISIBLE

                val map = studio!!.yearMedia ?: return@observe
                binding.studioRecycler.adapter = YearRowsAdapter(map, this)
                binding.studioRecycler.layoutManager = LinearLayoutManager(this)
            }
        }
        val live = Refresh.activity.getOrPut(this.hashCode()) { MutableLiveData(true) }
        live.observe(this) {
            if (it) {
                scope.launch {
                    if (studio != null)
                        withContext(Dispatchers.IO) { model.loadStudio(studio!!) }
                    live.postValue(false)
                }
            }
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
            binding.studioProgressBar.isGone = loaded
        }
        super.onResume()
    }

    // filled heart = favourite, like the character page; state by shape, not colour
    private fun showFav(fav: Boolean, count: Int) {
        binding.studioFav.setIconResource(
            if (fav) R.drawable.ic_round_favorite_24 else R.drawable.ic_round_favorite_border_24
        )
        binding.studioFav.text = if (count > 0) compactCount(count) else ""
        binding.studioFav.contentDescription =
            getString(if (fav) R.string.theme_favourite_remove else R.string.add_fav)
    }
}

/** 950, 1.2k, 38k, 1.4M: the way like counts read. */
internal fun compactCount(n: Int): String = when {
    n < 1_000 -> n.toString()
    n < 10_000 -> "%.1fk".format(java.util.Locale.US, n / 1_000.0).replace(".0k", "k")
    n < 1_000_000 -> "${n / 1_000}k"
    else -> "%.1fM".format(java.util.Locale.US, n / 1_000_000.0).replace(".0M", "M")
}
