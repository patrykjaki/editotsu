package ani.dantotsu.settings

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.customAlertDialog
import com.google.android.material.materialswitch.MaterialSwitch

/** Which rows Home has and in what order: opened from the settings and by holding a row's title. */
object HomeLayoutEditor {

    /** [onSaved] runs after the choice is stored; a row turned on is loaded by Home itself. */
    fun show(activity: AppCompatActivity, onSaved: () -> Unit) = with(activity) {
        val views = resources.getStringArray(R.array.home_layouts)
        val fixedIndex = HomeLayoutDefaults.FIXED_INDEX
        val currentVisibility = HomeLayoutDefaults.normalizeVisibility(
            PrefManager.getVal(PrefName.HomeLayout)
        ).toMutableList()
        val currentOrder = HomeLayoutDefaults.normalizeOrder(
            PrefManager.getVal(PrefName.HomeLayoutOrder)
        )

        if (currentVisibility.size < views.size) {
            repeat(views.size - currentVisibility.size) { currentVisibility.add(true) }
        } else if (currentVisibility.size > views.size) {
            currentVisibility.subList(views.size, currentVisibility.size).clear()
        }

        val displayList = mutableListOf(fixedIndex)
        displayList.addAll(currentOrder.filter { it != fixedIndex && it in views.indices })

        val recyclerView = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@with)
            setPadding(0, 32, 0, 0)
            clipToPadding = false
        }
        val adapter = HomeLayoutAdapter(displayList, views, currentVisibility)
        recyclerView.adapter = adapter

        ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0) {
            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder
            ): Boolean {
                val fromPos = viewHolder.bindingAdapterPosition
                val toPos = target.bindingAdapterPosition
                if (fromPos == 0 || toPos == 0) return false
                val item = displayList.removeAt(fromPos)
                displayList.add(toPos, item)
                adapter.notifyItemMoved(fromPos, toPos)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {}

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                viewHolder.itemView.elevation = 0f
            }

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG) viewHolder?.itemView?.elevation = 8f
            }
        }).attachToRecyclerView(recyclerView)

        customAlertDialog().apply {
            setTitle(getString(R.string.home_layout_show))
            setCustomView(recyclerView)
            setPosButton(R.string.ok) {
                val changed = currentVisibility != PrefManager.getVal<List<Boolean>>(PrefName.HomeLayout)
                PrefManager.setVal(PrefName.HomeLayout, currentVisibility)
                PrefManager.setVal(PrefName.HomeLayoutOrder, displayList.drop(1))
                // a row turned on has not been loaded yet
                if (changed) ani.dantotsu.Refresh.activity[1]?.value = true
                onSaved()
            }
            setNegButton(R.string.cancel, null)
            show()
        }
    }

    private class HomeLayoutAdapter(
        private val displayList: MutableList<Int>,
        private val views: Array<String>,
        private val currentVisibility: MutableList<Boolean>
    ) : RecyclerView.Adapter<HomeLayoutAdapter.ViewHolder>() {

        class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
            val dragHandle: ImageView = view.findViewById(R.id.itemHomeLayoutDragHandle)
            val title: TextView = view.findViewById(R.id.itemHomeLayoutTitle)
            val switch: MaterialSwitch = view.findViewById(R.id.itemHomeLayoutSwitch)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
            LayoutInflater.from(parent.context).inflate(R.layout.item_home_layout, parent, false)
        )

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val originalIndex = displayList[position]
            holder.title.text = views[originalIndex]
            holder.switch.setOnCheckedChangeListener(null)
            holder.switch.isChecked = currentVisibility[originalIndex]
            holder.switch.setOnCheckedChangeListener { _, isChecked -> currentVisibility[originalIndex] = isChecked }
            holder.dragHandle.visibility = if (position == 0) View.INVISIBLE else View.VISIBLE
        }

        override fun getItemCount(): Int = displayList.size
    }
}
