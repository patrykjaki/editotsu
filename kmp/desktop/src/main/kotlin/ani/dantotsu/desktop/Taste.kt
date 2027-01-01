package ani.dantotsu.desktop

import android.app.Activity
import androidx.compose.runtime.staticCompositionLocalOf
import ani.dantotsu.R
import ani.dantotsu.media.COVER_COUNT_DETAILS
import ani.dantotsu.media.COVER_COUNT_LABELS
import ani.dantotsu.media.CoverCountMode
import ani.dantotsu.media.CoverShape
import ani.dantotsu.media.CoverSize
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.choiceRow
import ani.dantotsu.settings.rows.segmentedRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.rows.textSegment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** What is a matter of taste on every page, next to the colours. Saved where the Android app saves it. */
data class Taste(
    val shape: CoverShape = CoverShape.SOFT, val size: CoverSize = CoverSize.NORMAL, val titles: Boolean = true, val score: Boolean = true,
    val count: CoverCountMode? = null, val hoverCards: Boolean = true, val systemFont: Boolean = false, val movingBanners: Boolean = true,
    /** How long things move: 1 as made, 0 not at all. */
    val time: Float = 1f,
) {
    companion object {
        fun saved() = Taste(
            CoverShape.chosen(), CoverSize.chosen(), PrefManager.getVal(PrefName.CoverTitles), PrefManager.getVal(PrefName.CoverScore),
            CoverCountMode.of(PrefManager.getVal(PrefName.CoverEpisodeCount)), PrefManager.getCustomVal(HOVER_CARDS, true), PrefManager.getVal(PrefName.UseSystemFont),
            PrefManager.getVal(PrefName.BannerAnimations), if (PrefManager.getVal(PrefName.LayoutAnimations)) PrefManager.getVal(PrefName.AnimationSpeed) else 0f,
        )
    }
}

val LocalTaste = staticCompositionLocalOf { Taste() }

internal const val HOVER_CARDS = "desktop_hover_cards"

/** The Android app's rows for how things look, where a computer has the same thing. The theme stands above them. */
object LooksScreen : SettingsScreen("appearance", R.string.settings_appearance, R.drawable.ic_palette, R.string.settings_appearance_desc) {
    override val activity get() = Activity::class.java

    /** How fast, and the time that is saved for it. */
    private val SPEEDS = listOf(0f to 0f, 0.25f to 1.75f, 0.5f to 1.5f, 0.75f to 1.25f, 1f to 1f, 1.25f to 0.875f, 1.5f to 0.75f, 1.75f to 0.625f, 2f to 0.5f)

    override fun sections() = listOf(
        Section(R.string.settings_section_covers, listOf(
            segmentedRow(PrefName.CoverShape, R.string.cover_shape, R.drawable.ic_tri_box_blank, CoverShape.entries.map { textSegment(it.label) }),
            segmentedRow(PrefName.CoverSize, R.string.cover_size, R.drawable.ic_round_grid_view_24, CoverSize.entries.map { textSegment(it.label) }),
            switchRow(PrefName.CoverTitles, R.string.cover_titles, icon = R.drawable.format_title_24),
            switchRow(PrefName.CoverScore, R.string.cover_score, icon = R.drawable.ic_round_star_24),
            choiceRow(PrefName.CoverEpisodeCount, R.string.cover_episode_count, R.drawable.ic_round_art_track_24,
                labels = { c -> COVER_COUNT_LABELS.map { c.getString(it) } }, details = { c -> COVER_COUNT_DETAILS.map { c.getString(it) } + "" }),
            Row(HOVER_CARDS, 0, icon = R.drawable.ic_round_info_24, label = "Hover preview",
                kind = Kind.Switch({ PrefManager.getCustomVal(HOVER_CARDS, true) }, { _, on -> PrefManager.setCustomVal(HOVER_CARDS, on) })),
        )),
        Section(R.string.settings_section_title_pages, listOf(
            switchRow(PrefName.NewestFirst, R.string.newest_first, R.string.newest_first_desc, R.drawable.ic_round_swipe_down_alt_24),
            switchRow(PrefName.HideSpoilerTags, R.string.hide_spoiler_tags, icon = R.drawable.format_spoiler_24),
            switchRow(PrefName.HideEpisodeSpoilers, R.string.hide_episode_spoilers, R.string.hide_episode_spoilers_desc, R.drawable.format_spoiler_24),
        )),
        Section(R.string.animations, listOf(
            switchRow(PrefName.BannerAnimations, R.string.banner_animations, icon = R.drawable.ic_round_photo_size_select_actual_24),
            switchRow(PrefName.LayoutAnimations, R.string.layout_animations, icon = R.drawable.ic_round_animation_24),
            Row(
                id = PrefName.AnimationSpeed.name, title = R.string.animation_speed, icon = R.drawable.ic_round_slow_motion_video_24, keys = listOf(PrefName.AnimationSpeed),
                enabled = { PrefManager.getVal(PrefName.LayoutAnimations) },
                kind = Kind.Slider(
                    from = 0f, to = 2f, step = 0.25f,
                    get = { PrefManager.getVal<Float>(PrefName.AnimationSpeed).let { time -> SPEEDS.firstOrNull { it.second == time }?.first ?: 1f } },
                    set = { _, speed -> PrefManager.setVal(PrefName.AnimationSpeed, SPEEDS.firstOrNull { it.first == speed }?.second ?: 1f) },
                    format = { c, speed -> if (speed == 0f) c.getString(R.string.disabled) else c.getString(R.string.speed_multiplier, "$speed".removeSuffix(".0")) },
                ),
            ),
        )),
    )
}
