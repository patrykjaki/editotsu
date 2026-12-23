package ani.dantotsu.settings

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import ani.dantotsu.R

/** What the FAQ asks and answers, in the order it shows. */
internal object FaqContent {
    data class Question(@param:DrawableRes val icon: Int, @param:StringRes val question: Int, @param:StringRes val answer: Int)

    data class Section(@param:StringRes val title: Int, val questions: List<Question>)

    val sections = listOf(
        Section(
            R.string.faq_section_start,
            listOf(
                Question(R.drawable.ic_round_info_24, R.string.question_1, R.string.answer_1),
                Question(R.drawable.ic_extension, R.string.question_21, R.string.answer_21),
                Question(R.drawable.ic_round_auto_awesome_24, R.string.question_2, R.string.answer_2),
                Question(R.drawable.ic_round_smart_button_24, R.string.question_17, R.string.answer_17),
                Question(R.drawable.ic_download_24, R.string.question_3, R.string.answer_3),
            ),
        ),
        Section(
            R.string.faq_section_move,
            listOf(
                Question(R.drawable.ic_round_swap_horiz_24, R.string.question_22, R.string.answer_22),
                Question(R.drawable.backup_restore, R.string.question_23, R.string.answer_23),
            ),
        ),
        Section(
            R.string.faq_section_watch,
            listOf(
                Question(R.drawable.ic_round_help_24, R.string.question_16, R.string.answer_16),
                Question(R.drawable.ic_round_sync_24, R.string.question_13, R.string.answer_13),
                Question(R.drawable.ic_round_search_24, R.string.question_12, R.string.answer_12),
                Question(R.drawable.ic_round_dns_24, R.string.question_25, R.string.answer_25),
                Question(R.drawable.ic_round_movie_filter_24, R.string.question_7, R.string.answer_7),
                Question(R.drawable.ic_round_high_quality_24, R.string.question_24, R.string.answer_24),
                Question(R.drawable.ic_round_video_settings_24, R.string.question_15, R.string.answer_15),
                Question(R.drawable.ic_round_audiotrack_24, R.string.question_20, R.string.answer_20),
                Question(R.drawable.ic_round_art_track_24, R.string.question_14, R.string.answer_14),
            ),
        ),
        Section(
            R.string.faq_section_accounts,
            listOf(
                Question(R.drawable.ic_anilist, R.string.question_18, R.string.answer_18),
                Question(R.drawable.ic_myanimelist, R.string.question_19, R.string.answer_19),
                Question(R.drawable.ic_round_sync_24, R.string.question_11, R.string.answer_11),
                Question(R.drawable.ic_round_swap_horiz_24, R.string.question_10, R.string.answer_10),
                Question(R.drawable.ic_anilist, R.string.question_6, R.string.answer_6),
                Question(R.drawable.ic_round_lock_open_24, R.string.question_9, R.string.answer_9),
            ),
        ),
        Section(
            R.string.faq_section_devices,
            listOf(Question(R.drawable.ic_round_dns_24, R.string.question_4, R.string.answer_4)),
        ),
    )
}
