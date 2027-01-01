package ani.dantotsu.media

import android.app.Activity
import ani.dantotsu.R
import ani.dantotsu.sections.RowList
import ani.dantotsu.sections.SectionOrder
import ani.dantotsu.settings.RowOrderEditor
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** The sheet to move and hide them; every change is stored, [onClosed] runs once if something changed. */
fun InfoSection.Companion.edit(activity: Activity, onClosed: () -> Unit) {
    val before = hidden() to order()
    RowOrderEditor(
        name = { activity.getString(InfoSection.entries[it].label) },
        load = { RowList(order().map { it.ordinal }, hidden().map { it.ordinal }, keepsPlace = true) },
        save = { rows ->
            PrefManager.setVal(PrefName.HiddenInfoSections, toSave(rows.hidden.map { InfoSection.entries[it] }))
            PrefManager.setVal(PrefName.InfoSectionOrder, SectionOrder.write(rows.order.map { InfoSection.entries[it].id }))
        },
        canHide = { InfoSection.entries[it] != InfoSection.DESCRIPTION },
    ).show(
        activity, activity.getString(R.string.info_sections),
        onReset = {
            PrefManager.removeVal(PrefName.HiddenInfoSections)
            PrefManager.removeVal(PrefName.InfoSectionOrder)
        },
        onClose = { if (hidden() to order() != before) onClosed() },
    )
}
