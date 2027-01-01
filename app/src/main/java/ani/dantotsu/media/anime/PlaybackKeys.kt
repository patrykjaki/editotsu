package ani.dantotsu.media.anime

import ani.dantotsu.media.isUnlinkedId

/**
 * Resume-position prefs key (M7A G2 HOLD1): namespaced by media id, so
 * per-torrent synthetic identities isolate playback state — torrent B can
 * never restore torrent A's position, while real media keeps its exact
 * existing keys (behavior unchanged). Pure, JVM-tested (A → B → A).
 */
internal fun resumePositionKey(mediaId: Int, episodeKey: String): String =
    "${mediaId}_$episodeKey"

/**
 * Legacy subtitle-language prefs key (M7A G2 HOLD2): per-media for real
 * entries (byte-identical keys — normal behavior untouched), per
 * (media, episode) for unlinked synthetic entries so Off/selection in one
 * torrent file can never carry into a sibling file. Pure, JVM-tested.
 */
internal fun legacySubLangKey(mediaId: Int, episodeNumber: String?): String =
    if (isUnlinkedId(mediaId) && !episodeNumber.isNullOrBlank()) "subLang_${mediaId}_${episodeNumber}"
    else "subLang_$mediaId"
