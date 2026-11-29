package ani.dantotsu.profile

import android.content.res.ColorStateList
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isGone
import androidx.core.view.updateLayoutParams
import androidx.viewbinding.ViewBinding
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.User
import ani.dantotsu.databinding.ItemFollowerBinding
import ani.dantotsu.databinding.ItemFollowerGridBinding
import ani.dantotsu.loadImage
import ani.dantotsu.snackString
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.xwray.groupie.viewbinding.BindableItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Shared follow-status pill styling and click wiring for [FollowerItem] and [UsersAdapter].
 * Active following uses `colorSecondaryContainer` tonal fill; non-following uses an outlined pill
 * so it stays legible over blurred user banners in light, dark and OLED themes.
 */
internal fun bindFollowStatusChip(
    chip: Chip,
    userId: Int,
    getIsFollowing: () -> Boolean?,
    setIsFollowing: (Boolean) -> Unit,
    isFollower: Boolean?,
    hide: Boolean,
    launchScope: () -> CoroutineScope?,
) {
    chip.isGone = hide
    if (hide) {
        chip.setOnClickListener(null)
        return
    }

    fun render() {
        val following = getIsFollowing() == true
        val follower = isFollower == true
        chip.text = chip.context.getString(
            when {
                following && follower -> R.string.mutual
                following -> R.string.unfollow
                follower -> R.string.follows_you
                else -> R.string.follow
            }
        )
        val density = chip.resources.displayMetrics.density
        if (following) {
            chip.chipBackgroundColor = ColorStateList.valueOf(
                MaterialColors.getColor(chip, com.google.android.material.R.attr.colorSecondaryContainer)
            )
            chip.setTextColor(
                MaterialColors.getColor(chip, com.google.android.material.R.attr.colorOnSecondaryContainer)
            )
            chip.chipStrokeWidth = 0f
        } else {
            chip.chipBackgroundColor = ColorStateList.valueOf(
                MaterialColors.getColor(chip, com.google.android.material.R.attr.colorSurfaceContainerLow)
            )
            chip.setTextColor(
                MaterialColors.getColor(chip, com.google.android.material.R.attr.colorOnSurface)
            )
            chip.chipStrokeColor = ColorStateList.valueOf(
                MaterialColors.getColor(chip, com.google.android.material.R.attr.colorOutlineVariant)
            )
            chip.chipStrokeWidth = density
        }
    }

    render()

    chip.setOnClickListener {
        val scope = launchScope() ?: return@setOnClickListener
        scope.launch(Dispatchers.IO) {
            val res = Anilist.mutation.toggleFollow(userId)
            if (res?.data?.toggleFollow != null) {
                withContext(Dispatchers.Main) {
                    snackString(R.string.success)
                    setIsFollowing(res.data.toggleFollow.isFollowing)
                    render()
                }
            }
        }
    }
}

class FollowerItem(
    private val grid: Boolean,
    private val user: User,
    private val scope: CoroutineScope,
    val clickCallback: (Int) -> Unit
) : BindableItem<ViewBinding>() {

    override fun bind(viewBinding: ViewBinding, position: Int) {
        val username = user.name ?: "Unknown"

        if (grid) {
            val binding = viewBinding as ItemFollowerGridBinding
            binding.root.updateLayoutParams { width = ViewGroup.LayoutParams.MATCH_PARENT }
            binding.profileUserName.text = username
            val avatarUrl = user.avatar?.medium
            if (avatarUrl != null) {
                binding.profileUserAvatar.loadImage(avatarUrl)
            } else {
                binding.profileUserAvatar.setImageResource(R.drawable.ic_round_person_24)
            }
            binding.root.setOnClickListener { clickCallback(user.id) }
        } else {
            val binding = viewBinding as ItemFollowerBinding
            binding.profileUserName.text = username
            val avatarUrl = user.avatar?.medium
            if (avatarUrl != null) {
                binding.profileUserAvatar.loadImage(avatarUrl)
            } else {
                binding.profileUserAvatar.setImageResource(R.drawable.ic_round_person_24)
            }
            blurImage(binding.profileBannerImage, user.bannerImage ?: user.avatar?.medium)

            bindFollowStatusChip(
                chip = binding.followStatusChip,
                userId = user.id,
                getIsFollowing = { user.isFollowing },
                setIsFollowing = { user.isFollowing = it },
                isFollower = user.isFollower,
                hide = user.id == Anilist.userid || Anilist.userid == null ||
                    user.isFollowing == null || user.isFollower == null,
                launchScope = { scope },
            )

            binding.root.setOnClickListener { clickCallback(user.id) }
        }
    }

    override fun getLayout(): Int {
        return if (grid) R.layout.item_follower_grid else R.layout.item_follower
    }

    override fun initializeViewBinding(view: View): ViewBinding {
        return if (grid) {
            ItemFollowerGridBinding.bind(view)
        } else {
            ItemFollowerBinding.bind(view)
        }
    }
}
