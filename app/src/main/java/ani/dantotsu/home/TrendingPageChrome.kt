package ani.dantotsu.home

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.animation.LayoutAnimationController
import androidx.core.content.ContextCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.viewpager2.widget.ViewPager2
import ani.dantotsu.MediaPageTransformer
import ani.dantotsu.R
import ani.dantotsu.databinding.LayoutTrendingBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaAdaptor
import ani.dantotsu.media.MediaListViewActivity
import ani.dantotsu.media.SearchActivity
import ani.dantotsu.px
import ani.dantotsu.setSlideIn
import ani.dantotsu.setSlideUp
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.statusBarHeight
import com.google.android.material.R as MaterialR

/**
 * Shared header, trending ViewPager2 auto-scroller and horizontal rail
 * helpers used by both [AnimePageAdapter] and [MangaPageAdapter].
 */
internal class TrendingPageChrome {

    private var trendingBinding: LayoutTrendingBinding? = null
    private var trendHandler: Handler? = null
    private var trendRun: Runnable? = null
    private var trendCallback: ViewPager2.OnPageChangeCallback? = null
    private var entranceAnimated = false

    fun bindHeader(
        root: View,
        searchType: String,
    ): ViewPager2 {
        val tb = LayoutTrendingBinding.bind(root)
        trendingBinding = tb

        val surfaceHigh = root.context.getThemeColor(MaterialR.attr.colorSurfaceContainerHigh)
        val pillBg = (surfaceHigh and 0x00FFFFFF) or 0xE0000000.toInt()
        tb.searchBar.setCardBackgroundColor(pillBg)
        tb.titleContainer.updatePadding(top = statusBarHeight)

        val smallView: Boolean = PrefManager.getVal(PrefName.SmallView)
        if (smallView) {
            tb.trendingContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                bottomMargin = (-108f).px
            }
        }
        tb.trendingProgressBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = statusBarHeight / 2
            bottomMargin = if (smallView) (108f).px / 2 else 0
        }

        tb.searchBarText.text = root.context.getString(R.string.search)
        tb.searchBar.setOnClickListener {
            val context = root.context
            ContextCompat.startActivity(
                context,
                Intent(context, SearchActivity::class.java).putExtra("type", searchType),
                null,
            )
        }

        return tb.trendingViewPager
    }

    fun updateTrending(adaptor: MediaAdaptor, vararg animatedContainers: ViewGroup) {
        val tb = trendingBinding ?: return
        tb.trendingProgressBar.visibility = View.GONE
        val shown = tb.trendingViewPager.adapter as? MediaAdaptor
        if (shown != null && shown.mediaList === adaptor.mediaList) return

        trendRun?.let { trendHandler?.removeCallbacks(it) }
        tb.trendingViewPager.adapter = adaptor
        tb.trendingViewPager.offscreenPageLimit = 3
        tb.trendingViewPager.getChildAt(0).overScrollMode = RecyclerView.OVER_SCROLL_NEVER
        tb.trendingViewPager.setPageTransformer(MediaPageTransformer())

        val handler = Handler(Looper.getMainLooper())
        val runnable = Runnable { tb.trendingViewPager.currentItem += 1 }
        trendHandler = handler
        trendRun = runnable

        trendCallback?.let { tb.trendingViewPager.unregisterOnPageChangeCallback(it) }
        trendCallback = object : ViewPager2.OnPageChangeCallback() {
            override fun onPageSelected(position: Int) {
                super.onPageSelected(position)
                handler.removeCallbacks(runnable)
                if (PrefManager.getVal(PrefName.TrendingScroller)) {
                    handler.postDelayed(runnable, 4000)
                }
            }
        }.also { tb.trendingViewPager.registerOnPageChangeCallback(it) }
        tb.trendingViewPager.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {}
            override fun onViewDetachedFromWindow(v: View) {
                handler.removeCallbacks(runnable)
            }
        })

        tb.trendingViewPager.layoutAnimation = LayoutAnimationController(setSlideIn(), 0.25f)
        if (!entranceAnimated) {
            entranceAnimated = true
            animatedContainers.forEach { container ->
                container.layoutAnimation = LayoutAnimationController(setSlideIn(), 0.25f)
            }
        }
    }

    companion object {
        fun showRailSkeletons(rails: List<Pair<RecyclerView, View>>) {
            rails.forEach { (rv, progress) ->
                rv.visibility = View.GONE
                progress.visibility = View.VISIBLE
            }
        }

        fun restoreLoadedRailSkeletons(rails: List<Pair<RecyclerView, View>>) {
            rails.forEach { (rv, progress) ->
                if (progress.visibility == View.VISIBLE && rv.adapter != null) {
                    progress.visibility = View.GONE
                    rv.visibility = View.VISIBLE
                }
            }
        }

        fun bindHorizontalRail(
            adaptor: MediaAdaptor,
            recyclerView: RecyclerView,
            progress: View,
            title: View,
            more: View,
            titleText: String,
            media: MutableList<Media>,
        ) {
            progress.visibility = View.GONE
            // same list already shown: keep the adapter instead of replaying the animations
            val shown = recyclerView.adapter as? MediaAdaptor
            if (shown != null && shown.mediaList === adaptor.mediaList) {
                shown.notifyDataSetChanged()
                recyclerView.visibility = View.VISIBLE
                title.visibility = View.VISIBLE
                more.visibility = View.VISIBLE
                return
            }
            recyclerView.adapter = adaptor
            recyclerView.layoutManager = LinearLayoutManager(
                recyclerView.context,
                LinearLayoutManager.HORIZONTAL,
                false,
            )
            more.setOnClickListener {
                MediaListViewActivity.passedMedia = media.toCollection(ArrayList())
                ContextCompat.startActivity(
                    it.context,
                    Intent(it.context, MediaListViewActivity::class.java).putExtra("title", titleText),
                    null,
                )
            }
            recyclerView.visibility = View.VISIBLE
            title.visibility = View.VISIBLE
            more.visibility = View.VISIBLE
            title.startAnimation(setSlideUp())
            more.startAnimation(setSlideUp())
            recyclerView.layoutAnimation = LayoutAnimationController(setSlideIn(), 0.25f)
        }
    }
}
