package ani.dantotsu.desktop

import androidx.compose.runtime.*
import ani.dantotsu.FileUrl
import ani.dantotsu.R
import ani.dantotsu.animethemes.*
import ani.dantotsu.media.Media
import java.io.File
import org.json.JSONObject

private const val SONG_META = "song.json"

internal fun Library.song(track: ThemeTrack, kind: ThemeFileKind): Saved? {
    val key = ThemeDownloadNames.key(track, kind)
    return saved.firstOrNull { it.info.kind == Medium.Song && it.info.key == key }
}

internal fun Library.songSavedLabel(track: ThemeTrack): Int? {
    val audio = song(track, ThemeFileKind.AUDIO) != null
    val video = song(track, ThemeFileKind.VIDEO) != null
    return when {
        audio && video -> R.string.themes_saved_both
        audio -> R.string.themes_saved_audio
        video -> R.string.themes_saved_video
        else -> null
    }
}

internal fun Library.songPending(track: ThemeTrack): Pending? =
    ThemeFileKind.entries.firstNotNullOfOrNull { kind ->
        queue.find { it.info.kind == Medium.Song && it.info.key == ThemeDownloadNames.key(track, kind) }
    }

internal fun Downloads.song(media: Media, track: ThemeTrack, kind: ThemeFileKind) {
    val url = ThemeDownloadNames.url(track, kind) ?: return
    val info = CopyInfo(Medium.Song, media.id, media.userPreferredName, kind.name,
        ThemeDownloadNames.key(track, kind), ThemeQueue.label(track), track.themeId.toDouble(), media.isAdult)
    enqueue(info, DownloadArt(media), QueueRecipe.DirectMedia(LinkSpec(url), ogg = kind == ThemeFileKind.AUDIO)) { folder, progress ->
        writeSongMeta(folder, track)
        saveMedia(folder.resolve("0"), FileUrl(url), progress, ogg = kind == ThemeFileKind.AUDIO)
        1
    }
}

internal fun Downloads.song(
    mediaId: Int,
    animeTitle: String,
    coverUrl: String?,
    track: ThemeTrack,
    kind: ThemeFileKind,
    adult: Boolean = false,
) {
    val url = ThemeDownloadNames.url(track, kind) ?: return
    val title = animeTitle.ifBlank { track.showTitle }
    val info = CopyInfo(Medium.Song, mediaId, title, kind.name,
        ThemeDownloadNames.key(track, kind), ThemeQueue.label(track), track.themeId.toDouble(), adult)
    val art = coverUrl?.takeIf { it.isNotBlank() }?.let { DownloadArt(it, null, 0, null, null, null, false) }
    enqueue(info, art, QueueRecipe.DirectMedia(LinkSpec(url), ogg = kind == ThemeFileKind.AUDIO)) { folder, progress ->
        writeSongMeta(folder, track)
        saveMedia(folder.resolve("0"), FileUrl(url), progress, ogg = kind == ThemeFileKind.AUDIO)
        1
    }
}

internal fun writeSongMeta(folder: File, track: ThemeTrack) {
    val data = JSONObject()
        .put("themeId", track.themeId)
        .put("entryId", track.entryId)
        .put("tag", track.tag)
        .put("songTitle", track.songTitle)
        .put("artist", track.artist)
        .put("episodes", track.episodes ?: JSONObject.NULL)
        .put("version", track.version)
        .put("versionCount", track.versionCount)
        .put("isEnding", track.isEnding)
    folder.resolve(SONG_META).writeText(data.toString())
}

internal fun Saved.localSong(): ThemeTrack {
    val meta = runCatching { JSONObject(folder.resolve(SONG_META).readText()) }.getOrNull()
    val keyParts = info.key.split(':')
    val themeId = meta?.optInt("themeId", 0)?.takeIf { it != 0 } ?: keyParts.getOrNull(0)?.toIntOrNull() ?: 0
    val entryId = meta?.optInt("entryId", 0)?.takeIf { it != 0 } ?: keyParts.getOrNull(1)?.toIntOrNull() ?: 0
    val fallbackTag = info.label.substringBefore(" · ")
    val fallbackTitle = info.label.substringAfter(" · ", "")
    val tag = meta?.optString("tag")?.takeIf { it.isNotBlank() } ?: fallbackTag
    val songTitle = meta?.optString("songTitle")?.takeIf { it.isNotBlank() } ?: fallbackTitle
    val artist = meta?.optString("artist").orEmpty()
    val episodes = meta?.takeIf { it.has("episodes") && !it.isNull("episodes") }?.optString("episodes")?.takeIf { it.isNotBlank() }
    val version = meta?.optInt("version", 1)?.coerceAtLeast(1) ?: 1
    val versionCount = meta?.optInt("versionCount", 1)?.coerceAtLeast(1) ?: 1
    val isEnding = if (meta != null && meta.has("isEnding")) meta.optBoolean("isEnding") else tag.startsWith("ED", ignoreCase = true)
    val file = part(0).absolutePath
    val isAudio = info.source == ThemeFileKind.AUDIO.name
    return ThemeTrack(
        themeId = themeId,
        tag = tag,
        songTitle = songTitle,
        artist = artist,
        episodes = episodes,
        url = file,
        fallbackUrls = emptyList(),
        warning = ThemeWarningType.NONE,
        entryId = entryId,
        version = version,
        versionCount = versionCount,
        audioUrl = file.takeIf { isAudio },
        isEnding = isEnding,
        mediaId = info.mediaId,
        showTitle = info.title,
        coverUrl = cover?.toURI()?.toString(),
    )
}

@Composable
internal fun SongDownload(songs: SongsState, track: ThemeTrack, hidden: Boolean, row: @Composable (@Composable () -> Unit) -> Unit) {
    SongDownloadMenu(
        manager = songs.downloads,
        track = track,
        hidden = hidden,
        download = { kind -> songs.downloads.song(songs.media, track, kind) },
        row = row,
    )
}

@Composable
internal fun SongDownloadMenu(
    manager: Downloads,
    track: ThemeTrack,
    hidden: Boolean = false,
    extraActions: List<Triple<String, String, () -> Unit>> = emptyList(),
    download: (ThemeFileKind) -> Unit,
    row: @Composable (@Composable () -> Unit) -> Unit,
) {
    if (hidden) return row {}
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
                actions += text(if (audio) R.string.themes_download_audio else R.string.themes_download_video) to { download(kind) }
            }
        }
    }
    val (icon, name) = when {
        failed -> Icons.Refresh to R.string.themes_download_failed
        running -> Icons.Close to R.string.downloading
        saved -> Icons.Check to R.string.theme_status_saved
        else -> Icons.Download to R.string.theme_download
    }
    ActionMenu({ extraActions + actions.map { (label, run) -> Triple(label, "music.note", run) } }) {
        row {
            if (actions.isNotEmpty()) {
                Choices(actions.map { it.first }, -1, { actions[it].second() }) { open ->
                    Round(icon, text(name), saved, open)
                }
            }
        }
    }
}
