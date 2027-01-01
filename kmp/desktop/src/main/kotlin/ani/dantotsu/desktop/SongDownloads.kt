package ani.dantotsu.desktop

import androidx.compose.runtime.*
import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.animethemes.*
import ani.dantotsu.media.Media

internal fun Library.song(track: ThemeTrack, kind: ThemeFileKind): Saved? {
    val key = ThemeDownloadNames.key(track, kind)
    return saved.firstOrNull { it.info.kind == Medium.Song && it.info.key == key }
}

internal fun Downloads.song(media: Media, track: ThemeTrack, kind: ThemeFileKind) {
    val url = ThemeDownloadNames.url(track, kind) ?: return
    val info = CopyInfo(Medium.Song, media.id, media.userPreferredName, kind.name,
        ThemeDownloadNames.key(track, kind), ThemeQueue.label(track), track.themeId.toDouble(), media.isAdult)
    enqueue(info, DownloadArt(media)) { folder, progress ->
        saveMedia(folder.resolve("0"), FileUrl(url), progress, ogg = kind == ThemeFileKind.AUDIO)
        1
    }
}

internal fun Saved.localSong() = ThemeTrack(
    themeId = info.key.substringBefore(':').toIntOrNull() ?: 0,
    tag = info.label, songTitle = "", artist = "", episodes = null,
    url = part(0).absolutePath, fallbackUrls = emptyList(), warning = ThemeWarningType.NONE,
)

@Composable
internal fun SongDownload(songs: SongsState, track: ThemeTrack, hidden: Boolean, row: @Composable (@Composable () -> Unit) -> Unit) {
    if (hidden) return row {}
    val manager = songs.downloads
    val library by manager.library.collectAsState()
    var removing by remember(track) { mutableStateOf<Saved?>(null) }
    removing?.let { copy ->
        Sheet(rememberSheet { removing = null }, {}) {
            SheetTitle(text(R.string.themes_delete_download), copy.info.label)
            SheetButtons(R.string.delete, true, { removing = null }) {
                removing = null
                manager.delete(copy)
            }
        }
    }
    val actions = mutableListOf<Pair<String, () -> Unit>>()
    var saved = false
    var running = false
    var failed = false
    for (kind in ThemeFileKind.entries) {
        val audio = kind == ThemeFileKind.AUDIO
        val label = text(if (audio) R.string.theme_status_audio else R.string.video)
        val copy = library.song(track, kind)
        val pending = library.queue.find { it.info.kind == Medium.Song && it.info.key == ThemeDownloadNames.key(track, kind) }
        when {
            copy != null -> {
                saved = true
                actions += "${text(R.string.themes_delete_download)} ($label)" to { removing = copy }
            }
            pending != null -> {
                if (pending.failed) {
                    failed = true
                    actions += "${text(R.string.retry)} ($label)" to { manager.cancel(pending.info, retry = true) }
                } else running = true
                actions += "${text(R.string.cancel)} ($label, ${pending.status})" to { manager.cancel(pending.info) }
            }
            ThemeDownloadNames.url(track, kind) != null -> {
                actions += text(if (audio) R.string.themes_download_audio else R.string.themes_download_video) to {
                    manager.song(songs.media, track, kind)
                }
            }
        }
    }
    val (icon, name) = when {
        failed -> Icons.Refresh to R.string.themes_download_failed
        running -> Icons.Close to R.string.downloading
        saved -> Icons.Check to R.string.theme_status_saved
        else -> Icons.Download to R.string.theme_download
    }
    ActionMenu({ actions.map { (label, run) -> Triple(label, "music.note", run) } }) {
        row {
            Choices(actions.map { it.first }, -1, { actions[it].second() }) { open ->
                Round(icon, text(name), saved, open)
            }
        }
    }
}
