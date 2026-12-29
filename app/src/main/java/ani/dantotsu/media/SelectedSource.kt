package ani.dantotsu.media

/**
 * A show's chosen source is kept by name next to its saved position. The
 * position points into the installed list, which shifts when extensions are
 * added, removed or reordered; the name does not.
 */
internal object SelectedSource {
    const val KEY = "SelectedSource-"

    /**
     * Local files are a source in the list, but no one can pick it for a title from AniList: it only
     * ends up first while no extension is installed, or under the old position of a removed one.
     */
    private const val LOCAL = "Local"
    private const val DOWNLOADED = "Downloaded"

    /**
     * Opening a title from Downloads or without internet shows its downloaded episodes. That is not a
     * choice for the title: the source it had must be there again next time.
     */
    fun isPassing(name: String?, picked: Boolean): Boolean = name == DOWNLOADED && !picked

    /** The chosen source is not in the list now, [shown] only stands in for it. */
    fun isAway(savedName: String?, shown: String?): Boolean = !isUnnamed(savedName) && savedName != shown

    /** Remembers Downloaded although nothing is left there and another source could be used. */
    fun isStale(savedName: String?, names: List<String>, hasDownloads: () -> Boolean): Boolean =
        savedName == DOWNLOADED && names.any { it != LOCAL && it != DOWNLOADED } && !hasDownloads()

    /** A name that is only missing from the list stays: some sources load later than others. */
    fun isUnnamed(savedName: String?): Boolean = savedName == null || savedName == LOCAL

    /** The position to use now: where [savedName] sits in [names], else the saved position; the first instead of Local. */
    fun resolve(savedName: String?, savedIndex: Int, names: List<String>): Int {
        val index = savedName?.let { names.indexOf(it) }?.takeIf { it >= 0 } ?: savedIndex
        return if (names.getOrNull(index) == LOCAL) 0 else index
    }

    /** The name to remember for [index], or null when the list cannot tell (not loaded, out of range) or it is Local. */
    fun nameFor(index: Int, names: List<String>, listReady: Boolean): String? =
        if (listReady) names.getOrNull(index)?.takeIf { it.isNotBlank() && it != LOCAL } else null
}
