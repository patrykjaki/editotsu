package ani.dantotsu.media

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import androidx.appcompat.widget.TooltipCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemFilterOptionBinding
import ani.dantotsu.databinding.ItemYearCellBinding
import ani.dantotsu.databinding.SheetFilterPickerBinding
import ani.dantotsu.databinding.SheetYearPickerBinding
import ani.dantotsu.others.useChoiceChips
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import java.util.Calendar

/**
 * Focused, content-sized Material 3 pickers for Search Filters:
 * - [showOptions]: 48dp option rows, or wrapping chips for a long list of short names (Source).
 * - [showYearGrid]: compact 4-column Year grid with decade quick-jump chips and zero repeated years.
 */
object SearchFilterPickers {

    data class Option(val key: String, val label: String)

    /**
     * Where a picker shows. Null: its own bottom sheet (opened from the search bar chips).
     * Inside the filters sheet the picker swaps in place with a back arrow, never a sheet on a sheet.
     */
    interface PickerHost {
        fun show(content: View)
        fun close()
    }

    fun showOptions(
        context: Context,
        title: CharSequence,
        primaryOptions: List<Option>,
        selectedKey: String?,
        asChips: Boolean = false,
        allowClear: Boolean = true,
        host: PickerHost? = null,
        onPick: (String?) -> Unit,
    ): BottomSheetDialog? {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return null
        val dialog = if (host == null) BottomSheetDialog(context) else null
        val b = SheetFilterPickerBinding.inflate(LayoutInflater.from(context))
        val close: () -> Unit = { if (host != null) host.close() else dialog?.dismiss() }

        b.filterPickerTitle.text = title
        val clearCd = context.getString(R.string.search_filter_clear_cd, title)
        b.filterPickerClear.isVisible = allowClear && selectedKey != null
        b.filterPickerClear.contentDescription = clearCd
        TooltipCompat.setTooltipText(b.filterPickerClear, clearCd)
        b.filterPickerClear.setOnClickListener {
            onPick(null)
            close()
        }

        val pick: (String) -> Unit = { key ->
            onPick(if (allowClear && key == selectedKey) null else key)
            close()
        }
        b.filterPickerList.isVisible = !asChips
        b.filterPickerChips.isVisible = asChips
        if (asChips) {
            primaryOptions.forEach { option ->
                val chip = LayoutInflater.from(context)
                    .inflate(R.layout.item_picker_filter_chip, b.filterPickerChips, false) as Chip
                chip.id = View.generateViewId()
                chip.text = option.label
                chip.isChecked = option.key == selectedKey
                chip.setOnClickListener { pick(option.key) }
                b.filterPickerChips.addView(chip)
            }
            b.filterPickerChips.useChoiceChips()
        }
        val adapter = OptionAdapter(if (asChips) emptyList() else primaryOptions, selectedKey, pick)

        val layoutManager = LinearLayoutManager(context)
        b.filterPickerList.layoutManager = layoutManager
        b.filterPickerList.adapter = adapter
        b.filterPickerList.itemAnimator = null

        val selectedPos = primaryOptions.indexOfFirst { it.key == selectedKey }
        if (!asChips && selectedPos > 5) {
            layoutManager.scrollToPositionWithOffset(selectedPos, (48 * context.resources.displayMetrics.density).toInt())
        }

        applyNavBarInset(b.root)
        if (host != null) {
            b.filterPickerHandle.isVisible = false
            b.filterPickerBack.isVisible = true
            b.filterPickerBack.setOnClickListener { host.close() }
            host.show(b.root)
            ViewCompat.requestApplyInsets(b.root)
            return null
        }
        dialog!!.setContentView(b.root)
        dialog.setTitle(title)
        dialog.behavior.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        dialog.show()
        applySurfaceBackground(dialog, b.root)
        ViewCompat.requestApplyInsets(b.root)
        return dialog
    }

    fun showYearGrid(
        context: Context,
        selectedYear: Int?,
        maxYear: Int = Calendar.getInstance().get(Calendar.YEAR) + 1,
        host: PickerHost? = null,
        onPick: (Int?) -> Unit,
    ): BottomSheetDialog? {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return null
        val years = SearchFilterPolicy.yearsDescending(maxYear)
        val decades = SearchFilterPolicy.decades(years)
        val dialog = if (host == null) BottomSheetDialog(context) else null
        val close: () -> Unit = { if (host != null) host.close() else dialog?.dismiss() }
        val inflater = LayoutInflater.from(context)
        val b = SheetYearPickerBinding.inflate(inflater)

        val title = b.yearPickerTitle.text
        val clearCd = context.getString(R.string.search_filter_clear_cd, title)
        b.yearPickerClear.isVisible = selectedYear != null
        b.yearPickerClear.contentDescription = clearCd
        TooltipCompat.setTooltipText(b.yearPickerClear, clearCd)
        b.yearPickerClear.setOnClickListener {
            onPick(null)
            close()
        }

        val activeDecade = selectedYear?.let(SearchFilterPolicy::decadeOf)
            ?: SearchFilterPolicy.lastYearDecade?.takeIf { d -> decades.any { it.decade == d } }
            ?: decades.firstOrNull()?.decade

        // The grid shows one decade at a time (at most 10 years, no scrolling); the decade
        // chips wrap onto a second row instead of running off the screen edge.
        val adapter = YearGridAdapter(SearchFilterPolicy.yearsInDecade(years, activeDecade), selectedYear) { picked ->
            SearchFilterPolicy.lastYearDecade = SearchFilterPolicy.decadeOf(picked)
            val next = if (picked == selectedYear) null else picked
            onPick(next)
            close()
        }
        b.yearPickerGrid.layoutManager = GridLayoutManager(context, YEAR_COLUMNS)
        b.yearPickerGrid.adapter = adapter
        b.yearPickerGrid.itemAnimator = null

        val decadeChips = LinkedHashMap<Int, Chip>(decades.size)
        decades.forEach { jump ->
            val chip = inflater.inflate(R.layout.item_picker_filter_chip, b.yearPickerDecades, false) as Chip
            chip.id = View.generateViewId()
            chip.text = context.getString(R.string.search_filter_decade, jump.decade)
            chip.isChecked = jump.decade == activeDecade
            chip.setOnClickListener {
                SearchFilterPolicy.lastYearDecade = jump.decade
                decadeChips.forEach { (d, c) -> c.isChecked = d == jump.decade }
                adapter.submit(SearchFilterPolicy.yearsInDecade(years, jump.decade))
            }
            decadeChips[jump.decade] = chip
            b.yearPickerDecades.addView(chip)
        }
        b.yearPickerDecades.useChoiceChips()

        applyNavBarInset(b.root)
        if (host != null) {
            b.yearPickerHandle.isVisible = false
            b.yearPickerBack.isVisible = true
            b.yearPickerBack.setOnClickListener { host.close() }
            host.show(b.root)
            ViewCompat.requestApplyInsets(b.root)
            return null
        }
        dialog!!.setContentView(b.root)
        dialog.setTitle(title)
        dialog.behavior.apply {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        dialog.show()
        applySurfaceBackground(dialog, b.root)
        ViewCompat.requestApplyInsets(b.root)
        return dialog
    }

    private fun applyNavBarInset(root: View) {
        val basePadding = root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(root) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = basePadding + nav)
            insets
        }
    }

    private fun applySurfaceBackground(dialog: BottomSheetDialog, root: View) {
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.backgroundTintList =
            ColorStateList.valueOf(
                MaterialColors.getColor(root, com.google.android.material.R.attr.colorSurfaceContainerLow),
            )
    }

    private fun roundedRippleBackground(
        view: View,
        cornerDp: Float,
        fillColor: Int,
        strokeColor: Int? = null,
    ): RippleDrawable {
        val density = view.resources.displayMetrics.density
        val shape = ShapeAppearanceModel.builder()
            .setAllCornerSizes(cornerDp * density)
            .build()
        val content = MaterialShapeDrawable(shape).apply {
            setFillColor(ColorStateList.valueOf(fillColor))
            if (strokeColor != null) {
                setStroke(1f * density, strokeColor)
            }
        }
        val mask = MaterialShapeDrawable(shape).apply {
            setFillColor(ColorStateList.valueOf(Color.WHITE))
        }
        val ripple = MaterialColors.getColor(view, androidx.appcompat.R.attr.colorControlHighlight)
        return RippleDrawable(ColorStateList.valueOf(ripple), content, mask)
    }

    private class OptionHolder(val binding: ItemFilterOptionBinding) : RecyclerView.ViewHolder(binding.root)

    private class OptionAdapter(
        private val options: List<Option>,
        private val selectedKey: String?,
        private val onPick: (String) -> Unit,
    ) : RecyclerView.Adapter<OptionHolder>() {

        override fun getItemCount(): Int = options.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            OptionHolder(ItemFilterOptionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: OptionHolder, position: Int) = bindOption(holder, options[position])

        private fun bindOption(holder: OptionHolder, option: Option) {
            val b = holder.binding
            val selected = option.key == selectedKey
            val fill = if (selected) {
                MaterialColors.getColor(b.root, com.google.android.material.R.attr.colorSecondaryContainer)
            } else {
                Color.TRANSPARENT
            }
            val textColor = MaterialColors.getColor(
                b.root,
                if (selected) {
                    com.google.android.material.R.attr.colorOnSecondaryContainer
                } else {
                    com.google.android.material.R.attr.colorOnSurface
                },
            )
            b.filterOptionRoot.background = roundedRippleBackground(b.root, OPTION_CORNER_DP, fill)
            b.filterOptionLabel.text = option.label
            b.filterOptionLabel.setTextColor(textColor)
            b.filterOptionCheck.isVisible = selected
            b.filterOptionRoot.setOnClickListener {
                b.filterOptionRoot.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED)
                onPick(option.key)
            }
            ViewCompat.setAccessibilityDelegate(b.filterOptionRoot, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = android.widget.RadioButton::class.java.name
                    info.isCheckable = true
                    info.isChecked = selected
                }
            })
        }

    }

    private class YearGridAdapter(
        private var years: List<Int>,
        private val selectedYear: Int?,
        private val onPick: (Int) -> Unit,
    ) : RecyclerView.Adapter<YearGridAdapter.YearHolder>() {

        override fun getItemCount(): Int = years.size

        @SuppressLint("NotifyDataSetChanged")
        fun submit(next: List<Int>) {
            years = next
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): YearHolder =
            YearHolder(ItemYearCellBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: YearHolder, position: Int) {
            val year = years[position]
            val b = holder.binding
            val selected = year == selectedYear
            val fill = if (selected) {
                MaterialColors.getColor(b.root, com.google.android.material.R.attr.colorSecondaryContainer)
            } else {
                Color.TRANSPARENT
            }
            val stroke = if (selected) {
                null
            } else {
                MaterialColors.getColor(b.root, com.google.android.material.R.attr.colorOutlineVariant)
            }
            val textColor = MaterialColors.getColor(
                b.root,
                if (selected) {
                    com.google.android.material.R.attr.colorOnSecondaryContainer
                } else {
                    com.google.android.material.R.attr.colorOnSurface
                },
            )
            b.yearCellRoot.background = roundedRippleBackground(b.root, YEAR_CORNER_DP, fill, stroke)
            b.yearCellCheck.isVisible = selected
            b.yearCellLabel.text = year.toString()
            b.yearCellLabel.setTextColor(textColor)
            b.yearCellRoot.contentDescription = year.toString()
            b.yearCellRoot.setOnClickListener {
                b.yearCellRoot.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED)
                onPick(year)
            }
            ViewCompat.setAccessibilityDelegate(b.yearCellRoot, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = android.widget.RadioButton::class.java.name
                    info.isCheckable = true
                    info.isChecked = selected
                }
            })
        }

        class YearHolder(val binding: ItemYearCellBinding) : RecyclerView.ViewHolder(binding.root)
    }

    private const val YEAR_COLUMNS = 4
    private const val OPTION_CORNER_DP = 12f
    private const val YEAR_CORNER_DP = 12f
}
