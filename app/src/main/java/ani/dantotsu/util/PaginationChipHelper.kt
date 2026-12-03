package ani.dantotsu.util

import android.content.Context
import android.view.LayoutInflater
import android.widget.HorizontalScrollView
import ani.dantotsu.R
import ani.dantotsu.media.MediaNameAdapter
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/** The ranges of a long episode or chapter list ("1–50", "51–100"): one is always picked. */
object PaginationChipHelper {
    /**
     * Splits [total] items into balanced 0-based index ranges.
     * - Up to 50 items: no pagination chips.
     * - 51..249 items: chunks of 50, absorbing a trailing remainder of <= 10 into the previous chunk.
     * - 250+ items: chunks of 100, absorbing a trailing remainder of <= 15 into the previous chunk.
     * Returns empty when everything fits in a single range (e.g. 51..60 items).
     */
    fun computeBuckets(total: Int): List<IntRange> {
        if (total <= 50) return emptyList()
        val chunkSize = if (total >= 250) 100 else 50
        val absorbMax = if (total >= 250) 15 else 10
        val buckets = mutableListOf<IntRange>()
        var start = 0
        while (start < total) {
            val end = minOf(start + chunkSize - 1, total - 1)
            buckets += start..end
            start = end + 1
        }
        if (buckets.size >= 2) {
            val last = buckets.last()
            if (last.last - last.first + 1 <= absorbMax) {
                val prev = buckets[buckets.lastIndex - 1]
                buckets[buckets.lastIndex - 1] = prev.first..last.last
                buckets.removeAt(buckets.lastIndex)
            }
        }
        return if (buckets.size <= 1) emptyList() else buckets
    }

    fun buildChips(
        context: Context,
        chipGroup: ChipGroup,
        scrollView: HorizontalScrollView,
        buckets: List<IntRange>,
        names: Array<String>,
        selected: Int = 0,
        numberOf: (String) -> Float? = MediaNameAdapter::findChapterNumber,
        onChipClicked: (position: Int, start: Int, end: Int) -> Unit
    ) {
        fun label(name: String) = numberOf(name)?.let { if (it % 1 == 0f) it.toInt().toString() else it.toString() } ?: name
        val inflater = LayoutInflater.from(context)
        buckets.forEachIndexed { position, range ->
            val chip = inflater.inflate(R.layout.item_picker_filter_chip, chipGroup, false) as Chip
            val from = label(names[range.first])
            val to = label(names[range.last])
            chip.text = if (from == to) from else "$from\u2013$to"
            chip.isCheckedIconVisible = false
            chip.isChecked = position == selected
            fun centre() = (chip.left - scrollView.width / 2) + (chip.width / 2)
            chip.setOnClickListener {
                chip.isChecked = true
                scrollView.smoothScrollTo(centre(), 0)
                onChipClicked(position, range.first, range.last)
            }
            chipGroup.addView(chip)
            if (position == selected) scrollView.post { scrollView.scrollTo(centre(), 0) }
        }
    }
}
