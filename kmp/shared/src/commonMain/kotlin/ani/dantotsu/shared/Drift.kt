package ani.dantotsu.shared

import kotlin.math.PI
import kotlin.math.cos
import kotlin.random.Random

/**
 * The slow movement of a banner, with the numbers of the Android app's: from one part of the picture to another, each up to a third
 * closer than the whole, starting and ending softly.
 */
class Drift(private val turnMs: Long, private val random: Random = Random.Default) {
    /** [size] is how much of what would fit is seen; [x] and [y] are how far the part is from the left and the top, 0 to 1. */
    data class Part(val size: Float, val x: Float, val y: Float)

    private var from = Part(1f, 0.5f, 0.5f)
    private var to = next()
    private var gone = 0L

    /** What is seen after [ms] more. */
    fun on(ms: Long): Part {
        gone += ms
        if (gone >= turnMs) {
            from = to
            to = next()
            gone = 0
        }
        val way = ((1 - cos(PI * gone / turnMs)) / 2).toFloat()
        fun between(a: Float, b: Float) = a + (b - a) * way
        return Part(between(from.size, to.size), between(from.x, to.x), between(from.y, to.y))
    }

    private fun next() = Part(CLOSEST + (1 - CLOSEST) * random.nextFloat(), random.nextFloat(), random.nextFloat())

    companion object {
        const val CLOSEST = 0.75f

        /** [speed] is the app's setting for how long animations take. */
        fun turnMs(speed: Float) = (10_000 + 15_000 * speed).toLong()
    }
}
