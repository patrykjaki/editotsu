package ani.dantotsu.media.anime.player

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDialog
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.Refresh
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.databinding.ItemWatchOrderBinding
import ani.dantotsu.databinding.SheetFinaleBinding
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.ScoreFieldBinder
import ani.dantotsu.media.anime.nextup.EndedEpisode
import ani.dantotsu.media.anime.nextup.Finale
import ani.dantotsu.media.anime.nextup.FinaleLog
import ani.dantotsu.media.anime.nextup.FinaleNext
import ani.dantotsu.media.anime.nextup.FinaleOffer
import ani.dantotsu.media.anime.nextup.FinaleState
import ani.dantotsu.media.anime.nextup.FinishedEntry
import ani.dantotsu.media.anime.nextup.RelatedTitle
import ani.dantotsu.media.isUnlinkedPlayback
import ani.dantotsu.media.saveListEntry
import ani.dantotsu.media.watchOrderMeta
import ani.dantotsu.px
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The sheet after the last episode of [media]; [Finale] decides what is in it. */
class FinaleSheet(
    private val activity: AppCompatActivity,
    private val media: Media,
    private val onOpen: (Media) -> Unit,
    private val onClosed: () -> Unit,
) {
    private var dialog: AppCompatDialog? = null
    private var shownHere = false
    private val incognito get() = PrefManager.getVal<Boolean>(PrefName.Incognito)

    private fun sequels(): List<Media> =
        listOfNotNull(media.sequel) + media.relations.orEmpty().filter { it.relation?.substringBefore("\n") == "SEQUEL" }

    private fun entry(number: Double?): FinishedEntry? =
        Finale.finishedEntry(media.anime?.totalEpisodes, number, media.userStatus)

    /** What to show after [episodeNumber], or null for no sheet. */
    fun offer(episodeNumber: String, moreInList: Boolean): FinaleOffer? {
        if (media.isUnlinkedPlayback() || PrefManager.getVal<Boolean>(PrefName.OfflineMode)) return null
        val number = episodeNumber.toDoubleOrNull()
        val signedIn = Anilist.token != null || Anilist.userid != null ||
            (PrefManager.getVal<Boolean>(PrefName.RescueMode) && MAL.token != null)
        return Finale.offer(
            EndedEpisode(
                number = number,
                totalEpisodes = media.anime?.totalEpisodes,
                moreInList = moreInList,
                showFinished = media.status == activity.getString(R.string.status_finished),
                moreToAir = media.timeUntilAiring != null,
            ),
            shownBefore = shownHere || media.id in readLog(),
            canScore = signedIn && !incognito && entry(number) != null,
            showIsAdult = media.isAdult,
            sequels = sequels().map(::related),
            similar = media.recommendations.orEmpty().map(::related),
        )
    }

    fun show(offer: FinaleOffer, episodeNumber: String) {
        val b = SheetFinaleBinding.inflate(LayoutInflater.from(activity))
        dialog = ChoiceSheet.custom(
            activity, activity.getString(R.string.finale_title, media.userPreferredName), null, b.root,
            onReset = null, onClose = { dialog = null; onClosed() },
        ) ?: return
        shownHere = true
        // Incognito leaves no trace, and a normal watch later still gets its sheet.
        if (!incognito) PrefManager.setCustomVal(LOG_KEY, (readLog() + media.id).encode())

        b.finaleScoreRow.isVisible = offer.canScore
        entry(episodeNumber.toDoubleOrNull())?.takeIf { offer.canScore }?.let { bindScore(b, offer, it) }

        b.finaleHeading.isVisible = offer.next == FinaleNext.SIMILAR
        val titles = (sequels() + media.recommendations.orEmpty()).associateBy { it.id }
        offer.titleIds.mapNotNull(titles::get).forEach { addTitle(b.finaleTitles, it, offer.next) }
    }

    fun close() {
        dialog?.takeIf { it.isShowing }?.dismiss()
    }

    private fun bindScore(b: SheetFinaleBinding, offer: FinaleOffer, entry: FinishedEntry) {
        var state = FinaleState(offer)
        var field = ScoreFieldBinder(b.finaleScore, b.finaleScoreLayout, media.userScore).also { it.bind() }

        fun render(new: FinaleState) {
            state = new
            b.finaleSave.isEnabled = new.canSave
            b.finaleScoreLayout.isEnabled = !new.saving
            b.finaleSave.icon = if (new.saved) {
                androidx.appcompat.content.res.AppCompatResources.getDrawable(activity, R.drawable.ic_check)
            } else null
        }
        render(state)
        b.finaleScore.doAfterTextChanged { render(state.edit(field.rawToSave())) }
        b.finaleSave.setOnClickListener {
            val score = state.edited?.takeIf { state.canSave } ?: return@setOnClickListener
            render(state.startSaving())
            activity.lifecycleScope.launch {
                // Save, then straight on to the next show: the player is gone before the answer is here.
                val ok = withContext(Dispatchers.IO + NonCancellable) {
                    // Only ever "make private": the page may not know that the entry is.
                    val saved = saveListEntry(
                        media, entry.progress, entry.status, score, score, isPrivate = true.takeIf { media.isListPrivate },
                    )
                    if (saved) {
                        media.userScore = score
                        media.userProgress = entry.progress
                        media.userStatus = entry.status
                        Refresh.all()
                    }
                    toast(activity.getString(if (saved) R.string.list_updated else R.string.list_update_failed))
                    saved
                }
                if (ok) field = ScoreFieldBinder(b.finaleScore, b.finaleScoreLayout, score).also { it.bind() }
                render(state.finishSaving(ok))
                if (ok && offer.next == FinaleNext.NOTHING) close()
            }
        }
    }

    /** A row of the watch order sheet without its numbered line. */
    private fun addTitle(parent: ViewGroup, title: Media, next: FinaleNext) {
        val row = ItemWatchOrderBinding.inflate(LayoutInflater.from(activity), parent, true)
        (row.watchOrderNumber.parent as View).isVisible = false
        row.watchOrderCard.updateLayoutParams<ViewGroup.MarginLayoutParams> { marginStart = 16f.px }
        row.watchOrderImage.loadImage(title.cover)
        row.watchOrderRelation.isVisible = next == FinaleNext.SEQUEL
        row.watchOrderRelation.setText(R.string.watch_next_sequel)
        row.watchOrderTitle.text = title.userPreferredName
        val upcoming = title.status == activity.getString(R.string.status_not_yet_released)
        val episodes = title.anime?.totalEpisodes?.takeIf { it > 0 }
        row.watchOrderMeta.text = watchOrderMeta(
            title.format.orEmpty().replace('_', ' '),
            title.startDate?.year?.toString().orEmpty(),
            if (upcoming) activity.getString(R.string.watch_order_coming_soon)
            else episodes?.let { activity.resources.getQuantityString(R.plurals.watch_order_episodes, it, it) },
        )
        row.watchOrderMeta.isVisible = row.watchOrderMeta.text.isNotEmpty()
        row.watchOrderCard.setOnClickListener {
            close()
            onOpen(title)
        }
    }

    private fun related(title: Media) =
        RelatedTitle(title.id, isAnime = title.anime != null, isAdult = title.isAdult, listStatus = title.userStatus)

    private fun readLog() = FinaleLog.decode(PrefManager.getCustomVal(LOG_KEY, ""))

    private companion object {
        const val LOG_KEY = "finale_shown"
    }
}
