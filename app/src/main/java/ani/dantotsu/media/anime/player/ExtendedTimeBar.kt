package ani.dantotsu.media.anime.player

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.util.AttributeSet
import android.view.MotionEvent
import androidx.annotation.OptIn
import androidx.core.graphics.withSave
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.DefaultTimeBar
import androidx.media3.ui.TimeBar
import ani.dantotsu.others.WaveLine

/**
 * The player's seekbar. With [wavy] the played part is a wave that runs while the video plays, and
 * goes flat when it is paused or dragged, and the handle is an upright bar with a gap on either side;
 * the rest is drawn by [DefaultTimeBar].
 */
@OptIn(UnstableApi::class)
class ExtendedTimeBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : DefaultTimeBar(context, attrs) {
    private val wave = WaveLine(this, thicknessDp = 3f)
    private var isForceDisabled = false
    private var playedColor = Color.WHITE
    private var handleColor = Color.WHITE
    private val handlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shownPosition = 0L
    private var shownDuration = 0L
    private var scrubPosition: Long? = null

    /** The original flat line when false. */
    var wavy = false
        set(value) {
            field = value
            setPlayedColor(playedColor)
            setScrubberColor(handleColor)
            update()
        }

    var playing = false
        set(value) {
            field = value
            update()
        }

    init {
        addListener(object : TimeBar.OnScrubListener {
            override fun onScrubStart(timeBar: TimeBar, position: Long) = scrub(position)
            override fun onScrubMove(timeBar: TimeBar, position: Long) = scrub(position)
            override fun onScrubStop(timeBar: TimeBar, position: Long, canceled: Boolean) {
                if (!canceled) shownPosition = position
                scrub(null)
            }
        })
    }

    private fun scrub(to: Long?) {
        scrubPosition = to
        update()
        invalidate()
    }

    private fun update() {
        wave.waving = wavy && playing && scrubPosition == null
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        wave.onScreen = isVisible
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        wave.stop()
    }

    override fun setPlayedColor(playedColor: Int) {
        this.playedColor = playedColor
        wave.setColor(playedColor)
        super.setPlayedColor(if (wavy) Color.TRANSPARENT else playedColor)
    }

    override fun setScrubberColor(scrubberColor: Int) {
        handleColor = scrubberColor
        handlePaint.color = scrubberColor
        super.setScrubberColor(if (wavy) Color.TRANSPARENT else scrubberColor)
    }

    override fun setPosition(position: Long) {
        shownPosition = position
        super.setPosition(position)
    }

    override fun setDuration(duration: Long) {
        shownDuration = duration
        super.setDuration(duration)
    }

    override fun onDraw(canvas: Canvas) {
        if (!wavy || shownDuration <= 0L) {
            super.onDraw(canvas)
            return
        }
        val density = resources.displayMetrics.density
        // the same edges as DefaultTimeBar: half of its dragged handle on either side
        val inset = ((DEFAULT_SCRUBBER_DRAGGED_SIZE_DP * density + 0.5f).toInt() + 1) / 2
        val left = (paddingLeft + inset).toFloat()
        val right = (width - paddingRight - inset).toFloat()
        val at = left + (right - left) * playedShare(scrubPosition ?: shownPosition, shownDuration)
        val dragged = scrubPosition != null
        val halfWidth = (if (dragged) 1f else 2f) * density
        val halfHeight = height * (if (dragged) 0.5f else 0.42f)
        val middle = height / 2f
        val gap = halfWidth + HANDLE_GAP_DP * density

        canvas.withSave {
            clipOutRect(at - gap, 0f, at + gap, height.toFloat())
            super.onDraw(this)
        }
        wave.draw(canvas, left, at - gap, middle)
        canvas.drawRoundRect(
            at - halfWidth, middle - halfHeight, at + halfWidth, middle + halfHeight,
            halfWidth, halfWidth, handlePaint,
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean = !isForceDisabled && super.onTouchEvent(event)

    fun setForceDisabled(forceDisabled: Boolean) {
        isForceDisabled = forceDisabled
    }

    private companion object {
        const val HANDLE_GAP_DP = 4f
    }
}

internal fun playedShare(position: Long, duration: Long): Float =
    if (duration <= 0L) 0f else (position.toFloat() / duration).coerceIn(0f, 1f)
