package ani.dantotsu.themes

import android.animation.ValueAnimator
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.ViewGroup
import android.view.animation.PathInterpolator
import androidx.core.animation.doOnEnd
import androidx.core.graphics.createBitmap
import androidx.core.view.doOnPreDraw
import ani.dantotsu.initActivity
import ani.dantotsu.others.animatorsEnabled
import ani.dantotsu.settings.SettingsActivity
import ani.dantotsu.settings.rows.SettingsScreenActivity
import java.util.WeakHashMap

/**
 * Applies a change to the look (theme, home sections, blur...) in place. Views read it when they are
 * inflated, so the page has to be made again; it is, under a picture
 * of its old self that fades out. The pages below follow once the fade is over, so going back (and its
 * preview) already shows the new theme.
 */
object ThemeSwitch {
    private const val SETTLE_MS = 200L
    private const val FADE_MS = 300L

    private val handler = Handler(Looper.getMainLooper())
    private var theme = 0
    private var pending: Runnable? = null
    private val fallback = Runnable { finish() }
    private val madeWith = WeakHashMap<Activity, Int>()

    private var picture: Bitmap? = null
    private var pictured: Class<*>? = null

    /** The control that was tapped finishes its own motion first. */
    fun apply(activity: Activity) {
        pending?.let(handler::removeCallbacks)
        val run = Runnable { if (gone(activity)) left() else capture(activity) }
        pending = run
        handler.postDelayed(run, SETTLE_MS)
    }

    /** A change none of the settings pages shows themselves: only the pages below are made again. */
    fun applyBelow(activity: Activity) {
        val before = theme++
        for ((page, made) in madeWith.entries.toList()) {
            val settings = page is SettingsScreenActivity || page is SettingsActivity
            if (settings && made == before || page === activity) madeWith[page] = theme
        }
        pages { it !is SettingsScreenActivity && it !is SettingsActivity }.forEach { it.recreate() }
    }

    private fun capture(activity: Activity) {
        val decor = activity.window.decorView
        if (!animatorsEnabled(activity) || decor.width == 0 || decor.height == 0) return switch(activity)
        val bitmap = createBitmap(decor.width, decor.height)
        try {
            PixelCopy.request(activity.window, bitmap, { result ->
                if (result == PixelCopy.SUCCESS) {
                    picture = bitmap
                    pictured = activity.javaClass
                }
                if (gone(activity)) left() else switch(activity)
            }, handler)
        } catch (_: IllegalArgumentException) { // the window has no surface (screen off, in the background)
            switch(activity)
        }
    }

    private fun gone(activity: Activity) = activity.isFinishing || activity.isDestroyed

    /** The page was closed before the switch: the ones below still need the new look. */
    private fun left() {
        theme++
        finish()
    }

    private fun switch(activity: Activity) {
        pending = null
        theme++
        initActivity(activity) // a night mode change makes every page again by itself
        activity.recreate()
        // no picture to fade, or a page that didn't come back
        handler.removeCallbacks(fallback)
        handler.postDelayed(fallback, 2000L)
    }

    private fun finish() {
        handler.removeCallbacks(fallback)
        pending = null
        picture = null
        pages { true }.forEach { it.recreate() }
    }

    private fun pages(which: (Activity) -> Boolean) = madeWith.entries
        .filter { (page, made) -> made != theme && !page.isFinishing && !page.isDestroyed && which(page) }
        .map { it.key }

    fun created(activity: Activity) {
        madeWith[activity] = theme
    }

    fun started(activity: Activity) {
        val old = picture ?: return
        if (activity.javaClass != pictured) return
        picture = null
        val decor = activity.window.decorView as ViewGroup
        val cover = BitmapDrawable(activity.resources, old)
        cover.setBounds(0, 0, old.width, old.height)
        decor.overlay.add(cover)
        decor.doOnPreDraw {
            it.post {
                ValueAnimator.ofInt(255, 0).apply {
                    duration = FADE_MS
                    interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
                    addUpdateListener { a -> cover.alpha = a.animatedValue as Int }
                    doOnEnd {
                        decor.overlay.remove(cover)
                        // a second switch that started meanwhile finishes by itself
                        if (pending == null && picture == null) finish()
                    }
                    start()
                }
            }
        }
    }
}
