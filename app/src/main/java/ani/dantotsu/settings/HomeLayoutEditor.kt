package ani.dantotsu.settings

import android.annotation.SuppressLint
import android.app.Activity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isInvisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.databinding.ItemChoiceGroupBinding
import ani.dantotsu.databinding.ItemHomeLayoutBinding
import ani.dantotsu.px
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.rows.SettingsCards
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** Which rows Home has and in what order: opened from the settings and from Home itself. */
object HomeLayoutEditor {

    /** Every change is stored at once; [onChanged] runs when the sheet closes, if there was one. */
    fun show(activity: Activity, onChanged: () -> Unit) {
        val shownBefore = visibility()
        val orderBefore = order()
        val adapter = Adapter(activity.resources.getStringArray(R.array.home_layouts))
        val list = RecyclerView(activity).apply {
            layoutManager = LinearLayoutManager(activity)
            this.adapter = adapter
            setPadding(0, 12f.px, 0, 0)
            clipToPadding = false
        }
        adapter.touch.attachToRecyclerView(list)
        ChoiceSheet.custom(
            activity, activity.getString(R.string.home_layout_show), note = null, list,
            onReset = {
                PrefManager.setVal(PrefName.HomeLayout, HomeLayoutDefaults.DEFAULT_VISIBILITY)
                PrefManager.setVal(PrefName.HomeLayoutOrder, HomeLayoutDefaults.DEFAULT_ORDER)
                adapter.reload()
            },
            onClose = {
                val shownChanged = visibility() != shownBefore
                // a row turned on has not been loaded yet
                if (shownChanged) Refresh.activity[1]?.value = true
                if (shownChanged || order() != orderBefore) onChanged()
            },
        )
    }

    private fun visibility() = HomeLayoutDefaults.normalizeVisibility(PrefManager.getVal(PrefName.HomeLayout))

    private fun order() = HomeLayoutDefaults.normalizeOrder(PrefManager.getVal(PrefName.HomeLayoutOrder))

    /**
     * The rows on Home as they are there, which can be moved, and under a header the hidden ones. A
     * row that is switched on goes to the end of Home.
     */
    private class Adapter(private val names: Array<String>) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        class Holder(val b: ItemHomeLayoutBinding) : RecyclerView.ViewHolder(b.root)
        class HeaderHolder(b: ItemChoiceGroupBinding) : RecyclerView.ViewHolder(b.root)

        private val visible = visibility().toMutableList()
        private val shown = mutableListOf<Int>()
        private val hidden = mutableListOf<Int>()
        private var items = emptyList<Int>()

        init {
            load()
            items = layout()
        }

        private fun load() {
            val (on, off) = HomeLayoutDefaults.shownAndHidden(order(), visible)
            shown.clear()
            shown += on
            hidden.clear()
            hidden += off
        }

        private fun layout() = listOf(HomeLayoutDefaults.FIXED_INDEX) + shown + (if (hidden.isEmpty()) emptyList() else listOf(HEADER) + hidden)

        private fun movable(position: Int) = position in 1..shown.size

        val touch = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun getDragDirs(list: RecyclerView, holder: RecyclerView.ViewHolder) =
                if (movable(holder.bindingAdapterPosition)) super.getDragDirs(list, holder) else 0

            override fun onMove(list: RecyclerView, holder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val from = holder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (!movable(from) || !movable(to)) return false
                shown.add(to - 1, shown.removeAt(from - 1))
                items = layout()
                notifyItemMoved(from, to)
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
                saveOrder()
                // the corners follow the new places
                list.post { notifyItemRangeChanged(0, items.size, REBIND) }
            }
        })

        private fun saveOrder() = PrefManager.setVal(PrefName.HomeLayoutOrder, shown + hidden)

        private fun set(row: Int, on: Boolean) {
            visible[row] = on
            PrefManager.setVal(PrefName.HomeLayout, visible.toList())
            if (row == HomeLayoutDefaults.FIXED_INDEX) return
            shown -= row
            hidden -= row
            if (on) shown += row else hidden.add(0, row)
            saveOrder()
            show()
        }

        fun reload() {
            visible.clear()
            visible += visibility()
            load()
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

        override fun getItemViewType(position: Int) = if (items[position] == HEADER) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            if (viewType == 0) return Holder(ItemHomeLayoutBinding.inflate(inflater, parent, false))
            return HeaderHolder(ItemChoiceGroupBinding.inflate(inflater, parent, false).apply { groupTitle.setText(R.string.home_rows_hidden) })
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            val b = (holder as? Holder)?.b ?: return
            val row = items[position]
            SettingsCards.apply(
                b.root, onSheet = true,
                first = position == 0 || items[position - 1] == HEADER,
                last = position == items.lastIndex || items[position + 1] == HEADER,
            )
            b.itemHomeLayoutTitle.text = names[row]
            b.itemHomeLayoutSwitch.contentDescription = names[row]
            b.itemHomeLayoutSwitch.setOnCheckedChangeListener(null)
            b.itemHomeLayoutSwitch.isChecked = visible[row]
            b.itemHomeLayoutSwitch.setOnCheckedChangeListener { _, on -> set(row, on) }
            b.root.setOnClickListener { b.itemHomeLayoutSwitch.toggle() }
            val movable = movable(position)
            b.itemHomeLayoutDragHandle.isInvisible = !movable && position != 0
            b.itemHomeLayoutDragHandle.setImageResource(if (position == 0) R.drawable.ic_pin else R.drawable.ic_round_drag_handle_24)
            b.itemHomeLayoutDragHandle.setOnTouchListener(if (!movable) null else View.OnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) touch.startDrag(holder)
                false
            })
        }
    }

    private const val HEADER = -1

    /** A payload: the row on the screen is bound again in place, without a cross-fade. */
    private val REBIND = Any()
}
