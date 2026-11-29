package ani.dantotsu.media

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.databinding.ItemTitleRecyclerBinding

/**
 * A studio's or a person's shows grouped by year, one home-style row per year: "2026" over a
 * sideways row of cards (owner 2026-11-29); no count after the year, the cards show it. Same title + row layout as the info tab's relations.
 */
class YearRowsAdapter(
    years: Map<String, List<Media>>,
    private val activity: FragmentActivity,
) : RecyclerView.Adapter<YearRowsAdapter.Row>() {

    private val rows = years.entries.filter { it.value.isNotEmpty() }.map { it.key to it.value }
    private val pool = RecyclerView.RecycledViewPool()

    class Row(val binding: ItemTitleRecyclerBinding) : RecyclerView.ViewHolder(binding.root)

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Row {
        val b = ItemTitleRecyclerBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        b.root.layoutParams = b.root.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
        b.itemRecycler.layoutParams = b.itemRecycler.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
        b.itemRecycler.layoutManager = LinearLayoutManager(parent.context, LinearLayoutManager.HORIZONTAL, false)
        b.itemRecycler.setRecycledViewPool(pool)
        return Row(b)
    }

    override fun onBindViewHolder(holder: Row, position: Int) {
        val (year, medias) = rows[position]
        holder.binding.itemTitle.text = if (year == "CANCELLED") relationLabel(year) else year // keep "TBA"
        holder.binding.itemRecycler.adapter = MediaAdaptor(0, medias.toMutableList(), activity)
    }

    override fun getItemCount() = rows.size
}
