package ani.dantotsu.media

import android.content.Intent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemFollowerGridBinding
import ani.dantotsu.loadImage
import ani.dantotsu.others.ImageViewDialog
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.User
import ani.dantotsu.setAnimation
import java.util.Locale

class MediaSocialAdapter(
    val user: ArrayList<User>,
    val type: String,
    val activity: FragmentActivity
) : RecyclerView.Adapter<MediaSocialAdapter.FollowerGridViewHolder>() {

    inner class FollowerGridViewHolder(val binding: ItemFollowerGridBinding) :
        RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): FollowerGridViewHolder {
        return FollowerGridViewHolder(
            ItemFollowerGridBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
        )
    }

    override fun onBindViewHolder(holder: FollowerGridViewHolder, position: Int) {
        holder.binding.apply {
            val u = user[position]
            val score = u.score?.div(10.0) ?: 0.0
            setAnimation(root.context, root)
            profileUserName.text = u.name
            profileInfo.apply {
                text = formatStatus(u.status, type)
                visibility = if (text.isNullOrEmpty()) View.GONE else View.VISIBLE
            }
            profileCompactUserProgress.text = (u.progress ?: 0).toString()
            profileCompactScore.text = score.toString()
            " / ${u.totalEpisodes ?: "~"}".also { profileCompactTotal.text = it }
            if (u.pfp != null) {
                profileUserAvatar.loadImage(u.pfp)
            } else {
                profileUserAvatar.setImageResource(R.drawable.ic_round_person_24)
            }

            profileCompactScoreBG.apply {
                if (score > 0.0) {
                    visibility = View.VISIBLE
                    background = ContextCompat.getDrawable(root.context, R.drawable.user_score)
                } else {
                    visibility = View.GONE
                }
            }

            profileCompactProgressContainer.visibility = View.VISIBLE

            val openProfile = View.OnClickListener {
                ContextCompat.startActivity(
                    root.context,
                    Intent(root.context, ProfileActivity::class.java)
                        .putExtra("userId", u.id),
                    null
                )
            }
            root.setOnClickListener(openProfile)
            profileUserAvatar.setOnClickListener(openProfile)
            profileUserAvatarContainer.setOnLongClickListener {
                ImageViewDialog.newInstance(
                    activity,
                    activity.getString(R.string.avatar, u.name),
                    u.pfp
                )
            }
        }
    }

    private fun formatStatus(raw: String?, mediaType: String): String = when (raw?.uppercase(Locale.ROOT)) {
        null, "" -> ""
        "CURRENT" -> if (mediaType == "ANIME") "Watching" else "Reading"
        "COMPLETED" -> "Completed"
        "PAUSED" -> "Paused"
        "DROPPED" -> "Dropped"
        "PLANNING" -> "Planning"
        "REPEATING" -> if (mediaType == "ANIME") "Rewatching" else "Rereading"
        else -> raw.lowercase(Locale.ROOT).replace('_', ' ').replaceFirstChar { it.uppercaseChar() }
    }

    override fun getItemCount(): Int = user.size
}
