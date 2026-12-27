package ani.dantotsu.media

import android.app.Activity
import android.content.Intent
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.app.ActivityOptionsCompat
import androidx.core.content.ContextCompat
import androidx.core.util.Pair
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.copyToClipboard
import ani.dantotsu.databinding.ItemCharacterBinding
import ani.dantotsu.loadImage
import ani.dantotsu.EnterAnimationOnce
import ani.dantotsu.util.findActivity
import java.io.Serializable

class AuthorAdapter(
    private val authorList: MutableList<Author>,
    private val clickEnabled: Boolean = true
) : RecyclerView.Adapter<AuthorAdapter.AuthorViewHolder>() {
    private val enterAnim = EnterAnimationOnce()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): AuthorViewHolder {
        val binding =
            ItemCharacterBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return AuthorViewHolder(binding)
    }

    override fun onBindViewHolder(holder: AuthorViewHolder, position: Int) {
        val binding = holder.binding
        enterAnim.play(binding.root.context, holder.binding.root, position)
        val author = authorList.getOrNull(position) ?: return
        val role = AnilistBioParser.formatRoleLabel(author.role)
        binding.itemCompactRelation.isVisible = role != null
        binding.itemCompactRelation.text = role.orEmpty()
        binding.itemCompactImage.loadImage(author.image)
        binding.itemCompactTitle.text = author.name
    }

    override fun getItemCount(): Int = authorList.size
    inner class AuthorViewHolder(val binding: ItemCharacterBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            itemView.setOnClickListener {
                if (!clickEnabled) return@setOnClickListener
                val author = authorList.getOrNull(bindingAdapterPosition) ?: return@setOnClickListener
                ContextCompat.startActivity(
                    itemView.context,
                    Intent(
                        itemView.context,
                        AuthorActivity::class.java
                    ).putExtra("author", author as Serializable),
                    itemView.context.findActivity<Activity>()?.let { page ->
                        ActivityOptionsCompat.makeSceneTransitionAnimation(
                            page,
                            Pair.create(
                                binding.itemCompactImage,
                                ViewCompat.getTransitionName(binding.itemCompactImage) ?: "characterCover"
                            ),
                        ).toBundle()
                    }
                )
            }
            itemView.setOnLongClickListener {
                val name = authorList.getOrNull(bindingAdapterPosition)?.name ?: return@setOnLongClickListener false
                copyToClipboard(name)
                true
            }
        }
    }
}