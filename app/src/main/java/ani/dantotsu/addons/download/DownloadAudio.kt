package ani.dantotsu.addons.download

/** Which sound a download starts with, before the user picks another. */
internal object DownloadAudio {
    /** Index into [names], the languages as the source writes them. */
    fun defaultTrack(names: List<String>, preferDub: Boolean): Int {
        val wanted = if (preferDub) listOf("english", "eng", "en") else listOf("japanese", "jpn", "ja", "日本語")
        val match = names.indexOfFirst { name ->
            val words = name.lowercase().split(Regex("[^\\p{L}]+"))
            wanted.any { it in words }
        }
        return match.coerceAtLeast(0)
    }
}
