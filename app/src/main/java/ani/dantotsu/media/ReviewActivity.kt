package ani.dantotsu.media

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.databinding.ActivityFollowBinding
import ani.dantotsu.initActivity
import ani.dantotsu.others.hide
import ani.dantotsu.others.showEmpty
import ani.dantotsu.others.showError
import ani.dantotsu.px
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.util.ActivityMarkdownCreator
import com.xwray.groupie.GroupieAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReviewActivity : AppCompatActivity() {
    private lateinit var binding: ActivityFollowBinding
    val adapter = GroupieAdapter()
    private val reviews = mutableListOf<Query.Review>()
    var mediaId = 0
    private var currentPage: Int = 1
    private var hasNextPage: Boolean = true
    private var loadingPage: Boolean = false
    private var loadJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        binding = ActivityFollowBinding.inflate(layoutInflater)
        binding.listProgressBar.setMode("posts")
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            val bottomInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            binding.listToolbar.updateLayoutParams { height = 64f.px + topInset }
            binding.listToolbar.updatePadding(top = topInset)
            // item_reviews.xml brings the 16dp gutter itself.
            binding.listRecyclerView.updatePadding(left = 0, right = 0, bottom = bottomInset + 16f.px)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        mediaId = intent.getIntExtra("mediaId", -1)
        if (mediaId == -1) {
            finish()
            return
        }

        binding.layoutToggle.root.isVisible = false
        binding.followFilterButton.setIconResource(R.drawable.ic_add)
        binding.followFilterButton.contentDescription = getString(R.string.create_new_review)
        binding.followFilterButton.setOnClickListener {
            ContextCompat.startActivity(
                this,
                Intent(this, ActivityMarkdownCreator::class.java)
                    .putExtra("type", "review")
                    .putExtra("mediaId", mediaId),
                null
            )
        }
        binding.followFilterButton.isVisible = Anilist.token != null
        binding.listTitle.text = getString(R.string.reviews)
        binding.listBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        val layoutManager = LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        binding.listRecyclerView.layoutManager = layoutManager
        binding.listRecyclerView.adapter = adapter
        binding.listRecyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                super.onScrolled(recyclerView, dx, dy)
                if (dy > 0 && hasNextPage && !loadingPage && !recyclerView.canScrollVertically(1) &&
                    adapter.itemCount > 0 &&
                    layoutManager.findLastVisibleItemPosition() == adapter.itemCount - 1
                ) {
                    loadNextPage()
                }
            }
        })

        binding.followSwipeRefresh.setOnRefreshListener {
            loadInitial(fromSwipe = true)
        }

        loadInitial(fromSwipe = false)
    }

    private fun loadInitial(fromSwipe: Boolean) {
        loadJob?.cancel()
        loadingPage = true
        binding.emptyState.hide()
        binding.listProgressBar.isVisible = true
        if (fromSwipe) binding.listRecyclerView.visibility = View.INVISIBLE
        loadJob = lifecycleScope.launch {
            val response = withContext(Dispatchers.IO) {
                try {
                    Anilist.query.getReviews(mediaId, 1)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
            loadingPage = false
            binding.listProgressBar.isVisible = false
            binding.listRecyclerView.isVisible = true
            binding.followSwipeRefresh.isRefreshing = false
            val page = response?.data?.page
            if (page == null) {
                if (reviews.isEmpty()) {
                    binding.emptyState.showError(R.string.reviews_load_failed) {
                        loadInitial(fromSwipe = false)
                    }
                }
                return@launch
            }
            currentPage = page.pageInfo?.currentPage ?: 1
            hasNextPage = page.pageInfo?.hasNextPage ?: false
            reviews.clear()
            page.reviews?.let { reviews.addAll(it) }
            fillList()
        }
    }

    private fun loadNextPage() {
        loadingPage = true
        binding.followRefresh.isVisible = true
        lifecycleScope.launch {
            val nextPage = currentPage + 1
            val response = withContext(Dispatchers.IO) {
                try {
                    Anilist.query.getReviews(mediaId, nextPage)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
            loadingPage = false
            binding.followRefresh.isVisible = false
            val page = response?.data?.page
            if (page != null) {
                currentPage = page.pageInfo?.currentPage ?: nextPage
                hasNextPage = page.pageInfo?.hasNextPage ?: false
                val incoming = page.reviews.orEmpty()
                if (incoming.isNotEmpty()) {
                    reviews.addAll(incoming)
                    incoming.forEach { adapter.add(ReviewAdapter(it)) }
                }
            }
        }
    }

    private fun fillList() {
        adapter.clear()
        if (reviews.isEmpty()) {
            binding.emptyState.showEmpty(R.string.reviews_empty)
            return
        }
        binding.emptyState.hide()
        reviews.forEach { adapter.add(ReviewAdapter(it)) }
    }
}
