package ani.dantotsu.media

import android.content.Context
import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/**
 * The parts of an info page that can be hidden, in the order of the page. The scores, the facts and
 * the description are always there. A part also stays away when a title has nothing for it.
 * [PrefName.HiddenInfoSections] stores the [id]s of the hidden ones, so a new part starts visible.
 */
enum class InfoSection(val id: String, @param:StringRes val label: Int) {
    NEXT_CHAPTER("next_chapter", R.string.next_chapter_prediction),
    ADAPTATION("adaptation", R.string.anime_adaptation),
    OTHER_TITLES("other_titles", R.string.other_titles),
    FOLLOWING("following", R.string.following),
    TRAILER("trailer", R.string.trailer),
    GENRES("genres", R.string.genres),
    TAGS("tags", R.string.tags),
    RANKINGS("rankings", R.string.rankings),
    LINKS("links", R.string.external_links),
    WATCH_ORDER("watch_order", R.string.info_section_watch_order),
    REVIEWS("reviews", R.string.reviews),
    RELATIONS("relations", R.string.relations),
    CHARACTERS("characters", R.string.characters),
    STAFF("staff", R.string.staff),
    RECOMMENDED("recommended", R.string.recommended);

    companion object {
        fun hidden(): Set<InfoSection> = read(PrefManager.getVal(PrefName.HiddenInfoSections))

        fun read(ids: List<String>): Set<InfoSection> = entries.filterTo(linkedSetOf()) { it.id in ids }

        /** The sheet to choose from; every tap is stored, [onClosed] runs once if something changed. */
        fun edit(context: Context, onClosed: () -> Unit) {
            val before = hidden()
            fun save(hidden: Collection<InfoSection>) = PrefManager.setVal(PrefName.HiddenInfoSections, hidden.map { it.id })
            fun closed() {
                if (hidden() != before) onClosed()
            }
            ChoiceSheet.multi(
                context, context.getString(R.string.info_sections),
                options = entries.map { ChoiceOption(context.getString(it.label)) },
                checked = BooleanArray(entries.size) { entries[it] !in before },
                onReset = {
                    save(emptyList())
                    closed()
                },
                onCancel = ::closed,
            ) { shown -> save(entries.filterNot { shown[it.ordinal] }) }
        }
    }
}
