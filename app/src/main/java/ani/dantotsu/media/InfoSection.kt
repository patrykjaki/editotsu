package ani.dantotsu.media

import android.content.Context
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.others.IconTile
import ani.dantotsu.others.tileGrid
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/**
 * The parts of an info page that can be hidden, in the order of the page. The scores, the facts and
 * the description are always there. A part also stays away when a title has nothing for it.
 * [PrefName.HiddenInfoSections] stores the [id]s of the hidden ones, so a new part starts visible.
 */
enum class InfoSection(
    val id: String,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    /** For the tile, where a long name doesn't fit. */
    @param:StringRes val shortLabel: Int = label,
) {
    NEXT_CHAPTER("next_chapter", R.string.next_chapter_prediction, R.drawable.ic_round_timer_24, R.string.info_tile_release),
    ADAPTATION("adaptation", R.string.anime_adaptation, R.drawable.ic_round_movie_filter_24, R.string.info_tile_adaptation),
    OTHER_TITLES("other_titles", R.string.other_titles, R.drawable.ic_round_translate_24, R.string.info_tile_titles),
    FOLLOWING("following", R.string.following, R.drawable.ic_round_person_24),
    TRAILER("trailer", R.string.trailer, R.drawable.ic_round_play_circle_24),
    GENRES("genres", R.string.genres, R.drawable.interests_24),
    TAGS("tags", R.string.tags, R.drawable.ic_label_24),
    RANKINGS("rankings", R.string.rankings, R.drawable.ic_crown),
    LINKS("links", R.string.external_links, R.drawable.format_link_24, R.string.info_tile_links),
    WATCH_ORDER("watch_order", R.string.watch_order, R.drawable.format_list_numbered_24, R.string.info_tile_order),
    NEWS("news", R.string.news, R.drawable.ic_round_article_24),
    REVIEWS("reviews", R.string.reviews, R.drawable.ic_round_comment_24),
    RELATIONS("relations", R.string.relations, R.drawable.network_node_24),
    CHARACTERS("characters", R.string.characters, R.drawable.ic_round_auto_awesome_24),
    STAFF("staff", R.string.staff, R.drawable.ic_round_mic_24),
    RECOMMENDED("recommended", R.string.recommended, R.drawable.ic_thumbs, R.string.info_tile_similar);

    companion object {
        fun hidden(): Set<InfoSection> = read(PrefManager.getVal(PrefName.HiddenInfoSections))

        fun read(ids: List<String>): Set<InfoSection> = entries.filterTo(linkedSetOf()) { it.id in ids }

        /** The sheet to choose from; every tap is stored, [onClosed] runs once if something changed. */
        fun edit(context: Context, onClosed: () -> Unit) {
            val before = hidden()
            val grid = tileGrid(context, columns = 4)
            val tiles = entries.associateWith { IconTile.into(grid, it.icon, it.shortLabel, it.label) }
            fun show(animate: Boolean) {
                val hidden = hidden()
                tiles.forEach { (section, tile) ->
                    if (!animate || tile.checked == section in hidden) tile.show(section !in hidden, animate)
                }
            }
            fun save(hidden: Set<InfoSection>) = PrefManager.setVal(PrefName.HiddenInfoSections, hidden.map { it.id })
            tiles.forEach { (section, tile) ->
                tile.card.setOnClickListener {
                    val hidden = hidden()
                    save(if (section in hidden) hidden - section else hidden + section)
                    show(animate = true)
                }
            }
            show(animate = false)
            ChoiceSheet.custom(
                context, context.getString(R.string.info_sections), note = null, grid,
                onReset = {
                    save(emptySet())
                    show(animate = true)
                },
                onClose = { if (hidden() != before) onClosed() },
            )
        }
    }
}
