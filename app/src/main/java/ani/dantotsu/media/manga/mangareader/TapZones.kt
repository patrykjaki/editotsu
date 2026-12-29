package ani.dantotsu.media.manga.mangareader

import ani.dantotsu.settings.CurrentReaderSettings.Directions

/** Where a tap turns the page in the paged layout; elsewhere it shows the controls. Saved by position. */
enum class TapZones {
    /** A fifth of the screen on each side. */
    EDGES,

    /** A third of the screen on each side. */
    WIDE,

    /** A third on each side, both to the next page: for one hand. */
    BOTH_NEXT,
    OFF;

    companion object {
        operator fun get(value: Int) = entries.getOrNull(value)
    }
}

/** LEFT is one item back in the pager, RIGHT one on. */
enum class PressPos {
    LEFT, RIGHT, CENTER
}

fun tapZone(zones: TapZones, x: Int, y: Int, screenWidth: Int, direction: Directions): PressPos {
    if (zones == TapZones.OFF || y <= screenWidth / 5) return PressPos.CENTER // the top is for the controls
    val side = screenWidth / (if (zones == TapZones.EDGES) 5 else 3)
    val left = x < side
    if (!left && x <= screenWidth - side) return PressPos.CENTER
    return when {
        // Read upwards, the pager holds the pages last to first.
        zones == TapZones.BOTH_NEXT ->
            if (direction == Directions.BOTTOM_TO_TOP) PressPos.LEFT else PressPos.RIGHT
        left == (direction == Directions.RIGHT_TO_LEFT) -> PressPos.RIGHT
        else -> PressPos.LEFT
    }
}
