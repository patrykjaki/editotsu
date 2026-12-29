package ani.dantotsu.settings

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDialog
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemChoiceGroupBinding
import ani.dantotsu.databinding.ItemEditButtonBinding
import ani.dantotsu.databinding.ItemHomeLayoutBinding
import ani.dantotsu.px
import ani.dantotsu.sections.RowList
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.rows.SettingsCards

/**
 * The sheet to move and hide the rows of a page: the rows of Home, the sections of a title's page.
 * Shown ones are on top as they are on the page, the hidden ones under a header.
 */
class RowOrderEditor(
    private val name: (Int) -> String,
    /** The rows as they are saved; read again after a reset. */
    private val load: () -> RowList<Int>,
    /** Every change is stored at once. */
    private val save: (RowList<Int>) -> Unit,
    private val pinned: Pinned? = null,
    private val canHide: (Int) -> Boolean = { true },
    /** Rows that can be removed, which takes the place of hiding them. */
    private val canRemove: (Int) -> Boolean = { false },
    private val onRemove: (row: Int, reload: () -> Unit) -> Unit = { _, _ -> },
    /** The button at the end of the list that makes a new row. */
    private val add: Add? = null,
) {
    class Add(@param:StringRes val label: Int, val onClick: (reload: () -> Unit) -> Unit)

    /** A row that is always first and can only be switched on and off. */
    class Pinned(val row: Int, val isOn: () -> Boolean, val set: (Boolean) -> Unit)

    fun show(activity: Activity, title: String, onReset: () -> Unit, onClose: () -> Unit): AppCompatDialog? {
        val adapter = Adapter()
        val list = RecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity)
            this.adapter = adapter
            setPadding(0, 12f.px, 0, 0)
            clipToPadding = false
        }
        adapter.touch.attachToRecyclerView(list)
        return ChoiceSheet.custom(
            activity, title, note = null, list,
            onReset = {
                onReset()
                adapter.reload()
            },
            onClose = onClose,
        )
    }

    private class Holder(val b: ItemHomeLayoutBinding) : RecyclerView.ViewHolder(b.root)
    private class HeaderHolder(b: ItemChoiceGroupBinding) : RecyclerView.ViewHolder(b.root)
    private class AddHolder(b: ItemEditButtonBinding) : RecyclerView.ViewHolder(b.root)

    private inner class Adapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        private var rows = load()
        private var items = layout()
        private val above = if (pinned == null) 0 else 1

        private fun layout() = listOfNotNull(pinned?.row) + rows.shown +
            rows.hidden.let { if (it.isEmpty()) emptyList() else listOf(HEADER) + it } + listOfNotNull(ADD.takeIf { add != null })

        private fun movable(position: Int) = position - above in rows.shown.indices

        val touch = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun getDragDirs(list: RecyclerView, holder: RecyclerView.ViewHolder) =
                if (movable(holder.bindingAdapterPosition)) super.getDragDirs(list, holder) else 0

            override fun onMove(list: RecyclerView, holder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val from = holder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (!movable(from) || !movable(to)) return false
                if (!move(from, to)) return false
                holder.itemView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                return true
            }

            override fun onSwiped(holder: RecyclerView.ViewHolder, direction: Int) = Unit

            override fun onSelectedChanged(holder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(holder, actionState)
                if (actionState != ItemTouchHelper.ACTION_STATE_DRAG || holder == null) return
                holder.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                // a card of its own while it is lifted
                SettingsCards.detach(holder.itemView, first = false, last = false, topF = 1f, bottomF = 1f)
            }

            override fun clearView(list: RecyclerView, holder: RecyclerView.ViewHolder) {
                super.clearView(list, holder)
                save(rows)
                // the corners follow the new places
                list.post { notifyItemRangeChanged(0, items.size, REBIND) }
            }
        })

        private fun move(from: Int, to: Int): Boolean {
            if (!rows.move(from - above, to - above)) return false
            items = layout()
            notifyItemMoved(from, to)
            return true
        }

        private fun set(row: Int, on: Boolean) {
            if (pinned != null && row == pinned.row) return pinned.set(on)
            rows.set(row, on)
            save(rows)
            show()
        }

        private fun isOn(row: Int) = if (pinned != null && row == pinned.row) pinned.isOn() else row in rows.shown

        fun reload() {
            rows = load()
            show()
        }

        private fun show() {
            val old = items
            val new = layout()
            items = new
            DiffUtil.calculateDiff(object : DiffUtil.Callback() {
                override fun getOldListSize() = old.size
                override fun getNewListSize() = new.size
                override fun areItemsTheSame(from: Int, to: Int) = old[from] == new[to]
                override fun areContentsTheSame(from: Int, to: Int) = true
            }).dispatchUpdatesTo(this)
            notifyItemRangeChanged(0, new.size, REBIND)
        }

        override fun getItemCount() = items.size

        override fun getItemViewType(position: Int) = when (items[position]) {
            HEADER -> 1
            ADD -> 2
            else -> 0
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            if (viewType == 0) return Holder(ItemHomeLayoutBinding.inflate(inflater, parent, false))
            if (viewType == 2) return AddHolder(ItemEditButtonBinding.inflate(inflater, parent, false).apply {
                root.layoutParams.width = ViewGroup.LayoutParams.MATCH_PARENT
                root.setText(add!!.label)
                root.setIconResource(R.drawable.ic_add)
                root.setOnClickListener { add.onClick(::reload) }
            })
            return HeaderHolder(ItemChoiceGroupBinding.inflate(inflater, parent, false).apply { groupTitle.setText(R.string.home_rows_hidden) })
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val b = (holder as? Holder)?.b ?: return
            val row = items[position]
            SettingsCards.apply(
                b.root, onSheet = true,
                first = position == 0 || items[position - 1] == HEADER,
                last = position == items.lastIndex || items[position + 1] < 0,
            )
            b.itemHomeLayoutTitle.text = name(row)
            b.itemHomeLayoutSwitch.contentDescription = name(row)
            b.itemHomeLayoutSwitch.setOnCheckedChangeListener(null)
            b.itemHomeLayoutSwitch.isChecked = isOn(row)
            b.itemHomeLayoutSwitch.setOnCheckedChangeListener { _, on -> set(row, on) }
            b.itemHomeLayoutSwitch.visibility = when {
                canRemove(row) -> View.GONE
                canHide(row) -> View.VISIBLE
                else -> View.INVISIBLE
            }
            b.itemHomeLayoutRemove.isVisible = canRemove(row)
            b.itemHomeLayoutRemove.contentDescription = "${b.root.context.getString(R.string.remove)}, ${name(row)}"
            b.itemHomeLayoutRemove.setOnClickListener { onRemove(row, ::reload) }
            b.root.setOnClickListener { if (canHide(row)) b.itemHomeLayoutSwitch.toggle() }
            b.root.isClickable = canHide(row)
            // the row is read by its switch, or by its title when it has none
            b.itemHomeLayoutTitle.importantForAccessibility =
                if (canHide(row)) View.IMPORTANT_FOR_ACCESSIBILITY_NO else View.IMPORTANT_FOR_ACCESSIBILITY_YES
            listOf(b.itemHomeLayoutSwitch, b.itemHomeLayoutTitle).forEach { ViewCompat.setAccessibilityDelegate(it, moves(holder)) }
            val movable = movable(position)
            val isPinned = row == pinned?.row
            b.itemHomeLayoutDragHandle.isInvisible = !movable && !isPinned
            b.itemHomeLayoutDragHandle.setImageResource(if (isPinned) R.drawable.ic_pin else R.drawable.ic_round_drag_handle_24)
            b.itemHomeLayoutDragHandle.setOnTouchListener(if (!movable) null else View.OnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) touch.startDrag(holder)
                false
            })
        }

        /** Dragging needs eyes and a steady finger; a screen reader gets the same as actions. */
        private fun moves(holder: RecyclerView.ViewHolder) = object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                val at = holder.bindingAdapterPosition
                if (!movable(at)) return
                fun add(id: Int, label: Int) =
                    info.addAction(AccessibilityNodeInfoCompat.AccessibilityActionCompat(id, host.context.getString(label)))
                if (movable(at - 1)) add(R.id.row_move_up, R.string.row_move_up)
                if (movable(at + 1)) add(R.id.row_move_down, R.string.row_move_down)
            }

            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                val at = holder.bindingAdapterPosition
                val to = when (action) {
                    R.id.row_move_up -> at - 1
                    R.id.row_move_down -> at + 1
                    else -> return super.performAccessibilityAction(host, action, args)
                }
                if (!movable(at) || !movable(to) || !move(at, to)) return false
                save(rows)
                notifyItemRangeChanged(0, items.size, REBIND)
                return true
            }
        }
    }

    private companion object {
        const val HEADER = -1
        const val ADD = -2

        /** A payload: the row on the screen is bound again in place, without a cross-fade. */
        val REBIND = Any()
    }
}
