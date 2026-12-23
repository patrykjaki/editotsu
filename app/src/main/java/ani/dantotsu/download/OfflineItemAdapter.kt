package ani.dantotsu.download

import android.content.Context
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.loadImage
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

class OfflineItemAdapter(private val context: Context, private var items: List<OfflineItem>) : BaseAdapter() {
    private val inflater = LayoutInflater.from(context)
    private var originalItems: List<OfflineItem> = items
    private val compact = PrefManager.getVal<Int>(PrefName.OfflineView) != 0

    override fun getCount() = items.size

    override fun getItem(position: Int): OfflineItem = items[position]

    override fun getItemId(position: Int) = position.toLong()

    override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
        val view = convertView ?: inflater.inflate(
            if (compact) R.layout.item_media_compact else R.layout.item_media_large, parent, false
        )
        val item = getItem(position)
        val total = view.findViewById<TextView>(R.id.itemCompactTotal)
        if (compact) {
            val tracked = item.progress != "~"
            view.findViewById<TextView>(R.id.itemCompactUserProgress).apply {
                isVisible = tracked
                text = item.progress
            }
            total.text = if (tracked) context.getString(R.string.total_divider, item.total)
            else item.total + item.unitFor(item.total)
        } else {
            view.findViewById<TextView>(R.id.itemTotal).text = item.unitFor(item.totalShort)
            view.findViewById<ImageView>(R.id.itemCompactBanner)
                .loadImage(item.banner?.toString() ?: item.image?.toString())
            total.text = item.totalShort
        }

        view.findViewById<ImageView>(R.id.itemCompactTypeImage).setImageResource(
            when {
                item.unit == OfflineItem.EPISODES -> R.drawable.ic_round_movie_filter_24
                item.type == "Novel" || item.unit == OfflineItem.VOLUMES -> R.drawable.ic_round_book_24
                else -> R.drawable.ic_round_import_contacts_24
            }
        )
        view.findViewById<TextView>(R.id.itemCompactRelation).text = item.type
        view.findViewById<View>(R.id.itemCompactType).isVisible = true
        view.findViewById<ImageView>(R.id.itemCompactImage).loadImage(item.image?.toString())
        view.findViewById<TextView>(R.id.itemCompactTitle).let {
            it.text = item.title
            // the wide list rows are nothing without their title
            it.isVisible = !compact || PrefManager.getVal(PrefName.CoverTitles)
        }
        view.findViewById<TextView>(R.id.itemCompactScore).text = item.score
        view.findViewById<View>(R.id.itemCompactScoreBG).isVisible =
            item.score != "0" && PrefManager.getVal(PrefName.CoverScore)
        view.findViewById<View>(R.id.itemCompactOngoing).isVisible = item.isOngoing
        return view
    }

    fun search(query: String) {
        val found = if (query.isEmpty()) originalItems
        else originalItems.filter { it.title.contains(query, ignoreCase = true) }
        if (found == items) return
        items = found
        notifyDataSetChanged()
    }

    fun setItems(items: List<OfflineItem>) {
        // shown again with nothing changed: the covers stay as they are
        if (items == originalItems) return
        this.items = items
        this.originalItems = items
        notifyDataSetChanged()
    }
}
