package ani.dantotsu.media.anime.player

import android.view.View
import androidx.core.view.isVisible
import ani.dantotsu.others.ExpressivePillHelper

/** Shows a pill over the video (skip opening, hold speed), with a small bounce when it wasn't there yet. */
fun View.showPlayerPill() {
    if (isVisible) return
    isVisible = true
    if (PlayerLook.chosen().lively) ExpressivePillHelper.popTap(this, startScale = 0.7f, durationMs = 260L)
}
