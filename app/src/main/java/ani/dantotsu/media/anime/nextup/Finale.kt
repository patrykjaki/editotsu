package ani.dantotsu.media.anime.nextup

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The episode that just ended. */
data class EndedEpisode(
    /** Null when its name has no number ("Movie"). */
    val number: Double?,
    val totalEpisodes: Int?,
    val moreInList: Boolean,
    val showFinished: Boolean,
    /** A next episode is announced. */
    val moreToAir: Boolean,
)

data class RelatedTitle(
    val id: Int,
    val isAnime: Boolean,
    val isAdult: Boolean = false,
    /** AniList's name for it ("PLANNING"); null when it is not on the list. */
    val listStatus: String? = null,
)

enum class FinaleNext { SEQUEL, SIMILAR, NOTHING }

/** What the sheet after the last episode has to offer. */
data class FinaleOffer(val canScore: Boolean, val next: FinaleNext, val titleIds: List<Int>)

/** What goes to the list together with the score. */
data class FinishedEntry(val progress: Int, val status: String)

/** The sheet's state; scores are 0 to 100, null while the field shows what is already saved. */
data class FinaleState(
    val offer: FinaleOffer,
    val edited: Int? = null,
    val saving: Boolean = false,
    val saved: Boolean = false,
) {
    val canSave: Boolean get() = edited != null && !saving && !saved

    fun edit(score: Int?) = copy(edited = score, saved = false)
    fun startSaving() = copy(saving = true)
    fun finishSaving(ok: Boolean) = copy(saving = false, saved = ok)
}

object Finale {
    const val MAX_TITLES = 3
    private val SEEN = setOf("COMPLETED", "REPEATING", "DROPPED")

    fun isLastEpisode(ended: EndedEpisode): Boolean {
        val total = ended.totalEpisodes?.takeIf { it > 0 }
        return when {
            ended.moreInList || ended.moreToAir -> false
            total == null -> ended.showFinished
            ended.number == null -> ended.showFinished && total == 1
            // A last episode that came out today: the show may still be marked as airing.
            else -> ended.number >= total
        }
    }

    /**
     * Null when there is nothing to show. [sequels] and [similar] come in the order to show them;
     * what was already seen or dropped is left out.
     */
    fun offer(
        ended: EndedEpisode,
        shownBefore: Boolean,
        canScore: Boolean,
        showIsAdult: Boolean,
        sequels: List<RelatedTitle>,
        similar: List<RelatedTitle>,
    ): FinaleOffer? {
        if (shownBefore || !isLastEpisode(ended)) return null
        val unseenSequels = sequels.filter { it.isAnime && it.listStatus !in SEEN }.ids()
        // Something already started is not a tip.
        val tips = similar.filter {
            it.isAnime && (it.listStatus == null || it.listStatus == "PLANNING") && (showIsAdult || !it.isAdult)
        }.ids()
        val (next, ids) = when {
            unseenSequels.isNotEmpty() -> FinaleNext.SEQUEL to unseenSequels
            tips.isNotEmpty() -> FinaleNext.SIMILAR to tips
            else -> FinaleNext.NOTHING to emptyList()
        }
        return FinaleOffer(canScore, next, ids).takeIf { canScore || ids.isNotEmpty() }
    }

    /** Null when the episode count is unknown: then nothing certain can be written. */
    fun finishedEntry(totalEpisodes: Int?, number: Double?, listStatus: String?): FinishedEntry? {
        val progress = totalEpisodes?.takeIf { it > 0 } ?: number?.toInt() ?: return null
        // A rewatch stays one; the list editor ends it.
        return FinishedEntry(progress, if (listStatus == "REPEATING") "REPEATING" else "COMPLETED")
    }

    private fun List<RelatedTitle>.ids() = map { it.id }.distinct().take(MAX_TITLES)
}

/** The shows whose sheet was shown, as the json text that is stored. */
@Serializable
data class FinaleLog(val version: Int = 1, val shown: List<Int> = emptyList()) {
    operator fun contains(showId: Int): Boolean = showId in shown

    operator fun plus(showId: Int): FinaleLog = if (showId in this) this else copy(shown = shown + showId)

    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

        /** Unreadable text counts as empty: the worst case is a sheet shown twice. */
        fun decode(text: String): FinaleLog =
            runCatching { json.decodeFromString(serializer(), text) }.getOrDefault(FinaleLog())
    }
}
