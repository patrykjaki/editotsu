package ani.dantotsu.home.status

import android.content.Intent
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.databinding.ItemUserStatusBinding
import ani.dantotsu.getAppString
import ani.dantotsu.loadImage
import ani.dantotsu.profile.ProfileActivity
import ani.dantotsu.profile.User
import ani.dantotsu.setAnimation
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.snackString
import ani.dantotsu.util.ActivityMarkdownCreator

fun sortUserStatusList(users: List<User>): ArrayList<User> {
    if (users.isEmpty()) return arrayListOf()
    // Upstream 5ffa682b: harmonized string set (see PrefManager sanitize).
    val watchedActivity = PrefManager.getCustomVal<Set<String>>("activities", emptySet())
        .mapNotNull { it.toIntOrNull() }.toSet()

    val currentUser = users.firstOrNull { it.id == Anilist.userid }
    val otherUsers = users.filter { it.id != Anilist.userid }

    val sortedOthers = otherUsers.sortedWith(
        compareBy<User> { user ->
            user.activity.isNotEmpty() && user.activity.all { watchedActivity.contains(it.id) }
        }.thenByDescending { user ->
            user.activity.maxOfOrNull { it.createdAt } ?: 0
        }
    )

    val result = ArrayList<User>()
    if (currentUser != null) {
        result.add(currentUser)
    }
    result.addAll(sortedOthers)
    return result
}

class UserStatusAdapter(userList: ArrayList<User>) :
    RecyclerView.Adapter<UserStatusAdapter.UsersViewHolder>() {

    private val user: ArrayList<User> = sortUserStatusList(userList)

    inner class UsersViewHolder(val binding: ItemUserStatusBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            itemView.setOnClickListener {
                val pos = bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION || pos >= user.size) return@setOnClickListener
                if (user[pos].activity.isEmpty()) {
                    // nothing of mine to watch: the tap starts a new one
                    if (user[pos].id == Anilist.userid) compose(itemView.context)
                    else snackString(R.string.no_activity)
                    return@setOnClickListener
                }
                StatusActivity.user = user
                ContextCompat.startActivity(
                    itemView.context,
                    Intent(
                        itemView.context,
                        StatusActivity::class.java
                    ).putExtra("position", pos),
                    null
                )
            }
            itemView.setOnLongClickListener {
                val pos = bindingAdapterPosition
                if (pos == RecyclerView.NO_POSITION || pos >= user.size) return@setOnLongClickListener true
                if (user[pos].id == Anilist.userid) {
                    compose(itemView.context)
                } else {
                    ContextCompat.startActivity(
                        itemView.context,
                        Intent(
                            itemView.context,
                            ProfileActivity::class.java
                        ).putExtra("userId", user[pos].id),
                        null
                    )
                }
                true
            }
        }
    }

    private fun compose(context: android.content.Context) = ContextCompat.startActivity(
        context,
        Intent(context, ActivityMarkdownCreator::class.java).putExtra("type", "activity"),
        null
    )

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): UsersViewHolder {
        return UsersViewHolder(
            ItemUserStatusBinding.inflate(
                LayoutInflater.from(parent.context),
                parent,
                false
            )
        )
    }

    override fun onBindViewHolder(holder: UsersViewHolder, position: Int) {
        val b = holder.binding
        setAnimation(b.root.context, b.root)
        val u = user[position]
        if (u.pfp != null) {
            b.profileUserAvatar.loadImage(u.pfp)
        } else {
            b.profileUserAvatar.setImageResource(R.drawable.ic_round_person_24)
        }
        b.profileUserName.text =
            if (Anilist.userid == u.id) getAppString(R.string.your_story) else u.name
        // Upstream 5ffa682b: harmonized string set (see PrefManager sanitize).
        val watchedActivity = PrefManager.getCustomVal<Set<String>>("activities", emptySet())
            .mapNotNull { it.toIntOrNull() }.toSet()
        val booleanList = u.activity.map { watchedActivity.contains(it.id) }
        b.profileUserStatusIndicator.setParts(
            u.activity.size,
            booleanList,
            u.id == Anilist.userid
        )
    }

    override fun getItemCount(): Int = user.size
}
