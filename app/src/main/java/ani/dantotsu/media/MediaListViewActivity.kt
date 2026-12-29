package ani.dantotsu.media

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.ActivityMediaListViewBinding
import ani.dantotsu.foryou.ForYou
import ani.dantotsu.foryou.NotInterestedSheet
import ani.dantotsu.initActivity
import ani.dantotsu.others.getSerialized
import ani.dantotsu.others.hide
import ani.dantotsu.others.bindLayoutToggle
import ani.dantotsu.others.fadeInContent
import ani.dantotsu.others.showEmpty
import ani.dantotsu.others.showError
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MediaListViewActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMediaListViewBinding
    private var navBottomInset: Int = 0
    private var currentMode: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        binding = ActivityMediaListViewBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            navBottomInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            binding.listAppBar.updatePadding(top = topInset)
            applyRecyclerPadding()
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        binding.listBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        val screenWidth = resources.displayMetrics.run { widthPixels / density }
        val mediaList =
            passedMedia ?: intent.getSerialized("media") as? ArrayList<Media> ?: ArrayList()
        if (passedMedia != null) passedMedia = null

        val rawTitle = intent.getStringExtra("title") ?: getString(R.string.recommended)
        val isRecommended = intent.getStringExtra("type") == "RECOMMENDED" ||
            rawTitle == getString(R.string.recommended)
        val canHide = isRecommended || intent.getStringExtra("type") == BECAUSE
        val canPaginate = isRecommended && !PrefManager.getVal<Boolean>(PrefName.RescueMode)

        fun updateTitle() {
            binding.listTitle.text = rawTitle
            binding.listCount.isVisible = mediaList.isNotEmpty()
            binding.listCount.text =
                resources.getQuantityString(R.plurals.downloads_summary_titles, mediaList.size, mediaList.size)
        }

        fun showCount() {
            updateTitle()
            binding.mediaRecyclerView.isVisible = mediaList.isNotEmpty()
            if (mediaList.isEmpty()) binding.emptyState.showEmpty(R.string.nothing_here) else binding.emptyState.hide()
        }

        fun removeRecommended(media: Media): () -> Unit {
            val place = mediaList.indexOfFirst { it.id == media.id }
            if (place < 0) return {}
            mediaList.removeAt(place)
            binding.mediaRecyclerView.adapter?.notifyItemRemoved(place)
            showCount()
            return {
                val back = place.coerceAtMost(mediaList.size)
                mediaList.add(back, media)
                binding.mediaRecyclerView.adapter?.notifyItemInserted(back)
                showCount()
            }
        }
        val onHold: ((Media, () -> Unit) -> Unit)? = { media: Media, usual: () -> Unit ->
            NotInterestedSheet.onHold(this, media, usual, ::removeRecommended)
        }.takeIf { canHide }

        fun applyViewMode(mode: Int) {
            currentMode = if (mode == 1) 1 else 0
            binding.mediaListSkeleton.setMode(if (currentMode == 1) "media_list" else "grid")
            PrefManager.setCustomVal("mediaView", currentMode)
            applyRecyclerPadding()
            binding.mediaRecyclerView.adapter = MediaAdaptor(currentMode, mediaList, this, resizable = true, onHold = onHold)
            binding.mediaRecyclerView.layoutManager = GridLayoutManager(
                this,
                if (currentMode == 1) 1 else CoverSize.chosen().columns(screenWidth)
            )
        }

        CoverSize.attach(binding.mediaRecyclerView, this, isGrid = { currentMode == 0 }) {
            if (currentMode == 0) {
                (binding.mediaRecyclerView.layoutManager as? GridLayoutManager)?.spanCount = CoverSize.chosen().columns(screenWidth)
            }
            binding.mediaRecyclerView.adapter?.notifyDataSetChanged()
        }

        var page = intent.getIntExtra("page", 1)
        var loading = false
        var hasNextPage = true

        fun loadMoreRecommended(isRetryFromEmpty: Boolean = false) {
            if (!canPaginate || loading || !hasNextPage) return
            loading = true
            if (isRetryFromEmpty) {
                binding.emptyState.hide()
                binding.mediaListSkeleton.isVisible = true
            } else {
                binding.mediaListProgressBar.isVisible = true
            }
            lifecycleScope.launch(Dispatchers.IO) {
                var curPage = page
                val addedMedia = arrayListOf<Media>()
                var attempts = 0
                var failed = false
                while (addedMedia.isEmpty() && hasNextPage && attempts < 3) {
                    attempts++
                    curPage++
                    try {
                        val (newMedia, hasNext) = ForYou.more(curPage)
                        hasNextPage = hasNext
                        page = curPage
                        val existingIds = mediaList.map { it.id }.toSet()
                        val uniqueNew = newMedia.filter { it.id !in existingIds }
                        if (uniqueNew.isNotEmpty()) {
                            addedMedia.addAll(uniqueNew)
                        }
                    } catch (e: CancellationException) {
                        // V4 Blocker 2: cancellation is not a load failure.
                        throw e
                    } catch (e: Exception) {
                        Logger.log("Failed to load more recommendations: ${e.message}")
                        failed = true
                        break
                    }
                }
                withContext(Dispatchers.Main) {
                    loading = false
                    binding.mediaListSkeleton.isVisible = false
                    binding.mediaListProgressBar.isVisible = false
                    if (addedMedia.isNotEmpty()) {
                        val startPos = mediaList.size
                        mediaList.addAll(addedMedia)
                        binding.mediaRecyclerView.adapter?.notifyItemRangeInserted(startPos, addedMedia.size)
                        binding.mediaRecyclerView.isVisible = true
                        binding.emptyState.hide()
                        updateTitle()
                    } else if (mediaList.isEmpty()) {
                        binding.mediaRecyclerView.isVisible = false
                        if (failed) {
                            binding.emptyState.showError(R.string.recommended_load_failed) {
                                loadMoreRecommended(isRetryFromEmpty = true)
                            }
                        } else {
                            binding.emptyState.showEmpty(R.string.nothing_here)
                        }
                    } else if (failed) {
                        snackString(R.string.recommended_load_failed)
                    }
                }
            }
        }


        updateTitle()
        applyViewMode(PrefManager.getCustomVal("mediaView", 0))
        binding.layoutToggle.root.bindLayoutToggle(grid = currentMode == 0) { grid ->
            applyViewMode(if (grid) 0 else 1)
            binding.mediaRecyclerView.fadeInContent()
        }

        if (mediaList.isEmpty()) {
            binding.mediaRecyclerView.isVisible = false
            if (canPaginate) {
                page = 0
                loadMoreRecommended(isRetryFromEmpty = true)
            } else {
                binding.emptyState.showEmpty(R.string.nothing_here)
            }
        } else {
            binding.mediaRecyclerView.isVisible = true
            binding.emptyState.hide()
        }

        if (canPaginate) {
            binding.mediaRecyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(v: RecyclerView, dx: Int, dy: Int) {
                    if (dy > 0 && !v.canScrollVertically(1)) {
                        loadMoreRecommended(isRetryFromEmpty = false)
                    }
                    super.onScrolled(v, dx, dy)
                }
            })
        }
    }

    private fun applyRecyclerPadding() {
        // grid: 8dp like the user lists; cards sit at the start of each column, so 8dp is what centres the grid
        val horizontal = if (currentMode == 1) 16f.px else 8f.px
        binding.mediaRecyclerView.updatePadding(
            left = horizontal,
            right = horizontal,
            bottom = navBottomInset + 16f.px
        )
    }

    companion object {
        /** A "Because you watched" row: complete as it is, no more pages. */
        const val BECAUSE = "BECAUSE"
        var passedMedia: ArrayList<Media>? = null
    }
}
