package ani.dantotsu.settings

import android.app.Activity
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.sections.RowList
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** Which rows Home has and in what order: opened from the settings and from Home itself. */
object HomeLayoutEditor {

    /** Every change is stored at once; [onChanged] runs when the sheet closes, if there was one. */
    fun show(activity: Activity, onChanged: () -> Unit) {
        val shownBefore = visibility()
        val orderBefore = order()
        val names = activity.resources.getStringArray(R.array.home_layouts)
        fun setVisible(change: (Int, Boolean) -> Boolean) =
            PrefManager.setVal(PrefName.HomeLayout, visibility().mapIndexed(change))
        val fixed = HomeLayoutDefaults.FIXED_INDEX
        RowOrderEditor(
            name = { names[it] },
            load = {
                val visible = visibility()
                RowList(order(), order().filterNot { visible[it] }, keepsPlace = false)
            },
            save = { rows ->
                setVisible { row, was -> if (row == fixed) was else row in rows.shown }
                PrefManager.setVal(PrefName.HomeLayoutOrder, rows.order)
            },
            pinned = RowOrderEditor.Pinned(
                fixed,
                isOn = { visibility()[fixed] },
                set = { on -> setVisible { row, was -> if (row == fixed) on else was } },
            ),
        ).show(
            activity, activity.getString(R.string.home_layout_show),
            onReset = {
                PrefManager.setVal(PrefName.HomeLayout, HomeLayoutDefaults.DEFAULT_VISIBILITY)
                PrefManager.setVal(PrefName.HomeLayoutOrder, HomeLayoutDefaults.DEFAULT_ORDER)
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
}
