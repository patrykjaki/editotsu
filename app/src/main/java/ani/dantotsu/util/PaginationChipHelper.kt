package ani.dantotsu.util

import android.content.Context
import android.view.LayoutInflater
import android.widget.HorizontalScrollView
import ani.dantotsu.R
import ani.dantotsu.media.MediaNameAdapter
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup

/** The ranges of a long episode or chapter list ("1–12", "13–24"): one is always picked. */
object PaginationChipHelper {
    fun buildChips(
        context: Context,
        chipGroup: ChipGroup,
        scrollView: HorizontalScrollView,
        limit: Int,
        names: Array<String>,
        arr: Array<Int>,
        selected: Int = 0,
        numberOf: (String) -> Float? = MediaNameAdapter::findChapterNumber,
        onChipClicked: (position: Int, start: Int, end: Int) -> Unit
    ) {
        fun label(name: String) = numberOf(name)?.let { if (it % 1 == 0f) it.toInt().toString() else it.toString() } ?: name
        val inflater = LayoutInflater.from(context)
        for (position in arr.indices) {
            val last = if (position + 1 == arr.size) names.size else (limit * (position + 1))
            val chip = inflater.inflate(R.layout.item_picker_filter_chip, chipGroup, false) as Chip
            val from = label(names[limit * position])
            val to = label(names[last - 1])
            chip.text = if (from == to) from else "$from\u2013$to"
            chip.isCheckedIconVisible = false
            chip.isChecked = position == selected
            fun centre() = (chip.left - scrollView.width / 2) + (chip.width / 2)
            chip.setOnClickListener {
                chip.isChecked = true
                scrollView.smoothScrollTo(centre(), 0)
                onChipClicked(position, limit * position, last - 1)
            }
            chipGroup.addView(chip)
            if (position == selected) scrollView.post { scrollView.scrollTo(centre(), 0) }
        }
    }
}
