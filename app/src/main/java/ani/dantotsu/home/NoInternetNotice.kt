package ani.dantotsu.home

/**
 * When "No internet connection" is shown: once until there is internet again, and always when the
 * person asked for something new. Every page and request notices it, so without this it never stops.
 */
class NoInternetNotice {
    private val told = mutableSetOf<Boolean>()
    private var lastMs: Long? = null

    /** [withButton]: the main pages offer the offline pages, so theirs counts on its own. */
    @Synchronized
    fun due(asked: Boolean, withButton: Boolean, nowMs: Long): Boolean {
        val justShown = lastMs?.let { nowMs - it < SAME_MS } == true
        if (if (asked) justShown && withButton in told else withButton in told) return false
        told += withButton
        lastMs = nowMs
        return true
    }

    /** The person is on the offline pages and knows. */
    @Synchronized
    fun known() {
        told += listOf(true, false)
    }

    @Synchronized
    fun online() {
        told.clear()
        lastMs = null
    }

    private companion object {
        /** One pull down is noticed by several requests. */
        const val SAME_MS = 4_000L
    }
}
