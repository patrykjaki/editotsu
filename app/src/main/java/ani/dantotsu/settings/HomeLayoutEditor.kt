package ani.dantotsu.settings

import android.app.Activity
import android.content.Intent
import androidx.appcompat.app.AppCompatDialog
import androidx.appcompat.content.res.AppCompatResources
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.home.OwnRowPrefs
import ani.dantotsu.media.SearchActivity
import ani.dantotsu.sections.OwnRow
import ani.dantotsu.sections.OwnRows
import ani.dantotsu.sections.RowList
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog

/** Which rows Home has and in what order: opened from the settings and from Home itself. */
object HomeLayoutEditor {

    /** Every change is stored at once; [onChanged] runs when the sheet closes, if there was one. */
    fun show(activity: Activity, onChanged: () -> Unit) {
        val shownBefore = visibility()
        val orderBefore = OwnRowPrefs.order()
        val names = activity.resources.getStringArray(R.array.home_layouts)
        fun nameOf(row: Int) = names.getOrNull(row) ?: OwnRowPrefs.rows.firstOrNull { it.id == row }?.name.orEmpty()
        fun setVisible(change: (Int, Boolean) -> Boolean) =
            PrefManager.setVal(PrefName.HomeLayout, visibility().mapIndexed(change))
        val fixed = HomeLayoutDefaults.FIXED_INDEX
        // rows of your own need AniList
        val canAdd = Anilist.userid != null && !PrefManager.getVal<Boolean>(PrefName.RescueMode)
        var sheet: AppCompatDialog? = null
        sheet = RowOrderEditor(
            name = ::nameOf,
            load = {
                val visible = visibility()
                val order = OwnRowPrefs.order()
                RowList(order, order.filterNot { OwnRows.isOwn(it) || visible[it] }, keepsPlace = false)
            },
            save = { rows ->
                setVisible { row, was -> if (row == fixed) was else row in rows.shown }
                OwnRowPrefs.saveOrder(rows.order)
            },
            pinned = RowOrderEditor.Pinned(
                fixed,
                isOn = { visibility()[fixed] },
                set = { on -> setVisible { row, was -> if (row == fixed) on else was } },
            ),
            canHide = { !OwnRows.isOwn(it) },
            canRemove = OwnRows::isOwn,
            onRemove = { row, reload ->
                activity.customAlertDialog().apply {
                    setTitle(activity.getString(R.string.look_delete, nameOf(row)))
                    setPosButton(R.string.delete) {
                        OwnRowPrefs.remove(row)
                        reload()
                    }
                    setNegButton(R.string.cancel)
                }.show()
            },
            add = if (canAdd) RowOrderEditor.Add(R.string.home_row_add) { reload ->
                addRow(activity, reload, onSearch = { sheet?.dismiss() })
            } else null,
        ).show(
            activity, activity.getString(R.string.home_layout_show),
            onReset = {
                PrefManager.setVal(PrefName.HomeLayout, HomeLayoutDefaults.DEFAULT_VISIBILITY)
                // the ones you made stay, under the others
                OwnRowPrefs.saveOrder(HomeLayoutDefaults.DEFAULT_ORDER + OwnRowPrefs.order().filter(OwnRows::isOwn))
            },
            onClose = {
                val shownChanged = visibility() != shownBefore
                // a row turned on has not been loaded yet
                if (shownChanged) Refresh.activity[1]?.value = true
                if (shownChanged || OwnRowPrefs.order() != orderBefore) onChanged()
            },
        )
    }

    /** A row is made from a custom list right here, or from filters, which are set in Search. */
    private fun addRow(activity: Activity, onAdded: () -> Unit, onSearch: () -> Unit) {
        if (OwnRowPrefs.rows.size >= OwnRows.MAX) {
            toast(activity.getString(R.string.home_rows_full, OwnRows.MAX))
            return
        }
        val lists = Anilist.animeCustomLists.orEmpty().map { true to it } + Anilist.mangaCustomLists.orEmpty().map { false to it }
        fun type(anime: Boolean) = activity.getString(if (anime) R.string.anime else R.string.manga)
        val search = ChoiceOption(
            activity.getString(R.string.home_row_from_search), activity.getString(R.string.home_row_from_search_info),
            icon = AppCompatResources.getDrawable(activity, R.drawable.ic_round_search_24), tintIcon = true,
        )
        val options = lists.map { (anime, list) ->
            ChoiceOption(list, type(anime), group = activity.getString(R.string.custom_lists))
        }
        ChoiceSheet.single(activity, activity.getString(R.string.home_row_add), listOf(search) + options, selected = -1) { picked ->
            if (picked == 0) {
                onSearch()
                activity.startActivity(Intent(activity, SearchActivity::class.java).putExtra("type", "ANIME"))
                return@single
            }
            val (anime, list) = lists[picked - 1]
            if (OwnRowPrefs.add(activity, OwnRow(id = 0, name = list, anime = anime, list = list))) onAdded()
        }
    }

    private fun visibility() = HomeLayoutDefaults.normalizeVisibility(PrefManager.getVal(PrefName.HomeLayout))
}
