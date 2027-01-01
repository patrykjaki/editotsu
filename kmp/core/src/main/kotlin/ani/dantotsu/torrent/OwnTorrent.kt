package ani.dantotsu.torrent

import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.getAppString
import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Episode
import ani.dantotsu.media.anime.Stream
import ani.dantotsu.media.claimUnlinkedMediaId
import java.io.File
import java.io.IOException
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** A torrent somebody brought themself, with the files in it that can be played. Follows the Android app's sheet (`ManualTorrentBottomSheet`). */
class OwnTorrent private constructor(val name: String, val files: List<ManualTorrentFileEntry>, val suggested: ManualTorrentFileEntry?, private val hash: String) {

    /** [file] as one more way to play [episode]. */
    fun playAs(episode: Episode, media: Media, file: ManualTorrentFileEntry): Stream {
        val name = getAppString(R.string.manual_torrent_server_name)
        val manager = Injekt.get<TorrentServerManager>()
        attachManualVideo(episode, name, manager.sourceFor(hash), manager.getLink(hash, file.index), media.anime)
        return Stream(episode.extractors.orEmpty().first { it.server.name == name }, 0)
    }

    /** [file] as a title of its own, that no list hears of. */
    fun playAlone(file: ManualTorrentFileEntry): UnlinkedTorrentPlayback {
        val store = UnlinkedIdentityStore.forContext(checkNotNull(currContext()))
        val id = claimUnlinkedMediaId(hash, store::readEntries, store::writeEntries)
        return buildUnlinkedPlayback(name, file.displayName, file.index, id).also { playAs(it.episode, it.media, file) }
    }

    companion object {
        /** What is behind [address], a magnet link, the link of a .torrent file or the path of one. [media] and [episode] say which file is the wanted one. */
        fun read(address: String, title: String, media: Media?, episode: Episode?): OwnTorrent {
            val manager = Injekt.get<TorrentServerManager>()
            val torrent = manager.addTorrent(address, title)
            val files = BatchEpisode.ordered(BatchEpisode.playable(torrent.file_stats.orEmpty().mapIndexed { index, file -> ManualTorrentFileEntry(file.id ?: index, file.path, file.length) }))
            val titles = media?.let { listOfNotNull(it.name, it.nameRomaji, it.userPreferredName) }.orEmpty()
            return OwnTorrent(torrent.name?.takeIf { it.isNotBlank() } ?: title, files, pickDefaultManualFile(files, episode?.number, titles), torrent.hash ?: throw IOException("no hash"))
        }

        /** Why [file] can't be one, or null. */
        fun problem(file: File): Int? = when {
            !ManualTorrentIntentDispatch.isPickableTorrentFile(null, file.name) -> R.string.manual_torrent_invalid_file
            file.length() !in 1..ManualTorrentEntry.MAX_TORRENT_FILE_BYTES -> R.string.manual_torrent_file_too_large
            else -> null
        }
    }
}
