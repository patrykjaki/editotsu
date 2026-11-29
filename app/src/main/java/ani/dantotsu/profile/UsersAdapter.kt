package ani.dantotsu.profile

import android.content.Intent
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import ani.dantotsu.R
import ani.dantotsu.blurImage
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.databinding.ItemFollowerBinding
import ani.dantotsu.databinding.ItemFollowerGridBinding
import ani.dantotsu.loadImage
import ani.dantotsu.openLinkInCustomTab
import ani.dantotsu.setAnimation
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

class UsersAdapter(private val user: MutableList<User>, private val grid: Boolean = false) :
    RecyclerView.Adapter<UsersAdapter.UsersViewHolder>() {

    private val rescueMode: Boolean = PrefManager.getVal(PrefName.RescueMode)

    inner class UsersViewHolder(val binding: ViewBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            itemView.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos < 0 || pos >= user.size) return@setOnClickListener
                val u = user[pos]
                if (rescueMode) {
                    val malUrl = u.banner ?: "https://myanimelist.net/profile/${u.name}"
                    openLinkInCustomTab(malUrl)
                } else {
                    ContextCompat.startActivity(
                        binding.root.context,
                        Intent(binding.root.context, ProfileActivity::class.java)
                            .putExtra("userId", u.id),
                        null
                    )
                }
            }
        }
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): UsersViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return UsersViewHolder(
            if (grid) ItemFollowerGridBinding.inflate(inflater, parent, false)
            else ItemFollowerBinding.inflate(inflater, parent, false)
        )
    }

    override fun onBindViewHolder(holder: UsersViewHolder, position: Int) {
        setAnimation(holder.binding.root.context, holder.binding.root)
        val u = user.getOrNull(position) ?: return
        if (grid) {
            val b = holder.binding as ItemFollowerGridBinding
            b.root.updateLayoutParams { width = ViewGroup.LayoutParams.MATCH_PARENT }
            if (u.pfp != null) {
                b.profileUserAvatar.loadImage(u.pfp)
            } else {
                b.profileUserAvatar.setImageResource(R.drawable.ic_round_person_24)
            }
            b.profileUserName.text = u.name
            b.profileCompactScoreBG.isVisible = false
            b.profileInfo.isVisible = false
            b.profileCompactProgressContainer.isVisible = false
        } else {
            val b = holder.binding as ItemFollowerBinding
            if (u.pfp != null) {
                b.profileUserAvatar.loadImage(u.pfp)
            } else {
                b.profileUserAvatar.setImageResource(R.drawable.ic_round_person_24)
            }
            if (rescueMode) {
                b.profileBannerImage.loadImage(u.pfp)
            } else {
                blurImage(b.profileBannerImage, u.banner ?: u.pfp)
            }
            b.profileUserName.text = u.name
            bindFollowStatusChip(
                chip = b.followStatusChip,
                userId = u.id,
                getIsFollowing = { u.isFollowing },
                setIsFollowing = { u.isFollowing = it },
                isFollower = u.isFollower,
                hide = rescueMode || u.id == Anilist.userid || Anilist.userid == null || u.isFollowing == null,
                launchScope = { b.root.findViewTreeLifecycleOwner()?.lifecycleScope },
            )
        }
    }

    override fun getItemCount(): Int = user.size
}
