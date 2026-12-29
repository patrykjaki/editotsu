package ani.dantotsu.foryou

import android.app.Activity
import android.content.Context
import androidx.appcompat.content.res.AppCompatResources
import ani.dantotsu.R
import ani.dantotsu.media.CoverHold
import ani.dantotsu.media.Media
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import com.google.android.material.snackbar.Snackbar

/** The texts and sheets around [NotInterested]. */
object NotInterestedSheet {

    fun reason(context: Context, reason: PickReason?): String? = when (reason) {
        is PickReason.BecauseOf ->
            context.getString(if (reason.isAnime) R.string.because_you_watched else R.string.because_you_read, reason.title)
        is PickReason.LikesGenre -> context.getString(R.string.because_you_like, reason.genre)
        PickReason.WellRated, null -> null
    }

    /**
     * A recommended cover was held: what holding a cover does everywhere ([usual]), or not interested.
     * [remove] takes the title out of the list on the screen and gives back how to undo that.
     */
    fun onHold(activity: Activity, media: Media, usual: () -> Unit, remove: (Media) -> () -> Unit) {
        // The row holds the person's own MyAnimeList titles then.
        if (PrefManager.getVal<Boolean>(PrefName.RescueMode)) return usual()
        val hold = CoverHold.chosen()
        val holdIcon = when (hold) {
            CoverHold.EDIT -> R.drawable.ic_round_edit_note_24
            CoverHold.OPEN -> R.drawable.ic_round_play_arrow_24
            CoverHold.COPY -> R.drawable.format_title_24
            CoverHold.NOTHING -> null
        }
        fun option(label: Int, icon: Int) = ChoiceOption(
            activity.getString(label), icon = AppCompatResources.getDrawable(activity, icon), tintIcon = true,
        )
        val options = listOfNotNull(
            holdIcon?.let { option(hold.label, it) },
            option(R.string.not_interested, R.drawable.ic_round_visibility_off_24),
        )
        ChoiceSheet.single(
            activity, media.userPreferredName, options, selected = -1, note = reason(activity, ForYou.reasonFor(media.id)),
        ) { index ->
            if (index < options.lastIndex) usual() else {
                ForYou.addNotInterested(media)
                val putBack = remove(media)
                snackString(activity.getString(R.string.not_interested_done), activity)
                    ?.setAction(R.string.undo) {
                        ForYou.removeNotInterested(setOf(media.id))
                        putBack()
                    }
                    ?.setDuration(Snackbar.LENGTH_LONG)
                    ?.show()
            }
        }
    }

    /** Every title marked so; unticking one lets it be recommended again. */
    fun manage(context: Context, onChanged: () -> Unit) {
        val titles = ForYou.notInterested().titles
        ChoiceSheet.multi(
            context,
            context.getString(R.string.not_interested),
            titles.map { ChoiceOption(it.title, context.getString(if (it.isAnime) R.string.anime else R.string.manga)) },
            BooleanArray(titles.size) { true },
            note = context.getString(R.string.not_interested_note),
        ) { kept ->
            ForYou.setNotInterested(titles.filterIndexed { i, _ -> kept[i] })
            onChanged()
        }
    }
}
