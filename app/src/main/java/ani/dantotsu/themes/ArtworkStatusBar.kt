package ani.dantotsu.themes

import android.app.Activity
import androidx.core.content.ContextCompat
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** Status bar of a page with a collapsing banner: light icons on the artwork, theme colours once it is gone. */
class ArtworkStatusBar(private val activity: Activity) {
    private var collapsed = false

    fun start() = apply(overArtwork = true)

    fun onScrolled(percentage: Int) {
        val nowCollapsed = percentage >= BANNER_GONE_AT
        if (nowCollapsed == collapsed) return
        collapsed = nowCollapsed
        apply(overArtwork = !collapsed)
    }

    private fun apply(overArtwork: Boolean) {
        activity.statusBarOverArtwork(overArtwork)
        if (PrefManager.getVal(PrefName.ImmersiveMode)) {
            activity.window.statusBarColor =
                ContextCompat.getColor(activity, if (overArtwork) R.color.transparent else R.color.nav_bg)
        }
    }

    private companion object {
        /** Scroll percentage at which the banner has left the status bar. */
        const val BANNER_GONE_AT = 90
    }
}
