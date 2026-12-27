package ani.dantotsu.media

import android.content.Intent
import android.os.Bundle
import android.view.ViewGroup
import android.widget.ImageView
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.math.MathUtils.clamp
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.view.updatePaddingRelative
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
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.others.showFavouriteCount
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.statusBarHeight
import ani.dantotsu.themes.ArtworkStatusBar
import ani.dantotsu.themes.ThemeManager
import com.google.android.material.appbar.AppBarLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/** The page of a character or a staff member: banner, portrait, name, share and favourite. */
abstract class PersonActivity : AppCompatActivity(), AppBarLayout.OnOffsetChangedListener {

    /** Who the page is about, as far as the page that opened it knew. */
    protected class Person(
        val id: Int,
        val name: String?,
        val image: String?,
        val banner: String?,
        val favType: AnilistMutations.FavType,
        val anilistPath: String,
        val malPath: String,
        val isFav: Boolean,
        val setFav: (Boolean) -> Unit,
    )

    /** Reads who to show from the intent; null leaves the page empty. */
    protected abstract fun readPerson(): Person?
    protected abstract fun onPersonShown(savedInstanceState: Bundle?)

    protected lateinit var binding: ActivityCharacterBinding
    protected lateinit var banner: ImageView
    protected val model: OtherDetailsViewModel by viewModels()
    protected val rescueMode: Boolean by lazy { PrefManager.getVal(PrefName.RescueMode) }
    protected var loaded = false
        set(value) {
            field = value
            binding.characterProgress.isGone = value
        }

    private val artworkStatusBar by lazy { ArtworkStatusBar(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        binding = ActivityCharacterBinding.inflate(layoutInflater)
        setContentView(binding.root)
        initActivity(this)
        artworkStatusBar.start()

        banner =
            if (PrefManager.getVal(PrefName.BannerAnimations)) binding.characterBanner else binding.characterBannerNoKen
        banner.updateLayoutParams { height += statusBarHeight }
        binding.characterClose.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
        binding.characterCollapsing.minimumHeight = statusBarHeight
        binding.characterCover.updateLayoutParams<ViewGroup.MarginLayoutParams> { topMargin += statusBarHeight }
        binding.characterScrollContent.updatePadding(bottom = 64f.px + navBarHeight)
        binding.characterTitle.isSelected = true
        binding.characterAppBar.addOnOffsetChangedListener(this)
        binding.characterClose.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        val person = readPerson() ?: return
        binding.characterTitle.text = person.name
        banner.loadImage(person.banner ?: person.image)
        binding.characterCoverImage.loadImage(person.image)
        binding.characterCoverImage.setOnLongClickListener {
            ImageViewDialog.newInstance(this, person.name, person.image)
        }
        bindShare(person)
        bindFavourite(person)
        onPersonShown(savedInstanceState)
    }

    private fun bindShare(person: Person) {
        val link = if (rescueMode) {
            "https://myanimelist.net/${person.malPath}/${person.id}"
        } else {
            "https://anilist.co/${person.anilistPath}/${person.id}"
        }
        binding.characterShare.setOnClickListener {
            val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, link)
            startActivity(Intent.createChooser(send, person.name))
        }
        binding.characterShare.setOnLongClickListener {
            openLinkInBrowser(link)
            true
        }
    }

    private var fav = false
    private var favCount = 0

    private fun bindFavourite(person: Person) {
        fav = person.isFav
        // MyAnimeList has no way to do this; signed out it only shows the count.
        val canToggle = !rescueMode && Anilist.token != null
        binding.characterFavCount.isClickable = canToggle
        showFav()
        binding.characterFavCount.isVisible = canToggle
        if (!canToggle) return
        lifecycleScope.launch {
            fav = withContext(Dispatchers.IO) { Anilist.query.isUserFav(person.favType, person.id) }
            person.setFav(fav)
            showFav()
        }
        binding.characterFavCount.setOnClickListener {
            lifecycleScope.launch {
                if (Anilist.mutation.toggleFav(person.favType, person.id)) {
                    fav = !fav
                    favCount = (favCount + if (fav) 1 else -1).coerceAtLeast(0)
                    person.setFav(fav)
                    showFav(animate = true)
                } else {
                    snackString("Couldn't change the favourite")
                }
            }
        }
    }

    private fun showFav(animate: Boolean = false) =
        showFavouriteCount(binding.characterFavCount, fav, favCount, animate)

    /** How many people favourited them, known once the details are loaded. */
    protected fun showFavourites(count: Int) {
        favCount = count
        if (count > 0) binding.characterFavCount.isVisible = true
        showFav()
    }

    /** Takes over a name and portrait that are newer than the ones shown. */
    protected fun showDetails(name: String?, image: String?, oldImage: String?) {
        if (!name.isNullOrBlank()) binding.characterTitle.text = name
        if (!image.isNullOrBlank() && image != oldImage) binding.characterCoverImage.loadImage(image)
    }

    override fun onResume() {
        binding.characterProgress.isGone = loaded
        super.onResume()
    }

    override fun onDestroy() {
        Refresh.activity.remove(this.hashCode())
        super.onDestroy()
    }

    override fun onOffsetChanged(appBar: AppBarLayout, offset: Int) {
        if (appBar.totalScrollRange == 0) return
        val percentage = abs(offset) * 100 / appBar.totalScrollRange
        val cap = clamp((COVER_GONE_AT - percentage) / COVER_GONE_AT.toFloat(), 0f, 1f)
        binding.characterCover.scaleX = cap
        binding.characterCover.scaleY = cap
        binding.characterCover.cardElevation = 32f * cap
        binding.characterCover.isGone = cap == 0f
        binding.keepActionsClearOfClose(appBar, offset)
        artworkStatusBar.onScrolled(percentage)
    }

    private companion object {
        /** Scroll percentage at which the portrait has shrunk away. */
        const val COVER_GONE_AT = 30
    }
}

/** Folded, the name row is level with the close button: heart and share move over instead of ending up under it. */
internal fun ActivityCharacterBinding.keepActionsClearOfClose(appBar: AppBarLayout, offset: Int) {
    val left = appBar.totalScrollRange - abs(offset)
    val folded = 1f - (left / 64f.px.toFloat()).coerceIn(0f, 1f)
    val end = (56f.px * folded).toInt()
    if (characterAccessContainer.paddingEnd != end) characterAccessContainer.updatePaddingRelative(end = end)
}
