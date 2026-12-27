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

class StudioAdapter(
    private val studioList: MutableList<Studio>
) : RecyclerView.Adapter<StudioAdapter.StudioViewHolder>() {
    private val enterAnim = EnterAnimationOnce()

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): StudioViewHolder {
        val binding =
            ItemCharacterBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return StudioViewHolder(binding)
    }

    override fun onBindViewHolder(holder: StudioViewHolder, position: Int) {
        val binding = holder.binding
        enterAnim.play(binding.root.context, holder.binding.root, position)
        val studio = studioList.getOrNull(position) ?: return
        binding.itemCompactRelation.isVisible = false
        binding.itemCompactImage.loadImage(studio.imageUrl)
        binding.itemCompactTitle.text = studio.name
    }

    override fun getItemCount(): Int = studioList.size
    inner class StudioViewHolder(val binding: ItemCharacterBinding) :
        RecyclerView.ViewHolder(binding.root) {
        init {
            itemView.setOnClickListener {
                val studio = studioList.getOrNull(bindingAdapterPosition) ?: return@setOnClickListener
                ContextCompat.startActivity(
                    itemView.context,
                    Intent(
                        itemView.context,
                        StudioActivity::class.java
                    ).putExtra("studio", studio as Serializable),
                    itemView.context.findActivity<Activity>()?.let { page ->
                        ActivityOptionsCompat.makeSceneTransitionAnimation(
                            page,
                            Pair.create(
                                binding.itemCompactImage,
                                ViewCompat.getTransitionName(binding.itemCompactImage)!!
                            ),
                        ).toBundle()
                    }
                )
            }
            itemView.setOnLongClickListener {
                val name = studioList.getOrNull(bindingAdapterPosition)?.name ?: return@setOnLongClickListener false
                copyToClipboard(name)
                true
            }
        }
    }
}