package ani.dantotsu.torrent

/** Finds one episode among the files of a batch, by the names of its files and folders. */
object BatchEpisode {
    private val VIDEO = Regex("""\.(mkv|mp4|webm|avi|m4v|ts|mov)$""", RegexOption.IGNORE_CASE)
    private val TAGS = Regex("""\[[^]]*]|\([^)]*\)""")
    private val CODEC = Regex("""\b[hx][ ._-]?26[456]\b""", RegexOption.IGNORE_CASE)
    private val SEASON_EPISODE = Regex("""\bS(\d{1,2})[ ._-]*E(\d{1,4})(?:v\d)?\b""", RegexOption.IGNORE_CASE)
    private val EPISODE_WORD = Regex("""\b(?:episode|ep|e)[ ._-]*(\d{1,4})(?:v\d)?\b""", RegexOption.IGNORE_CASE)
    private val AFTER_DASH = Regex("""[-_] *(\d{1,4})(?:v\d)?\b""", RegexOption.IGNORE_CASE)
    private val LAST_NUMBER = Regex("""\b(\d{1,4})(?:v\d)?\s*$""", RegexOption.IGNORE_CASE)
    private val SEASON = Regex("""\b(?:season[ ._-]*(\d{1,2})|s(\d{1,2})|(\d)(?:st|nd|rd|th) season)\b""", RegexOption.IGNORE_CASE)
    private val EXTRA = Regex(
        """\b(movies?|ova|oad|ona|specials?|extras?|nc(?:op|ed)\d*|creditless|openings?|endings?|trailers?|teasers?|pv\d*|menus?|samples?|bonus)\b""",
        RegexOption.IGNORE_CASE
    )
    private val NUMBERS = Regex("""\d+""")
    private const val WRONG_SEASON = 1000

    /** Only the videos: subtitles and pictures can't be played. Everything when no name says video. */
    fun playable(files: List<ManualTorrentFileEntry>): List<ManualTorrentFileEntry> =
        files.filter { VIDEO.containsMatchIn(it.path) }.ifEmpty { files }

    /** In reading order: folders together, episode 2 before episode 10. */
    fun ordered(files: List<ManualTorrentFileEntry>): List<ManualTorrentFileEntry> =
        files.sortedBy { f -> NUMBERS.replace(f.path.lowercase()) { it.value.padStart(12, '0') } }

    /**
     * The file for [episode] of the show called [titles], or null when no name says so. Movies,
     * specials and openings are passed over unless the show is one; between equal numbers the
     * right season wins, then the name with the fewest words that are not the show's.
     */
    fun find(files: List<ManualTorrentFileEntry>, episode: String, titles: List<String>): ManualTorrentFileEntry? {
        val wanted = episode.toFloatOrNull()?.takeIf { it % 1f == 0f }?.toInt() ?: return null
        val showIsExtra = titles.any { EXTRA.containsMatchIn(it) }
        val season = titles.firstNotNullOfOrNull(::seasonIn) ?: 1
        val showWords = titles.flatMapTo(HashSet(), ::words)
        // The batch's own folder may name all it holds ("Show + OVA"), which says nothing about one file.
        val root = files.map { it.path.substringBefore('/', "") }.distinct().singleOrNull().orEmpty()
        return files
            .filter { VIDEO.containsMatchIn(it.path) && (showIsExtra || !EXTRA.containsMatchIn(it.path.removePrefix(root))) }
            .filter { episodeIn(it.displayName) == wanted }
            .minByOrNull { f ->
                val fileSeason = seasonIn(f.path)
                val strangers = words(title(f.displayName)).count { it !in showWords }
                strangers + if (fileSeason != null && fileSeason != season) WRONG_SEASON else 0
            }
    }

    private fun title(name: String) = name.replace(VIDEO, "").replace(TAGS, " ").replace(CODEC, " ").replace('_', ' ').trim()

    private fun words(text: String): List<String> =
        text.lowercase().split(Regex("""[^\p{L}]+""")).filter { it.length > 1 && it != "season" }

    internal fun withoutSeason(text: String) = text.replace(SEASON, " ")

    internal fun seasonIn(text: String): Int? =
        (SEASON_EPISODE.find(text) ?: SEASON.findAll(text).lastOrNull())
            ?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }?.toInt()

    private fun episodeIn(name: String): Int? {
        val clean = title(name)
        SEASON_EPISODE.find(clean)?.let { return it.groupValues[2].toInt() }
        val match = EPISODE_WORD.find(clean) ?: AFTER_DASH.find(clean) ?: LAST_NUMBER.find(clean)
        return match?.groupValues?.get(1)?.toInt()
    }
}
