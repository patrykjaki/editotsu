package ani.dantotsu.settings

/** When settings may ask for a donation: rarely, not in the first days, never twice close together, never on a recreate. */
object DonatePrompt {
    const val MIN_GAP_MS = 30L * 24 * 60 * 60 * 1000

    /** Someone new gets to know the app first. */
    const val FIRST_DAYS_MS = 14L * 24 * 60 * 60 * 1000

    /** [roll] is 0..99; about three visits in ten ask once the gap has passed. */
    fun shouldShow(nowMs: Long, installedMs: Long, lastShownMs: Long, roll: Int, recreated: Boolean): Boolean {
        if (recreated) return false
        if (nowMs - installedMs < FIRST_DAYS_MS) return false
        if (lastShownMs > 0L && nowMs - lastShownMs < MIN_GAP_MS) return false
        return roll > 69
    }
}
