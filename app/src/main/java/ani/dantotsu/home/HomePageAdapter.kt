package ani.dantotsu.home

import android.content.Context
import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CompoundButton
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.MutableLiveData
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.HomeRail
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.getAppString
import ani.dantotsu.media.GenreActivity
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.setSlideUp
import ani.dantotsu.settings.SettingsDialogFragment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight

/** The top of the Anime or Manga page, above the popular list: carousel, shortcuts and rails. */
abstract class HomePageAdapter<B : ViewBinding>(
    private val type: String,
    private val pageType: SettingsDialogFragment.Companion.PageType,
    private val includeListPref: PrefName,
) : RecyclerView.Adapter<HomePageAdapter.PageViewHolder<B>>() {

    protected class RailViews(val list: RecyclerView, val skeleton: View, val title: View, val more: View)

    class PageViewHolder<B : ViewBinding>(val binding: B) : RecyclerView.ViewHolder(binding.root)

    protected abstract fun inflate(inflater: LayoutInflater, parent: ViewGroup): B
    protected abstract fun B.rails(): Map<HomeRail, RailViews>
    protected abstract fun B.includeList(): CompoundButton
    protected abstract fun B.shortcuts(): ViewGroup
    protected abstract fun B.popularHeading(): View

    /** The rail that fills last; the popular heading appears with it. */
    protected abstract val popularHeadingWith: HomeRail
    protected abstract fun onBind(binding: B)

    val ready = MutableLiveData(false)
    var trendingViewPager: ViewPager2? = null
        private set
    lateinit var onIncludeListClick: ((Boolean) -> Unit)

    protected var bindingOrNull: B? = null
        private set
    private val chrome = TrendingPageChrome()

    override fun getItemCount(): Int = 1

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
        PageViewHolder(inflate(LayoutInflater.from(parent.context), parent))

    override fun onBindViewHolder(holder: PageViewHolder<B>, position: Int) {
        val binding = holder.binding
        bindingOrNull = binding
        trendingViewPager = chrome.bindHeader(
            root = binding.root,
            searchType = type,
            pageType = pageType,
            ready = ready.value == true,
        )
        onBind(binding)
        binding.includeList().apply {
            isVisible = if (PrefManager.getVal(PrefName.RescueMode)) MAL.token != null else Anilist.token != null
            isChecked = PrefManager.getVal(includeListPref)
            setOnCheckedChangeListener { _, isChecked ->
                onIncludeListClick.invoke(isChecked)
                PrefManager.setVal(includeListPref, isChecked)
            }
        }
        if (ready.value == false) ready.postValue(true)
    }

    protected fun openGenres(context: Context) =
        context.startActivity(Intent(context, GenreActivity::class.java).putExtra("type", type))

    fun updateHeight() {
        trendingViewPager!!.updateLayoutParams { height += statusBarHeight }
    }

    private fun skeletons() = bindingOrNull?.rails()?.values.orEmpty().map { it.list to it.skeleton }

    fun showSkeletons() = TrendingPageChrome.showRailSkeletons(skeletons())

    fun restoreLoadedSkeletons() = TrendingPageChrome.restoreLoadedRailSkeletons(skeletons())

    fun updateTrending(adaptor: MediaAdaptor) {
        bindingOrNull?.let { chrome.updateTrending(adaptor, it.shortcuts()) }
    }

    open fun updateRail(rail: HomeRail, adaptor: MediaAdaptor, media: MutableList<Media>) {
        val binding = bindingOrNull ?: return
        val views = binding.rails().getValue(rail)
        TrendingPageChrome.bindHorizontalRail(
            adaptor, views.list, views.skeleton, views.title, views.more, getAppString(rail.title), media,
        )
        if (rail == popularHeadingWith) {
            binding.popularHeading().visibility = View.VISIBLE
            binding.popularHeading().startAnimation(setSlideUp())
        }
    }

    fun updateAvatar() = chrome.updateAvatar(ready.value == true)

    fun updateNotificationCount() {
        if (bindingOrNull != null) chrome.updateNotificationCount()
    }
}
