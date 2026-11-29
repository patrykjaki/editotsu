package ani.dantotsu.profile

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.User
import ani.dantotsu.databinding.ActivityFollowBinding
import ani.dantotsu.initActivity
import ani.dantotsu.others.hide
import ani.dantotsu.others.setIconToggleSelected
import ani.dantotsu.others.showEmpty
import ani.dantotsu.others.showError
import ani.dantotsu.px
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import com.xwray.groupie.GroupieAdapter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class FollowActivity : AppCompatActivity() {
    private lateinit var binding: ActivityFollowBinding
    val adapter = GroupieAdapter()
    var users: List<User>? = null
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
        applyToggleState()

        binding.listRecyclerView.adapter = adapter
        binding.followerList.setOnClickListener {
            if (layoutMode != 0) {
                layoutMode = 0
                PrefManager.setVal(PrefName.FollowerLayout, 0)
                applyToggleState()
                applyRecyclerPadding()
                fillList()
            }
        }
        binding.followerGrid.setOnClickListener {
            if (layoutMode != 1) {
                layoutMode = 1
                PrefManager.setVal(PrefName.FollowerLayout, 1)
                applyToggleState()
                applyRecyclerPadding()
                fillList()
            }
        }
        binding.followSwipeRefresh.setOnRefreshListener {
            loadUsers(fromSwipe = true)
        }

        loadUsers(fromSwipe = false)
    }

    private fun applyToggleState() {
        binding.followerList.setIconToggleSelected(layoutMode == 0)
        binding.followerGrid.setIconToggleSelected(layoutMode == 1)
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
        if (!fromSwipe) {
            binding.emptyState.hide()
            binding.listProgressBar.isVisible = true
        }
        loadJob = lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                try {
                    val fetched = if (isFollowingList) {
                        Anilist.query.userFollowing(userId)
                    } else {
                        Anilist.query.userFollowers(userId)
                    }
                    Result.success(fetched)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
            }
            binding.listProgressBar.isVisible = false
            binding.followSwipeRefresh.isRefreshing = false
            result.fold(
                onSuccess = { fetched ->
                    users = fetched
                    fillList()
                },
                onFailure = {
                    if (users.isNullOrEmpty()) {
                        adapter.clear()
                        binding.emptyState.showError(R.string.follow_load_failed) {
                            loadUsers(fromSwipe = false)
                        }
                    }
                }
            )
        }
    }

    private fun fillList() {
        adapter.clear()
        val list = users.orEmpty()
        if (list.isEmpty()) {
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
        val isGrid = layoutMode == 1
        list.forEach { user ->
            adapter.add(FollowerItem(isGrid, user, lifecycleScope) { onUserClick(it) })
        }
    }

    private fun onUserClick(id: Int) {
        startActivity(Intent(this, ProfileActivity::class.java).putExtra("userId", id))
    }
}
