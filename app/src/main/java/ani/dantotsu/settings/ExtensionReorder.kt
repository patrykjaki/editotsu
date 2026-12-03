package ani.dantotsu.settings

import android.content.Context
import android.content.ContextWrapper
import android.view.HapticFeedbackConstants
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.others.OverscrollRefreshLayout

/**
 * Long-press reordering on an installed-extensions list that also has pull-to-refresh
 * and horizontal tab swiping. Disables [OverscrollRefreshLayout] and pager swiping while a
 * drag is active so dragging moves the row cleanly, drives [ExtensionCardDecoration]
 * corner detach/rejoin on lift/move/drop, and never enables swipe-to-uninstall.
 */
internal object ExtensionReorder {
    fun attach(callback: ItemTouchHelper.Callback, list: RecyclerView, swipe: OverscrollRefreshLayout) {
        var dragging = false
        val wrapped = object : ItemTouchHelper.Callback() {
            override fun getMovementFlags(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
            ): Int = callback.getMovementFlags(recyclerView, viewHolder)

            override fun isLongPressDragEnabled(): Boolean = true

            // No swipe-to-uninstall on installed extensions.
            override fun isItemViewSwipeEnabled(): Boolean = false

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder,
            ): Boolean {
                val moved = callback.onMove(recyclerView, viewHolder, target)
                if (moved) {
                    recyclerView.extensionCardDecoration()
                        ?.onDragMove(recyclerView, target.bindingAdapterPosition)
                }
                return moved
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
                callback.onSwiped(viewHolder, direction)
            }

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                when (actionState) {
                    ItemTouchHelper.ACTION_STATE_DRAG -> {
                        dragging = true
                        swipe.isEnabled = false
                        list.context.extensionsActivity()?.setReorderDragging(true)
                        viewHolder?.let { holder ->
                            holder.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            list.extensionCardDecoration()?.onDragStart(list, holder)
                        }
                    }
                    ItemTouchHelper.ACTION_STATE_IDLE -> {
                        swipe.isEnabled = true
                        if (dragging) {
                            dragging = false
                            list.context.extensionsActivity()?.setReorderDragging(false)
                        }
                    }
                }
                callback.onSelectedChanged(viewHolder, actionState)
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                swipe.isEnabled = true
                if (dragging) {
                    dragging = false
                    list.context.extensionsActivity()?.setReorderDragging(false)
                }
                recyclerView.extensionCardDecoration()?.onDragEnd(recyclerView, viewHolder)
                callback.clearView(recyclerView, viewHolder)
            }
        }
        ItemTouchHelper(wrapped).attachToRecyclerView(list)
    }

    private fun RecyclerView.extensionCardDecoration(): ExtensionCardDecoration? {
        for (i in 0 until itemDecorationCount) {
            val d = getItemDecorationAt(i)
            if (d is ExtensionCardDecoration) return d
        }
        return null
    }

    private fun Context.extensionsActivity(): ExtensionsActivity? {
        var c: Context? = this
        while (c is ContextWrapper) {
            if (c is ExtensionsActivity) return c
            c = c.baseContext
        }
        return null
    }
}
