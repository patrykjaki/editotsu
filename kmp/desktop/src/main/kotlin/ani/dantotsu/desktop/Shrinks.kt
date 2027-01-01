package ani.dantotsu.desktop

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp

/** The smallest window in which everything has its usual size. In a smaller one all of it shrinks together, instead of being cut off at the edges. */
const val USUAL_WIDTH = 1180.0
const val USUAL_HEIGHT = 620.0

/** Smaller than this, words couldn't be read any more; from there on, pages only have less room. */
const val LEAST_SIZE = 0.76

/** How large things are in a window of this size, 1 for the usual size. MacChrome.swift counts the same for the system's parts. */
fun sizeIn(width: Double, height: Double) = minOf(width / USUAL_WIDTH, height / USUAL_HEIGHT).coerceIn(LEAST_SIZE, 1.0)

/** The density of the window itself, for what the system draws on a page. */
val LocalWindowDensity = compositionLocalOf<Density?> { null }

/** The page at the size that fits the window. */
@Composable
fun Shrinks(content: @Composable () -> Unit) {
    val window = LocalDensity.current
    val room = LocalWindowInfo.current.containerSize
    // On Linux only the page is ours, without the sidebar beside it.
    val beside = if (LocalHeaderAbove.current) SIDEBAR_WIDTH.value else 0f
    val size = if (room.width == 0 || room.height == 0) 1f else sizeIn(room.width / window.density.toDouble() + beside, room.height / window.density.toDouble()).toFloat()
    CompositionLocalProvider(
        LocalWindowDensity provides window,
        LocalDensity provides Density(window.density * size, window.fontScale),
        // The window's own buttons stay as large as they are.
        LocalTopRoom provides LocalTopRoom.current / size,
        content = content,
    )
}

/** How much larger than usual the page is. */
val LocalZoom = compositionLocalOf { 1f }

/** A pinch makes all of a page larger or smaller, as in a browser. Its margins stay, as they belong to the window around it. */
@Composable
fun Zooms(by: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    CompositionLocalProvider(
        LocalZoom provides by,
        LocalDensity provides Density(density.density * by, density.fontScale),
        LocalPageStart provides LocalPageStart.current / by,
        LocalTopRoom provides LocalTopRoom.current / by,
        content = content,
    )
}

/** Takes the zoom of the page back, for what lies over it. */
@Composable
fun Unzoomed(content: @Composable () -> Unit) = Zooms(1 / LocalZoom.current) { CompositionLocalProvider(LocalZoom provides 1f, content = content) }

/**
 * Columns as wide as they are on the whole page. Where a panel takes [taken] of it there are fewer of them, and not others: covers
 * that grow and shrink while it slides in look broken.
 */
class SteadyCells(private val least: Dp, private val taken: Dp) : GridCells {
    override fun Density.calculateCrossAxisCellSizes(availableSize: Int, spacing: Int): List<Int> {
        val (size, count) = steadyColumns(availableSize, taken.roundToPx(), least.roundToPx(), spacing)
        return List(count) { size }
    }

    override fun equals(other: Any?) = other is SteadyCells && other.least == least && other.taken == taken
    override fun hashCode() = least.hashCode() * 31 + taken.hashCode()
}

/** The width of a column and how many of them fit. */
fun steadyColumns(room: Int, taken: Int, least: Int, gap: Int): Pair<Int, Int> {
    val page = room + taken
    val usual = ((page + gap) / (least + gap)).coerceAtLeast(1)
    val size = (page - gap * (usual - 1)) / usual
    return size.coerceAtMost(room.coerceAtLeast(1)) to ((room + gap) / (size + gap)).coerceAtLeast(1)
}
