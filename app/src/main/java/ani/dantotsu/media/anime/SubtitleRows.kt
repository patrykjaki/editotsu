package ani.dantotsu.media.anime

import ani.dantotsu.media.anime.player.PlayerTrack
import ani.dantotsu.media.anime.player.TrackType
import ani.dantotsu.parsers.Subtitle

/** What the Tracks list shows: every subtitle once. */
internal object SubtitleRows {
    /**
     * The player lists the source's subtitle files again once they are attached. They have their own rows
     * already; what is left is what the video itself carries.
     */
    fun ownTracks(tracks: List<PlayerTrack>, fromSource: List<Subtitle>): List<PlayerTrack> =
        tracks.filterNot { track -> fromSource.any { isSame(track, it) } }

    /** The source's subtitle the player shows by itself, before anything was picked by hand. */
    fun playing(tracks: List<PlayerTrack>, fromSource: List<Subtitle>): Subtitle? =
        tracks.firstOrNull { it.selected && it.external }?.let { track -> fromSource.firstOrNull { isSame(track, it) } }

    /** The episode is open (its tracks are known) and none of its subtitles is on. */
    fun nothingShown(tracks: List<PlayerTrack>): Boolean =
        tracks.isNotEmpty() && tracks.none { it.type == TrackType.SUBTITLE && it.selected }

    /** Subtitles only another server or quality has: the same file is often attached to all of them. */
    fun onlyElsewhere(others: List<Pair<String, Subtitle>>, fromSource: List<Subtitle>): List<Pair<String, Subtitle>> {
        val known = fromSource.map { it.file.url }.toMutableSet()
        return others.filter { (_, subtitle) -> known.add(subtitle.file.url) }
    }

    private fun isSame(track: PlayerTrack, subtitle: Subtitle): Boolean =
        track.external && subtitle.language.isNotBlank() &&
            (track.name == subtitle.language || track.language == subtitle.language ||
                track.externalFilename == subtitle.file.url)
}
