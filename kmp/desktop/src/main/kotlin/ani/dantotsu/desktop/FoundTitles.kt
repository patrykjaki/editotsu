package ani.dantotsu.desktop

import ani.dantotsu.media.Media
import ani.dantotsu.media.anime.Anime
import ani.dantotsu.media.manga.Manga
import ani.dantotsu.settings.saving.PrefManager

/** Which title a search ended at, so that the same words lead straight to it the next time. */
class FoundTitles(val words: String, val at: Long, val title: Media) {
    companion object {
        private const val KEY = "desktop_found_titles"
        private const val KEPT = 30

        fun all(): List<FoundTitles> = read(PrefManager.getCustomVal(KEY, ""))

        fun remember(words: String, title: Media) =
            PrefManager.setCustomVal(KEY, write((listOf(FoundTitles(words.trim(), System.currentTimeMillis(), title)) + all().filter { !it.words.equals(words.trim(), ignoreCase = true) }).take(KEPT)))

        /** A line for each, its parts between tabs. Neither can be in a name. */
        fun write(all: List<FoundTitles>) = all.joinToString("\n") { found ->
            val title = found.title
            listOf(
                found.words, found.at, title.id, if (title.manga != null) "MANGA" else "ANIME", title.userPreferredName, title.cover, title.banner, title.format,
                title.anime?.seasonYear ?: title.startDate?.year, title.isAdult,
            ).joinToString("\t") { it?.toString().orEmpty().replace(Regex("[\\t\\n]"), " ") }
        }

        fun read(text: String) = text.lines().mapNotNull { line ->
            val parts = line.split('\t').takeIf { it.size == 10 } ?: return@mapNotNull null
            val manga = parts[3] == "MANGA"
            FoundTitles(parts[0], parts[1].toLongOrNull() ?: 0, Media(
                anime = if (manga) null else Anime(seasonYear = parts[8].toIntOrNull()), manga = if (manga) Manga() else null,
                id = parts[2].toIntOrNull() ?: return@mapNotNull null, name = parts[4], nameRomaji = parts[4], userPreferredName = parts[4],
                cover = parts[5].ifEmpty { null }, banner = parts[6].ifEmpty { null }, format = parts[7].ifEmpty { null }, isAdult = parts[9].toBoolean(),
            ))
        }
    }
}
