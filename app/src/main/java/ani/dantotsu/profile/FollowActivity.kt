package ani.dantotsu.profile

import android.content.Intent
import android.os.Bundle
import android.view.View
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.User
import ani.dantotsu.databinding.ActivityFollowBinding
import ani.dantotsu.initActivity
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
import com.xwray.groupie.GroupieAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FollowActivity : AppCompatActivity() {
    private lateinit var binding: ActivityFollowBinding
    val adapter = GroupieAdapter()
    private val users = mutableListOf<User>()
    private var nextPage: Int? = 1
    private var layoutMode: Int = 0
    private var navBottomInset: Int = 0
    private var isFollowingList: Boolean = false
    private var userId: Int = 0
    private var loadJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        initActivity(this)
        binding = ActivityFollowBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val topInset = insets.getInsets(WindowInsetsCompat.Type.statusBars()).top
            navBottomInset = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            binding.listToolbar.updateLayoutParams { height = 64f.px + topInset }
            binding.listToolbar.updatePadding(top = topInset)
            applyRecyclerPadding()
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        val title = intent.getStringExtra("title").orEmpty()
        userId = intent.getIntExtra("userId", 0)
        isFollowingList = title.equals(getString(R.string.following), ignoreCase = true) ||
            title.equals("Following", ignoreCase = true)
        binding.listTitle.text = title.ifBlank {
            getString(if (isFollowingList) R.string.following else R.string.followers)
        }

        binding.followFilterButton.isVisible = false
        binding.listBack.setOnClickListener { onBackPressedDispatcher.onBackPressed() }

        layoutMode = if (PrefManager.getVal<Int>(PrefName.FollowerLayout) == 1) 1 else 0

        binding.listRecyclerView.adapter = adapter
        binding.layoutToggle.root.bindLayoutToggle(grid = layoutMode == 1) { grid ->
            layoutMode = if (grid) 1 else 0
            PrefManager.setVal(PrefName.FollowerLayout, layoutMode)
            applyRecyclerPadding()
            fillList()
            binding.listRecyclerView.fadeInContent()
        }
        binding.followSwipeRefresh.setOnRefreshListener {
            loadUsers(fromSwipe = true)
        }

        binding.listRecyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                if (dy > 0 && !recyclerView.canScrollVertically(1)) nextPage?.let(::loadPage)
            }
        })

        loadUsers(fromSwipe = false)
    }

    private fun applyRecyclerPadding() {
        val horizontal = if (layoutMode == 1) 8f.px else 16f.px
        binding.listRecyclerView.updatePadding(
            left = horizontal,
            right = horizontal,
            bottom = navBottomInset + 16f.px
        )
    }

    private fun loadUsers(fromSwipe: Boolean) {
        loadJob?.cancel()
        binding.emptyState.hide()
        binding.listProgressBar.isVisible = true
        if (fromSwipe) binding.listRecyclerView.visibility = View.INVISIBLE
        loadPage(1)
    }

    /** Fifty people at a time: asking for all of them first took minutes for a known profile. */
    private fun loadPage(page: Int) {
        nextPage = null
        binding.followRefresh.isVisible = page > 1
        loadJob = lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) {
                try {
                    Anilist.query.userFollowPage(userId, isFollowingList, page)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Logger.log(e)
                    null
                }
            }
            binding.listProgressBar.isVisible = false
            binding.listRecyclerView.isVisible = true
            binding.followSwipeRefresh.isRefreshing = false
            binding.followRefresh.isVisible = false
            if (loaded == null) {
                nextPage = page
                if (users.isEmpty()) {
                    adapter.clear()
                    binding.emptyState.showError(R.string.follow_load_failed) { loadUsers(fromSwipe = false) }
                } else {
                    snackString(R.string.follow_load_failed)
                }
                return@launch
            }
            if (loaded.pageInfo?.hasNextPage == true) nextPage = page + 1
            val people = (if (isFollowingList) loaded.following else loaded.followers).orEmpty()
            if (page == 1) {
                users.clear()
                users.addAll(people)
                fillList()
            } else {
                users.addAll(people)
                adapter.addAll(people.map(::userItem))
            }
        }
    }

    private fun userItem(user: User) =
        FollowerItem(layoutMode == 1, user, lifecycleScope) { onUserClick(it) }

    private fun fillList() {
        adapter.clear()
        if (users.isEmpty()) {
            binding.emptyState.showEmpty(
                if (isFollowingList) R.string.following_empty else R.string.followers_empty
            )
            return
        }
        binding.emptyState.hide()
        val screenWidth = resources.displayMetrics.run { widthPixels / density }
        binding.listRecyclerView.layoutManager = if (layoutMode == 1) {
            GridLayoutManager(
                this,
                (screenWidth / 112f).toInt().coerceAtLeast(3),
                GridLayoutManager.VERTICAL,
                false
            )
        } else {
            LinearLayoutManager(this, LinearLayoutManager.VERTICAL, false)
        }
        adapter.addAll(users.map(::userItem))
    }

    private fun onUserClick(id: Int) {
        startActivity(Intent(this, ProfileActivity::class.java).putExtra("userId", id))
    }
}
