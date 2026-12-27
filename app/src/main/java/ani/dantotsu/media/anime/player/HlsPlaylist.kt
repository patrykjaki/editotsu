package ani.dantotsu.media.anime.player

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Playlists that go through one of the app's own servers: every address in them is replaced by one of the server's. */
object HlsPlaylist {
    private val ATTRIBUTE_URI = Regex("""URI="([^"]+)"""")
    private val TAGS_WITH_URI = listOf(
        "#EXT-X-KEY", "#EXT-X-SESSION-KEY", "#EXT-X-MEDIA", "#EXT-X-I-FRAME-STREAM-INF",
        "#EXT-X-MAP", "#EXT-X-PART", "#EXT-X-PRELOAD-HINT",
    )

    /** What an address leads to, for servers that give their addresses a fitting ending. */
    enum class Target { PLAYLIST, SEGMENT, OTHER }

    fun rewrite(playlist: String, baseUrl: String, address: (url: String, target: Target) -> String): String = buildString {
        var target = Target.SEGMENT
        playlist.lines().forEach { line ->
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> appendLine(line)
                TAGS_WITH_URI.any { trimmed.startsWith(it) } -> appendLine(
                    ATTRIBUTE_URI.replace(line) { m ->
                        val leadsTo = when {
                            trimmed.startsWith("#EXT-X-MEDIA:") || trimmed.startsWith("#EXT-X-I-FRAME") -> Target.PLAYLIST
                            trimmed.startsWith("#EXT-X-MAP") || trimmed.startsWith("#EXT-X-P") -> Target.SEGMENT
                            else -> Target.OTHER
                        }
                        val url = resolve(baseUrl, m.groupValues[1])
                        // a key may be written right into the playlist ("data:"); there is nothing to fetch
                        if (url.startsWith("http")) "URI=\"${address(url, leadsTo)}\"" else m.value
                    }
                )
                trimmed.startsWith('#') -> {
                    if (trimmed.startsWith("#EXT-X-STREAM-INF")) target = Target.PLAYLIST
                    appendLine(line)
                }
                else -> {
                    appendLine(address(resolve(baseUrl, trimmed), target))
                    target = Target.SEGMENT
                }
            }
        }
    }

    fun resolve(base: String, relative: String): String {
        if (relative.startsWith("http://") || relative.startsWith("https://")) return relative
        if (relative.startsWith("//")) return "https:$relative"
        if (relative.startsWith("data:")) return relative
        return base.toHttpUrlOrNull()?.resolve(relative)?.toString() ?: relative
    }
}
