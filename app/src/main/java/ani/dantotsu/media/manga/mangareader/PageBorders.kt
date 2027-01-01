package ani.dantotsu.media.manga.mangareader

/** What is left of a page without the plain paper, or black, around the drawing. */
object PageBorders {
    /** All four still belong to the drawing. */
    data class Edges(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val width get() = right - left + 1
        val height get() = bottom - top + 1
    }

    /** [threshold] is how far, from 0 to 255, the edge may be from pure white (or black, without [white]). A page of nothing else stays whole. */
    fun find(width: Int, height: Int, white: Boolean, threshold: Int, pixel: (x: Int, y: Int) -> Int): Edges {
        fun drawn(x: Int, y: Int): Boolean {
            val color = pixel(x, y)
            val sum = (color shr 16 and 0xFF) + (color shr 8 and 0xFF) + (color and 0xFF)
            return if (white) sum < (255 - threshold) * 3 else sum > threshold * 3
        }
        val whole = Edges(0, 0, width - 1, height - 1)
        val left = (0 until width).firstOrNull { x -> (0 until height).any { drawn(x, it) } } ?: return whole
        val right = (width - 1 downTo left).first { x -> (0 until height).any { drawn(x, it) } }
        val top = (0 until height).first { y -> (left..right).any { drawn(it, y) } }
        val bottom = (height - 1 downTo top).first { y -> (left..right).any { drawn(it, y) } }
        return Edges(left, top, right, bottom)
    }
}
