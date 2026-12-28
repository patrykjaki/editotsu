package ani.dantotsu.settings.rows

import androidx.core.content.res.ResourcesCompat
import ani.dantotsu.bottomSheetDialog
import ani.dantotsu.others.addTile
import ani.dantotsu.others.tileGrid
import ani.dantotsu.others.VideoPanel
import ani.dantotsu.px
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.view.accessibility.AccessibilityEvent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDialog
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemChoiceGroupBinding
import ani.dantotsu.databinding.ItemChoiceOptionBinding
import ani.dantotsu.databinding.SheetChoiceBinding
import ani.dantotsu.util.findActivity
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors

/**
 * One option of a [ChoiceSheet]. [detail] is a short second line that says what the option
 * does or costs; leave it null when it would only repeat the label. Options with the same
 * [group] are listed under one header (in list order); [groupDetail] is read from the first
 * option of the group.
 */
class ChoiceOption(
    val label: CharSequence,
    val detail: CharSequence? = null,
    val enabled: Boolean = true,
    val group: CharSequence? = null,
    val groupDetail: CharSequence? = null,
    val icon: Drawable? = null,
    val tintIcon: Boolean = false,
)

/**
 * The app's one pattern for "pick one" and "pick several": a bottom sheet with the options as
 * a grouped card. Single choice applies on tap and closes; multi choice applies every toggle,
 * or only on the confirm button when one is given.
 *
 * Not a fragment: like the dialogs it replaces it closes on rotation, so callers keep plain
 * lambdas.
 */
object ChoiceSheet {

    fun single(
        context: Context,
        title: CharSequence,
        options: List<ChoiceOption>,
        selected: Int,
        note: CharSequence? = null,
        /** Closed with the choice unchanged. */
        onCancel: (() -> Unit)? = null,
        /** In landscape, open at the right edge without dimming: for a choice made while watching. */
        overVideo: Boolean = false,
        /** Every tap applies and the sheet stays, to compare options; [onCancel] then runs on close. */
        stayOpen: Boolean = false,
        onPick: (Int) -> Unit,
    ): AppCompatDialog? {
        val state = BooleanArray(options.size) { it == selected }
        var current = selected
        return show(
            context, title, options, state, multi = false, note = note, onCancel = onCancel, overVideo = overVideo,
        ) { sheet, index ->
            if (stayOpen) {
                if (index != current) onPick(index)
                current = index
                return@show
            }
            sheet.confirmed = true
            if (index != selected) onPick(index) else onCancel?.invoke()
            if (context.isLeaving()) {
                // onPick closed the screen (e.g. search switching type): its windows go with
                // it, so close now instead of a moment later.
                sheet.dismissIfAttached()
            } else {
                // Let the new fill show before the sheet goes.
                sheet.list.postDelayed({ sheet.dismissIfAttached() }, PICK_DISMISS_MS)
            }
        }?.dialog
    }

    /**
     * [checked] is updated in place. Without [confirm], [onChange] runs on every toggle; with
     * it, nothing is applied until the button is pressed (the sheet then closes).
     */
    fun multi(
        context: Context,
        title: CharSequence,
        options: List<ChoiceOption>,
        checked: BooleanArray,
        note: CharSequence? = null,
        confirm: Confirm? = null,
        onReset: (() -> Unit)? = null,
        /** Closed without a pick (single) or without the confirm / reset button (multi). */
        onCancel: (() -> Unit)? = null,
        onChange: (BooleanArray) -> Unit = {},
    ) {
        val sheet = show(
            context, title, options, checked, multi = true, note = note, onCancel = onCancel,
            hasActions = confirm != null || onReset != null,
        ) { _, _ ->
            if (confirm == null) onChange(checked)
        } ?: return
        val b = sheet.binding
        if (confirm != null || onReset != null) {
            b.choiceActions.isVisible = true
            b.choiceConfirm.isVisible = confirm != null
            confirm?.let { c ->
                b.choiceConfirm.setText(c.label)
                b.choiceConfirm.setIconResource(c.icon)
                b.choiceConfirm.setOnClickListener {
                    sheet.confirmed = true
                    c.onConfirm(checked)
                    sheet.dialog.dismiss()
                }
            }
            b.choiceReset.isVisible = onReset != null
            onReset?.let { reset ->
                b.choiceReset.setOnClickListener {
                    sheet.confirmed = true
                    reset()
                    sheet.dialog.dismiss()
                }
            }
        }
    }

    /** A picture in [tiles]: the chosen one has a ring around [card] and its [label] in colour. [mark] changes more. */
    class Tile(val view: View, private val card: MaterialCardView, private val label: TextView, private val mark: (Boolean) -> Unit = {}) {
        private val plain = label.textColors

        fun show(on: Boolean) {
            view.isSelected = on
            card.strokeWidth = if (on) 3f.px else 0
            if (on) label.setTextColor(MaterialColors.getColor(label, androidx.appcompat.R.attr.colorPrimary))
            else label.setTextColor(plain)
            mark(on)
        }
    }

    /** Pick one of [count] pictures; a tap applies and closes. */
    fun tiles(
        context: Context,
        title: CharSequence,
        count: Int,
        columns: Int,
        selected: Int,
        tile: (grid: ViewGroup, index: Int) -> Tile,
        onPick: (Int) -> Unit,
    ) {
        val grid = tileGrid(context, columns)
        val tiles = List(count) { tile(grid, it) }
        var picked = false
        var close = {}
        tiles.forEachIndexed { index, tile ->
            tile.show(index == selected)
            tile.view.setOnClickListener {
                if (picked) return@setOnClickListener
                picked = true
                tiles.forEachIndexed { other, it -> it.show(other == index) }
                if (index != selected) onPick(index)
                close()
            }
            grid.addTile(tile.view)
        }
        val sheet = customSheet(context, title, note = null, grid, onReset = null, onClose = {}) ?: return
        close = { grid.postDelayed({ sheet.dismissIfAttached() }, PICK_DISMISS_MS) }
    }

    /** The same sheet around something that isn't a list; it applies its changes itself. */
    fun custom(
        context: Context,
        title: CharSequence,
        note: CharSequence?,
        content: View,
        onReset: (() -> Unit)?,
        onClose: () -> Unit,
    ): AppCompatDialog? = customSheet(context, title, note, content, onReset, onClose)?.dialog

    private fun customSheet(
        context: Context,
        title: CharSequence,
        note: CharSequence?,
        content: View,
        onReset: (() -> Unit)?,
        onClose: () -> Unit,
    ): Sheet? {
        val sheet = show(
            context, title, emptyList(), BooleanArray(0), multi = true, note = note, onCancel = onClose, hasActions = true,
        ) { _, _ -> } ?: return null
        val b = sheet.binding
        // the weight lets long content give way to the buttons under it
        b.root.addView(
            content, b.root.indexOfChild(b.choiceList),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1f),
        )
        (sheet.dialog as? BottomSheetDialog)?.behavior?.run {
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        b.choiceNoteIcon.isVisible = false
        b.choiceList.isVisible = false
        b.choiceActions.isVisible = onReset != null
        b.choiceConfirm.isVisible = false
        b.choiceReset.isVisible = onReset != null
        onReset?.let { reset -> b.choiceReset.setOnClickListener { reset() } }
        return sheet
    }

    /** The button of a multi choice that applies the selection (Import, Back up, OK). */
    class Confirm(@StringRes val label: Int, @DrawableRes val icon: Int = R.drawable.ic_check, val onConfirm: (BooleanArray) -> Unit)

    private const val PICK_DISMISS_MS = 150L
    private const val SIDE_WIDTH_DP = 320

    private class Sheet(val dialog: AppCompatDialog, val binding: SheetChoiceBinding) {
        val list: RecyclerView get() = binding.choiceList
        var confirmed = false

        /** A dismiss after the owning screen is gone throws "not attached to window manager". */
        fun dismissIfAttached() {
            if (dialog.isShowing && dialog.window?.decorView?.isAttachedToWindow == true) {
                dialog.dismiss()
            }
        }
    }

    private fun Context.isLeaving(): Boolean = findActivity<Activity>()?.let { it.isFinishing || it.isDestroyed } ?: false

    private fun show(
        context: Context,
        title: CharSequence,
        options: List<ChoiceOption>,
        state: BooleanArray,
        multi: Boolean,
        note: CharSequence?,
        onCancel: (() -> Unit)?,
        hasActions: Boolean = false,
        overVideo: Boolean = false,
        onToggle: (Sheet, Int) -> Unit,
    ): Sheet? {
        if (context is Activity && (context.isFinishing || context.isDestroyed)) return null
        val landscape = context.resources.configuration.orientation ==
            android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val aside = overVideo && landscape
        val dialog = if (aside) VideoPanel.create(context) else bottomSheetDialog(context)
        val b = SheetChoiceBinding.inflate(LayoutInflater.from(context))
        val sheet = Sheet(dialog, b)
        b.choiceTitle.text = title
        b.choiceNote.isVisible = !note.isNullOrBlank()
        b.choiceNoteIcon.isVisible = !note.isNullOrBlank()
        b.choiceNoteText.text = note

        val items = buildItems(options)
        val adapter = Adapter(items, state, multi) { index ->
            onToggle(sheet, index)
        }
        b.choiceList.layoutManager = LinearLayoutManager(context)
        b.choiceList.adapter = adapter
        b.choiceList.itemAnimator = null

        dialog.setContentView(b.root)
        // Keep the last option and the buttons above the gesture bar. Without buttons the list
        // itself runs to the bottom edge, so a long one is not cut off above an empty strip.
        val padded = if (hasActions) b.root else b.choiceList
        val basePadding = b.root.paddingBottom
        if (!hasActions) b.root.updatePadding(bottom = 0)
        padded.updatePadding(bottom = basePadding + if (landscape) 0 else ani.dantotsu.navBarHeight)
        ViewCompat.setOnApplyWindowInsetsListener(b.root) { _, insets ->
            if (aside) {
                val edge = insets.getInsets(
                    WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.navigationBars()
                )
                b.root.updatePadding(right = edge.right)
                padded.updatePadding(bottom = basePadding + edge.bottom)
                return@setOnApplyWindowInsetsListener insets
            }
            val sysBottom = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val nav = if (landscape) sysBottom else maxOf(sysBottom, ani.dantotsu.navBarHeight)
            padded.updatePadding(bottom = basePadding + nav)
            // The sheet itself also pads for the navigation bar, which would count it twice.
            (b.root.parent as? View)?.updatePadding(bottom = 0)
            insets
        }
        // TalkBack announces the window title when the sheet opens.
        dialog.setTitle(title)
        dialog.setOnDismissListener { if (!sheet.confirmed) onCancel?.invoke() }

        val metrics = context.resources.displayMetrics
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            if (landscape) {
                maxWidth = (420 * metrics.density).toInt()
                maxHeight = (metrics.heightPixels * 0.88f).toInt()
                skipCollapsed = true
                this.state = BottomSheetBehavior.STATE_EXPANDED
            } else {
                // Short/medium lists open whole with bottom padding visible; long ones drag up to full height.
                peekHeight = (metrics.heightPixels * 0.72f).toInt()
                skipCollapsed = false
                this.state = BottomSheetBehavior.STATE_COLLAPSED
            }
        }
        // Put the current choice in view (long lists: languages, time zones).
        val first = state.indexOfFirst { it }
        if (first > 0) {
            val position = items.indexOfFirst { it is Item.Option && it.index == first }
            (b.choiceList.layoutManager as LinearLayoutManager)
                .scrollToPositionWithOffset(position, (metrics.heightPixels * 0.15f).toInt())
        }
        b.choiceHandle.isVisible = !aside
        dialog.show()
        if (aside) VideoPanel.fit(dialog, b.root, SIDE_WIDTH_DP)
        // The default sheet surface is a tinted container; use the theme's surface so OLED and
        // custom themes match the screen behind it.
        dialog.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.backgroundTintList =
            android.content.res.ColorStateList.valueOf(
                MaterialColors.getColor(b.root, com.google.android.material.R.attr.colorSurfaceContainerLow)
            )
        ViewCompat.requestApplyInsets(b.root)
        return sheet
    }

    private sealed interface Item {
        class Group(val title: CharSequence, val detail: CharSequence?) : Item
        class Option(val index: Int, val option: ChoiceOption) : Item
    }

    private fun buildItems(options: List<ChoiceOption>): List<Item> {
        val out = ArrayList<Item>(options.size + 2)
        var group: CharSequence? = null
        options.forEachIndexed { i, option ->
            if (option.group != null && option.group != group) {
                out += Item.Group(option.group, option.groupDetail)
            }
            group = option.group
            out += Item.Option(i, option)
        }
        return out
    }

    private class Holder(view: View) : RecyclerView.ViewHolder(view)

    private class Adapter(
        val items: List<Item>,
        val state: BooleanArray,
        val multi: Boolean,
        val onToggle: (Int) -> Unit,
    ) : RecyclerView.Adapter<Holder>() {

        private val useIcons = !multi && items.any { it is Item.Option && it.option.icon != null }

        override fun getItemCount() = items.size

        override fun getItemViewType(position: Int) = if (items[position] is Item.Group) 0 else 1

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val inflater = LayoutInflater.from(parent.context)
            return Holder(
                if (viewType == 0) ItemChoiceGroupBinding.inflate(inflater, parent, false).root
                else ItemChoiceOptionBinding.inflate(inflater, parent, false).root
            )
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            when (val item = items[position]) {
                is Item.Group -> {
                    val g = ItemChoiceGroupBinding.bind(holder.itemView)
                    g.groupTitle.text = item.title
                    g.groupDetail.text = item.detail
                    g.groupDetail.isVisible = !item.detail.isNullOrBlank()
                }
                is Item.Option -> bindOption(ItemChoiceOptionBinding.bind(holder.itemView), item, position)
            }
        }

        private fun bindOption(o: ItemChoiceOptionBinding, item: Item.Option, position: Int) {
            val option = item.option
            val on = state[item.index]
            val view = o.root
            o.optionLabel.text = option.label
            o.optionDetail.text = option.detail
            o.optionDetail.isVisible = !option.detail.isNullOrBlank()
            o.optionCheck.isVisible = multi
            o.optionIconCard.isVisible = useIcons
            o.optionCheck.isChecked = on

            // The chosen option takes the secondary container, bold text and round corners all
            // around, so it doesn't depend on the colour. The others follow their neighbours.
            // Two rows stay one card: a full pill on top of a half square one looks like a mistake.
            val picked = on && !multi
            val round = picked && items.size > 2
            val selectedFill = if (on && !multi) {
                MaterialColors.getColor(view, com.google.android.material.R.attr.colorSecondaryContainer)
            } else null
            // onSecondaryContainer is dimmer than onSurface in the dark themes: the chosen row looked disabled.
            o.optionLabel.setTextColor(MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurface))
            o.optionLabel.typeface = ResourcesCompat.getFont(
                view.context, if (picked) R.font.poppins_bold else R.font.poppins_semi_bold
            )
            if (useIcons) {
                val d = view.resources.displayMetrics.density
                val tileBg = if (option.icon != null && !option.tintIcon) {
                    Color.TRANSPARENT
                } else {
                    MaterialColors.getColor(
                        view,
                        if (on) com.google.android.material.R.attr.colorSurfaceContainerLowest
                        else com.google.android.material.R.attr.colorSurface,
                    )
                }
                o.optionIconCard.setCardBackgroundColor(tileBg)
                if (option.icon != null && !option.tintIcon) {
                    o.optionIcon.setPadding(0, 0, 0, 0)
                    o.optionIcon.scaleX = 1.12f
                    o.optionIcon.scaleY = 1.12f
                    o.optionIcon.imageTintList = null
                    o.optionIcon.setImageDrawable(option.icon)
                } else {
                    val pad = (7f * d).toInt()
                    o.optionIcon.setPadding(pad, pad, pad, pad)
                    o.optionIcon.scaleX = 1f
                    o.optionIcon.scaleY = 1f
                    val iconTint = if (on) {
                        MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSecondaryContainer)
                    } else {
                        MaterialColors.getColor(view, com.google.android.material.R.attr.colorOnSurfaceVariant)
                    }
                    o.optionIcon.imageTintList = ColorStateList.valueOf(iconTint)
                    if (option.icon != null) o.optionIcon.setImageDrawable(option.icon)
                    else o.optionIcon.setImageResource(R.drawable.ic_round_source_24)
                }
            }
            val first = items.getOrNull(position - 1) !is Item.Option
            SettingsCards.apply(
                view,
                first = first || round,
                last = round || items.getOrNull(position + 1) !is Item.Option,
                topMarginDp = if (first) 0 else SettingsCards.GAP_DP,
                fillColor = selectedFill,
                onSheet = true,
            )

            view.isEnabled = option.enabled
            val alpha = if (option.enabled) 1f else DISABLED_ALPHA
            o.optionLabel.alpha = alpha
            o.optionDetail.alpha = alpha
            o.optionCheck.alpha = alpha
            o.optionIconCard.alpha = alpha
            view.setOnClickListener {
                if (!option.enabled) return@setOnClickListener
                if (multi) {
                    state[item.index] = !state[item.index]
                    notifyItemChanged(position)
                } else {
                    val old = state.indexOfFirst { it }
                    state.fill(false)
                    state[item.index] = true
                    if (old >= 0) items.indexOfFirst { it is Item.Option && it.index == old }
                        .takeIf { it >= 0 }?.let(::notifyItemChanged)
                    notifyItemChanged(position)
                }
                view.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_CLICKED)
                onToggle(item.index)
            }
            ViewCompat.setAccessibilityDelegate(view, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = if (multi) android.widget.CheckBox::class.java.name
                    else android.widget.RadioButton::class.java.name
                    info.isCheckable = true
                    info.isChecked = state[item.index]
                    info.isEnabled = option.enabled
                }
            })
        }
    }

    private const val DISABLED_ALPHA = 0.38f
}
