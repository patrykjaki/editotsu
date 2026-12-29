package ani.dantotsu.media

import android.app.Activity
import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.sections.RowList
import ani.dantotsu.sections.SectionOrder
import ani.dantotsu.settings.RowOrderEditor
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/**
 * The parts of an info page, in the order of the page until someone changes it. The scores and the
 * facts are always on top. A part also stays away when a title has nothing for it.
 * [PrefName.HiddenInfoSections] stores the [id]s of the hidden ones, so a new part starts visible.
 */
enum class InfoSection(val id: String, @param:StringRes val label: Int) {
    NEXT_CHAPTER("next_chapter", R.string.next_chapter_prediction),
    ADAPTATION("adaptation", R.string.anime_adaptation),
    DESCRIPTION("description", R.string.description),
    OTHER_TITLES("other_titles", R.string.other_titles),
    FOLLOWING("following", R.string.following),
    TRAILER("trailer", R.string.trailer),
    GENRES("genres", R.string.genres),
    TAGS("tags", R.string.tags),
    RANKINGS("rankings", R.string.rankings),
    LINKS("links", R.string.external_links),
    SEQUELS("sequels", R.string.prequel_and_sequel),
    WATCH_ORDER("watch_order", R.string.watch_order),
    NEWS("news", R.string.news),
    REVIEWS("reviews", R.string.reviews),
    RELATIONS("relations", R.string.relations),
    CHARACTERS("characters", R.string.characters),
    STAFF("staff", R.string.staff),
    RECOMMENDED("recommended", R.string.recommended);

    companion object {
        /** Saved among the ids since the prequel and sequel can be hidden apart from the relations. */
        private const val SEQUELS_APART = "sequels_apart"

        fun hidden(): Set<InfoSection> = read(PrefManager.getVal(PrefName.HiddenInfoSections))

        fun read(ids: List<String>): Set<InfoSection> = entries.filterTo(linkedSetOf()) {
            it != DESCRIPTION && (it.id in ids || it == SEQUELS && RELATIONS.id in ids && SEQUELS_APART !in ids)
        }

        /** [hidden] as it is saved. */
        fun toSave(hidden: Collection<InfoSection>): List<String> =
            if (hidden.isEmpty()) emptyList() else hidden.map { it.id } + SEQUELS_APART

        fun order(): List<InfoSection> = readOrder(PrefManager.getVal(PrefName.InfoSectionOrder))

        fun readOrder(saved: String): List<InfoSection> = orderOf(SectionOrder.read(saved))

        fun orderOf(ids: List<String>): List<InfoSection> =
            SectionOrder.complete(ids.mapNotNull { id -> entries.firstOrNull { it.id == id } }, entries)

        /** The sheet to move and hide them; every change is stored, [onClosed] runs once if something changed. */
        fun edit(activity: Activity, onClosed: () -> Unit) {
            val before = hidden() to order()
            RowOrderEditor(
                name = { activity.getString(entries[it].label) },
                load = { RowList(order().map { it.ordinal }, hidden().map { it.ordinal }, keepsPlace = true) },
                save = { rows ->
                    PrefManager.setVal(PrefName.HiddenInfoSections, toSave(rows.hidden.map { entries[it] }))
                    PrefManager.setVal(PrefName.InfoSectionOrder, SectionOrder.write(rows.order.map { entries[it].id }))
                },
                canHide = { entries[it] != DESCRIPTION },
            ).show(
                activity, activity.getString(R.string.info_sections),
                onReset = {
                    PrefManager.removeVal(PrefName.HiddenInfoSections)
                    PrefManager.removeVal(PrefName.InfoSectionOrder)
                },
                onClose = { if (hidden() to order() != before) onClosed() },
            )
        }
    }
}
