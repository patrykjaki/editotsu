package ani.dantotsu.others

import android.view.View
import androidx.core.view.isVisible
import ani.dantotsu.R
import com.google.android.material.progressindicator.BaseProgressIndicator
import com.google.android.material.progressindicator.LinearProgressIndicator

/**
 * The app's one look for something in progress (a song, a download): wavy and moving while it runs,
 * flat when it is paused, endless while [value] is null because the amount isn't known yet.
 */
fun BaseProgressIndicator<*>.showRunning(value: Int?, running: Boolean = true) {
    val endless = value == null
    if (isIndeterminate != endless) {
        // the library throws when a visible indicator turns endless
        val shown = isVisible
        if (shown) visibility = View.INVISIBLE
        isIndeterminate = endless
        if (shown) visibility = View.VISIBLE
    }
    val amplitude = if (!running) 0 else resources.getDimensionPixelSize(
        if (this is LinearProgressIndicator) R.dimen.progress_bar_wave else R.dimen.progress_ring_wave
    )
    if (waveAmplitude != amplitude) {
        waveAmplitude = amplitude
        waveSpeed = if (running) resources.getDimensionPixelSize(R.dimen.progress_wave_speed) else 0
    }
    if (value != null) setProgressCompat(value.coerceIn(0, max), true)
}
