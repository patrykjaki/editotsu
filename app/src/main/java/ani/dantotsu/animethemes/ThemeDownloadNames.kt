package ani.dantotsu.animethemes

/** Audio (.ogg) or video (.webm) copy of a theme. */
enum class ThemeFileKind { AUDIO, VIDEO }

/** Pure naming rules, kept apart so they can be tested without Android. */
object ThemeDownloadNames {
    const val FOLDER = "Editotsu/AnimeThemes"

    /** "Bocchi the Rock! - ED 4 v2 - Korogaru Iwa.webm", without characters file systems refuse. */
    fun fileName(track: ThemeTrack, kind: ThemeFileKind): String {
        val tag = if (track.versionCount > 1 && track.tag.isNotBlank()) "${track.tag} v${track.version}" else track.tag
        val parts = listOf(track.showTitle, tag, track.songTitle.takeIf { it != track.tag })
            .map { clean(it.orEmpty()) }
            .filter { it.isNotEmpty() }
        val base = parts.joinToString(" - ").ifEmpty { "theme-${track.themeId}" }.take(120).trim()
        return base + if (kind == ThemeFileKind.AUDIO) ".ogg" else ".webm"
    }

    fun key(track: ThemeTrack, kind: ThemeFileKind): String = "${track.themeId}:${track.entryId}:${kind.name}"

    fun url(track: ThemeTrack, kind: ThemeFileKind): String? =
        if (kind == ThemeFileKind.AUDIO) track.audioUrl else track.url

    /** How many of [tracks] have no file of [kind]; "download all" skips them. */
    fun missingFiles(tracks: List<ThemeTrack>, kind: ThemeFileKind): Int = tracks.count { url(it, kind) == null }

    private fun clean(s: String) = s.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
        .replace(Regex("\\s+"), " ").trim().trimEnd('.')
}
