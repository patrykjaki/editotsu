package ani.dantotsu.settings.saving

object HomeLayoutDefaults {
    const val CONTINUE_WATCHING = 0
    const val FAV_ANIME = 1
    const val WATCH_NEXT = 2
    const val CONTINUE_READING = 3
    const val FAV_MANGA = 4
    const val PLANNED_MANGA = 5
    const val RECOMMENDED = 6
    const val SOCIAL_FEEDS = 7
    const val PLANNED_ANIME = 8

    /** In layouts saved before Watch next, slot 2 was Planned Anime and slot 8 Missed Sequels. */
    private const val LEGACY_PLANNED_ANIME = 2
    private const val LEGACY_MISSING_SEQUELS = 8

    const val SECTION_COUNT = 9
    const val FIXED_INDEX = SOCIAL_FEEDS

    val DEFAULT_VISIBILITY: List<Boolean> = listOf(
        true,  // 0 Continue Watching
        false, // 1 Favourite Anime
        true,  // 2 Watch next
        true,  // 3 Continue Reading
        false, // 4 Favourite Manga
        false, // 5 Planned Manga
        true,  // 6 Recommended
        true,  // 7 Social Feeds (fixed at top)
        false, // 8 Planned Anime (off by default, like upstream)
    )

    /** What each row reads from the loaded or saved home page; Social feeds and Recommended load on their own. */
    private val DATA_KEYS = mapOf(
        CONTINUE_WATCHING to "currentAnime",
        FAV_ANIME to "favoriteAnime",
        WATCH_NEXT to "watchNext",
        CONTINUE_READING to "currentManga",
        FAV_MANGA to "favoriteManga",
        PLANNED_MANGA to "currentMangaPlanned",
        PLANNED_ANIME to "currentAnimePlanned",
    )

    /** The name of [row]'s titles in the loaded home page; null for the rows that load on their own. */
    fun keyOf(row: Int): String? = DATA_KEYS[row]

    /** Whether a home page saved with [keys] has every row of [visibility]: one saved before a row was turned on doesn't. */
    fun hasEveryRow(keys: Set<String>, visibility: List<Boolean>): Boolean =
        DATA_KEYS.all { (row, key) -> visibility.getOrNull(row) != true || key in keys }

    val DEFAULT_ORDER: List<Int> = listOf(0, 1, 2, 8, 3, 4, 5, 6)

    /**
     * Migrates a visibility list saved before Watch next (9 slots, slot 2 Planned Anime, slot 8
     * Missed Sequels): Watch next turns on, Planned Anime keeps the user's old toggle, Missed
     * Sequels is dropped.
     */
    fun migrateLegacyVisibility(saved: List<Boolean>): List<Boolean> {
        val out = MutableList(SECTION_COUNT) { idx ->
            saved.getOrElse(idx) { DEFAULT_VISIBILITY[idx] }
        }
        out[WATCH_NEXT] = true
        out[PLANNED_ANIME] = saved.getOrElse(LEGACY_PLANNED_ANIME) { DEFAULT_VISIBILITY[PLANNED_ANIME] }
        return out
    }

    /**
     * Normalizes visibility on read. Lists saved by 0.9.0-0.9.1 have 8 slots (no Planned Anime),
     * so missing slots take their defaults; longer lists are cut to [SECTION_COUNT].
     */
    fun normalizeVisibility(raw: List<Boolean>): List<Boolean> {
        if (raw.size == SECTION_COUNT) return raw
        return List(SECTION_COUNT) { idx ->
            raw.getOrElse(idx) { DEFAULT_VISIBILITY[idx] }
        }
    }

    /**
     * Migrates an order saved before Watch next: Watch next takes Planned Anime's place (or
     * Missed Sequels' place if Planned Anime was missing), and Missed Sequels is dropped.
     */
    fun migrateLegacyOrder(raw: List<Int>): List<Int> {
        if (raw.isEmpty()) return DEFAULT_ORDER
        val hasWatchNext = LEGACY_PLANNED_ANIME in raw
        val mapped = raw.mapNotNull { idx ->
            when {
                idx != LEGACY_MISSING_SEQUELS -> idx
                hasWatchNext -> null
                else -> WATCH_NEXT
            }
        }
        return normalizeOrder(mapped)
    }

    /** [order] as the row editor shows it: the rows on Home, then the hidden ones. */
    fun shownAndHidden(order: List<Int>, visibility: List<Boolean>): Pair<List<Int>, List<Int>> =
        order.partition { visibility.getOrElse(it) { false } }

    /** [order] with the sections of [visible] in that new order; the hidden ones keep their places. */
    fun reorderVisible(order: List<Int>, visible: List<Int>): List<Int> {
        val next = visible.iterator()
        return order.map { if (it in visible) next.next() else it }
    }

    /**
     * Normalizes the reorderable section order: every section except [FIXED_INDEX], each once,
     * in the user's relative order. Planned Anime, missing from 0.9.0-0.9.1 orders, goes right
     * after Watch next.
     */
    fun normalizeOrder(raw: List<Int>): List<Int> {
        if (raw.isEmpty()) return DEFAULT_ORDER
        val result = raw.filter { it in DEFAULT_ORDER }.distinct().toMutableList()
        if (PLANNED_ANIME !in result) {
            val after = result.indexOf(WATCH_NEXT)
            if (after >= 0) result.add(after + 1, PLANNED_ANIME) else result.add(PLANNED_ANIME)
        }
        DEFAULT_ORDER.filterNot { it in result }.forEach { result.add(it) }
        return result
    }
}
