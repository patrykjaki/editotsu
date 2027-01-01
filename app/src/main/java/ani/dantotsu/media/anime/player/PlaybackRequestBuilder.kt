package ani.dantotsu.media.anime.player

import ani.dantotsu.parsers.Subtitle
import ani.dantotsu.parsers.SubtitleType
import ani.dantotsu.parsers.Video
import ani.dantotsu.parsers.VideoType
import eu.kanade.tachiyomi.animesource.model.Track

/** What a player needs for one stream: where it is, what to send along, and its subtitle and audio files. */
internal fun playbackRequest(
    video: Video,
    defaultHeaders: Map<String, String>,
    subtitles: List<Subtitle>? = null,
    startPositionMs: Long = 0L,
    title: String? = null,
    seriesTitle: String? = null,
    episodeNumber: String? = null,
    coverUrl: String? = null,
    preferredSubLang: String? = null,
    fallbackSubLang: String? = null,
    // The file already picked for this episode; sources can have dozens in one language.
    chosenSubtitle: Subtitle? = null,
    embedUrl: String? = null,
    audioTracks: List<Track> = emptyList(),
    // Beta03: validated extension mpv per-file options for this extractor.
    mpvFileOptions: String = "",
    // HOLD6: preserve authoritative parser MIME (Subtitle.type)
    // so opaque URLs keep ASS/SRT instead of defaulting to VTT.
    subtitleMime: (SubtitleType) -> String? = { null },
): PlaybackRequest {
    val headers = headersFor(video.file.headers, defaultHeaders)

    val selectedSub = subtitleToStartWith(subtitles.orEmpty(), preferredSubLang, chosenSubtitle)
    val externalSubs = subtitles?.mapNotNull { sub ->
        val rawUrl = sub.file.url
        if (rawUrl.isBlank()) null
        else {
            val resolvedUrl = SubtitleSelectionResolver.resolveSubtitleUri(rawUrl, embedUrl, video.file.url)
            ExternalSubtitle(
                url = resolvedUrl,
                title = sub.language,
                language = sub.language,
                selected = sub === selectedSub,
                // Beta03: preserve the source header context (adapter now
                // attaches video headers to sub.file) for sub-add transport.
                headers = sub.file.headers,
                mimeType = subtitleMime(sub.type),
                // HOLD7: deterministic stable key for exact intent
                // matching (propagated to SubtitleConfiguration.id).
                id = resolvedUrl
            )
        }
    }?.sortedByDescending { it.selected }?.distinctBy { it.url } ?: emptyList()

    val externalAudios = audioTracks.mapNotNull { audioTrack ->
        val audioUrl = audioTrack.url
        if (audioUrl.isNotBlank() && audioUrl != video.file.url) {
            ExternalAudioTrack(
                url = audioUrl,
                language = audioTrack.lang,
                title = audioTrack.lang,
                // Beta03: extension audio Tracks carry no headers of their
                // own; inherit the video/source header context (same host).
                headers = headers
            )
        } else null
    }

    return PlaybackRequest(
        uri = video.file.url,
        startPositionMs = startPositionMs,
        headers = headers,
        title = title,
        seriesTitle = seriesTitle,
        episodeNumber = episodeNumber,
        coverUrl = coverUrl,
        externalSubtitles = externalSubs,
        externalAudioTracks = externalAudios,
        preferredSubLang = preferredSubLang,
        fallbackSubLang = fallbackSubLang,
        sourceClass = sourceClassOf(video),
        extraMpvOptions = mpvFileOptions,
        // MAX MERGE M4B DRM: carried for backend selection + session config.
        drm = video.drm
    )
}

private fun sourceClassOf(video: Video): PlaybackSourceClass {
    val uri = video.file.url
    return when {
        uri.contains("127.0.0.1") && (uri.contains("/stream") || uri.contains("hash=")) -> PlaybackSourceClass.TORRENT_LOCALHOST
        video.format == VideoType.M3U8 || uri.contains(".m3u8", ignoreCase = true) -> PlaybackSourceClass.HLS
        video.format == VideoType.DASH || uri.startsWith("http://", ignoreCase = true) || uri.startsWith("https://", ignoreCase = true) -> PlaybackSourceClass.DIRECT_HTTP
        uri.startsWith("content://", ignoreCase = true) -> PlaybackSourceClass.CONTENT_FD
        else -> PlaybackSourceClass.LOCAL_FILE
    }
}

/** The one file that loads with the video: [chosen] if it is in the wanted language, else the first that is. */
internal fun subtitleToStartWith(subtitles: List<Subtitle>, language: String?, chosen: Subtitle?): Subtitle? {
    val inLanguage = subtitles.filter { it.file.url.isNotBlank() && it.language.equals(language, ignoreCase = true) }
    return inLanguage.firstOrNull { it === chosen } ?: inLanguage.firstOrNull()
}

/** The source's own win over the app's. Names come in lower case from a source, and a name means the same in any case. */
internal fun headersFor(source: Map<String, String>, defaults: Map<String, String>): Map<String, String> =
    defaults.filterKeys { name -> source.keys.none { it.equals(name, ignoreCase = true) } } + source
