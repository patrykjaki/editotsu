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

class CharacterAdapter(
    private val characterList: MutableList<Character>,
    private val clickEnabled: Boolean = true
) : RecyclerView.Adapter<CharacterAdapter.CharacterViewHolder>() {
    private val enterAnim = EnterAnimationOnce()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): CharacterViewHolder {
        val binding =
            ItemCharacterBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return CharacterViewHolder(binding)
    }

    override fun onBindViewHolder(holder: CharacterViewHolder, position: Int) {
        val binding = holder.binding
        enterAnim.play(binding.root.context, holder.binding.root, position)
        val character = characterList.getOrNull(position) ?: return
        val role = AnilistBioParser.formatRoleLabel(character.role)
        binding.itemCompactRelation.isVisible = role != null
        binding.itemCompactRelation.text = role.orEmpty()
        binding.itemCompactImage.loadImage(character.image)
        binding.itemCompactTitle.text = character.name
    }

    override fun getItemCount(): Int = characterList.size
    inner class CharacterViewHolder(val binding: ItemCharacterBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            itemView.setOnClickListener {
                if (!clickEnabled) return@setOnClickListener
                val char = characterList.getOrNull(bindingAdapterPosition) ?: return@setOnClickListener
                ContextCompat.startActivity(
                    itemView.context,
                    Intent(
                        itemView.context,
                        CharacterDetailsActivity::class.java
                    ).putExtra("character", char as Serializable),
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
                val name = characterList.getOrNull(bindingAdapterPosition)?.name ?: return@setOnLongClickListener false
                copyToClipboard(name)
                true
            }
        }
    }
}