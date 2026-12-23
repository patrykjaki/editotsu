package ani.dantotsu.settings

import android.annotation.SuppressLint
import android.app.Activity
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.Refresh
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
        val rowsBefore = rows()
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
                if (shownChanged || rows() != rowsBefore) onChanged()
            },
        )
    }

    private fun visibility() = HomeLayoutDefaults.normalizeVisibility(PrefManager.getVal(PrefName.HomeLayout))

    /** The fixed row first, then the ones that can be moved. */
    private fun rows() = listOf(HomeLayoutDefaults.FIXED_INDEX) +
        HomeLayoutDefaults.normalizeOrder(PrefManager.getVal(PrefName.HomeLayoutOrder))

    private class Adapter(private val names: Array<String>) : RecyclerView.Adapter<Adapter.Holder>() {

        class Holder(val b: ItemHomeLayoutBinding) : RecyclerView.ViewHolder(b.root)

        private val rows = rows().toMutableList()
        private val shown = visibility().toMutableList()

        val touch = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun getDragDirs(list: RecyclerView, holder: RecyclerView.ViewHolder) =
                if (holder.bindingAdapterPosition == 0) 0 else super.getDragDirs(list, holder)

            override fun onMove(list: RecyclerView, holder: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder): Boolean {
                val from = holder.bindingAdapterPosition
                val to = target.bindingAdapterPosition
                if (from < 1 || to < 1) return false
                rows.add(to, rows.removeAt(from))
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
                PrefManager.setVal(PrefName.HomeLayoutOrder, rows.drop(1))
                // the corners follow the new places
                list.post { notifyItemRangeChanged(0, rows.size) }
            }
        })

        @SuppressLint("NotifyDataSetChanged")
        fun reload() {
            rows.clear()
            rows += rows()
            shown.clear()
            shown += visibility()
            notifyDataSetChanged()
        }

        override fun getItemCount() = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(ItemHomeLayoutBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        @SuppressLint("ClickableViewAccessibility")
        override fun onBindViewHolder(holder: Holder, position: Int) = with(holder.b) {
            val row = rows[position]
            SettingsCards.apply(root, first = position == 0, last = position == rows.lastIndex, onSheet = true)
            itemHomeLayoutTitle.text = names[row]
            itemHomeLayoutSwitch.contentDescription = names[row]
            itemHomeLayoutSwitch.setOnCheckedChangeListener(null)
            itemHomeLayoutSwitch.isChecked = shown[row]
            itemHomeLayoutSwitch.setOnCheckedChangeListener { _, on ->
                shown[row] = on
                PrefManager.setVal(PrefName.HomeLayout, shown.toList())
            }
            root.setOnClickListener { itemHomeLayoutSwitch.toggle() }
            val fixed = position == 0
            itemHomeLayoutDragHandle.setImageResource(if (fixed) R.drawable.ic_pin else R.drawable.ic_round_drag_handle_24)
            itemHomeLayoutDragHandle.setOnTouchListener(if (fixed) null else View.OnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) touch.startDrag(holder)
                false
            })
        }
    }
}
