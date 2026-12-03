package ani.dantotsu.others

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.core.view.NestedScrollingChild3
import androidx.core.view.NestedScrollingChildHelper
import androidx.core.view.NestedScrollingParent3
import androidx.core.view.NestedScrollingParentHelper
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import ani.dantotsu.getThemeColor
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pull-to-refresh container with Android-style elastic vertical stretch and a Material 3
 * extending pill bar at the top (no circular SwipeRefreshLayout spinner wheel). Pulling past
 * the threshold gives a haptic tick and either sweeps cleanly into the screen's SkeletonView on
 * release (default) or sweeps indeterminately while an in-place refresh runs
 * ([holdWhileRefreshing] = true).
 */
class OverscrollRefreshLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr), NestedScrollingParent3, NestedScrollingChild3 {

    private val parentHelper = NestedScrollingParentHelper(this)
    private val childHelper = NestedScrollingChildHelper(this)
    private val parentConsumed = IntArray(2)
    private val argbEvaluator = ArgbEvaluator()
    private val decelerate = DecelerateInterpolator()

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val triggerRawPx = TRIGGER_RAW_DP * density
    private val maxStretchOffsetPx = MAX_OFFSET_DP * density
    private val holdHeightPx = HOLD_HEIGHT_DP * density
    private val pillHeightPx = PILL_HEIGHT_DP * density
    private val minPillWidthPx = MIN_PILL_WIDTH_DP * density
    private val armedPillWidthPx = ARMED_PILL_WIDTH_DP * density

    private val mutedTint =
        context.getThemeColor(com.google.android.material.R.attr.colorOnSurfaceVariant)
    private val accentTint =
        context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)

    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = mutedTint
    }

    private var onRefreshListener: (() -> Unit)? = null
    private var onChildScrollUpCallback: ((OverscrollRefreshLayout, View?) -> Boolean)? = null

    /** Top inset (e.g. status bar / cutout) for edge-to-edge screens like Home, Anime, and Manga. */
    var topInsetPx: Int = 0

    /**
     * When true, keeps a subtle indeterminate extending bar at the top until [isRefreshing]
     * becomes false (for screens that refresh in-place without switching to a SkeletonView).
     */
    var holdWhileRefreshing: Boolean = false

    var isRefreshing: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!value) {
                stopSweep()
                if (currentOffsetPx > 0f || pillAlpha > 0f) {
                    animateToRest(sweepOut = false)
                }
            } else if (holdWhileRefreshing && currentOffsetPx <= 0f) {
                animateToHold()
            }
        }

    private var rawPullPx = 0f
    private var currentOffsetPx = 0f
    private var currentProgress = 0f
    private var pillAlpha = 0f
    private var pillWidthFactor = 0f
    private var pillHeightBonusPx = 0f
    private var sweepPhase = -1f
    private var armed = false
    private var nestedScrollActive = false

    private var settleAnimator: ValueAnimator? = null
    private var popAnimator: ValueAnimator? = null
    private var sweepAnimator: ValueAnimator? = null

    // Fallback direct-touch tracking when a drag starts on non-nested-scrolling space.
    private var directPointerId = MotionEvent.INVALID_POINTER_ID
    private var directDownX = 0f
    private var directDownY = 0f
    private var directLastY = 0f
    private var directDragging = false

    init {
        isNestedScrollingEnabled = true
        setWillNotDraw(false)
    }

    fun setOnRefreshListener(listener: (() -> Unit)?) {
        onRefreshListener = listener
    }

    fun setOnChildScrollUpCallback(callback: ((OverscrollRefreshLayout, View?) -> Boolean)?) {
        onChildScrollUpCallback = callback
    }

    private val effectiveMaxOffsetPx: Float
        get() = maxStretchOffsetPx + if (topInsetPx > 0) 12f * density else 0f

    private fun applyStretch(offsetPx: Float, progress: Float) {
        currentOffsetPx = offsetPx.coerceAtLeast(0f)
        currentProgress = progress.coerceAtLeast(0f)

        val stretchFraction = (currentOffsetPx / effectiveMaxOffsetPx).coerceIn(0f, 1f)
        val scaleY = stretchScaleY(stretchFraction)

        for (i in 0 until childCount) {
            val child = getChildAt(i)
            child.pivotX = child.width * 0.5f
            child.pivotY = 0f
            child.translationY = currentOffsetPx
            child.scaleY = scaleY
        }

        if (currentOffsetPx <= 0.5f && currentProgress <= 0f && sweepPhase < 0f) {
            pillAlpha = 0f
            pillWidthFactor = 0f
        } else if (sweepPhase < 0f) {
            pillAlpha = (currentProgress * 1.4f).coerceIn(0f, 1f)
            pillWidthFactor = currentProgress.coerceIn(0f, 1.35f)
            val tint = argbEvaluator.evaluate(
                currentProgress.coerceIn(0f, 1f),
                mutedTint,
                accentTint,
            ) as Int
            pillPaint.color = tint
        }
        invalidate()
    }

    private fun updateFromRawPull(newRawPullPx: Float) {
        rawPullPx = newRawPullPx.coerceAtLeast(0f)
        val offset = dampedOffset(rawPullPx, effectiveMaxOffsetPx)
        val progress = pullProgress(rawPullPx, triggerRawPx)

        val nextArmed = nextArmedState(armed, rawPullPx, triggerRawPx)
        if (nextArmed && !armed) {
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            playArmPop()
        }
        armed = nextArmed
        applyStretch(offset, progress)
    }

    private fun playArmPop() {
        popAnimator?.cancel()
        popAnimator = ValueAnimator.ofFloat(0f, 2.5f * density, 0f).apply {
            duration = POP_MS
            interpolator = decelerate
            addUpdateListener { anim ->
                pillHeightBonusPx = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun startSweep() {
        stopSweep()
        pillPaint.color = accentTint
        pillAlpha = 1f
        sweepAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = SWEEP_MS
            repeatCount = ValueAnimator.INFINITE
            addUpdateListener { anim ->
                sweepPhase = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopSweep() {
        sweepAnimator?.cancel()
        sweepAnimator = null
        sweepPhase = -1f
    }

    private fun animateToHold() {
        settleAnimator?.cancel()
        popAnimator?.cancel()
        pillHeightBonusPx = 0f
        val startOffset = currentOffsetPx
        val targetOffset = holdHeightPx
        settleAnimator = ValueAnimator.ofFloat(startOffset, targetOffset).apply {
            duration = SETTLE_MS
            interpolator = decelerate
            addUpdateListener { anim ->
                applyStretch(anim.animatedValue as Float, 1f)
            }
            start()
        }
        startSweep()
    }

    private fun animateToRest(sweepOut: Boolean) {
        settleAnimator?.cancel()
        popAnimator?.cancel()
        stopSweep()
        pillHeightBonusPx = 0f
        val startOffset = currentOffsetPx
        val startAlpha = pillAlpha
        val startWidthFactor = pillWidthFactor
        if (startOffset <= 0.5f && startAlpha <= 0.01f && !sweepOut) {
            applyStretch(0f, 0f)
            return
        }
        settleAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = if (sweepOut) SWEEP_OUT_MS else SETTLE_MS
            interpolator = decelerate
            addUpdateListener { anim ->
                val f = anim.animatedFraction
                val off = startOffset * (1f - f)
                val stretchFraction = (off / effectiveMaxOffsetPx).coerceIn(0f, 1f)
                val scaleY = stretchScaleY(stretchFraction)
                currentOffsetPx = off
                for (i in 0 until childCount) {
                    val child = getChildAt(i)
                    child.pivotX = child.width * 0.5f
                    child.pivotY = 0f
                    child.translationY = off
                    child.scaleY = scaleY
                }
                if (sweepOut) {
                    pillPaint.color = accentTint
                    pillWidthFactor = startWidthFactor + (3.2f - startWidthFactor) * f
                    pillAlpha = startAlpha * (1f - f)
                } else {
                    pillWidthFactor = startWidthFactor * (1f - f)
                    pillAlpha = startAlpha * (1f - f)
                }
                invalidate()
                if (f >= 1f) {
                    applyStretch(0f, 0f)
                }
            }
            start()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        if (pillAlpha <= 0.01f || width <= 0) return

        val h = pillHeightPx + pillHeightBonusPx
        val radius = h * 0.5f
        val cy = if (topInsetPx > 0) {
            topInsetPx + 10f * density + currentOffsetPx * 0.25f
        } else {
            (currentOffsetPx * 0.5f).coerceAtLeast(h + 6f * density)
        }
        pillPaint.alpha = (pillAlpha * 255f).roundToInt().coerceIn(0, 255)

        if (sweepPhase >= 0f) {
            val barW = width * 0.34f
            val travel = width + barW
            val left = -barW + travel * sweepPhase
            canvas.drawRoundRect(left, cy - radius, left + barW, cy + radius, radius, radius, pillPaint)
        } else {
            val pillW = pillWidthPx(
                progress = pillWidthFactor,
                minWidthPx = minPillWidthPx,
                armedWidthPx = armedPillWidthPx,
                maxWidthPx = width - 48f * density,
            )
            val halfW = pillW * 0.5f
            val cx = width * 0.5f
            canvas.drawRoundRect(cx - halfW, cy - radius, cx + halfW, cy + radius, radius, radius, pillPaint)
        }
    }

    private fun finishPull() {
        val shouldTrigger = armed && isEnabled && !isRefreshing
        rawPullPx = 0f
        armed = false
        if (shouldTrigger) {
            isRefreshing = true
            if (holdWhileRefreshing) {
                animateToHold()
            } else {
                animateToRest(sweepOut = true)
            }
            onRefreshListener?.invoke()
        } else if (currentOffsetPx > 0f || pillAlpha > 0f) {
            animateToRest(sweepOut = false)
        }
    }

    private fun cancelPull() {
        rawPullPx = 0f
        armed = false
        if ((currentOffsetPx > 0f || pillAlpha > 0f) && !(isRefreshing && holdWhileRefreshing)) {
            animateToRest(sweepOut = false)
        }
    }

    override fun onDetachedFromWindow() {
        settleAnimator?.cancel()
        popAnimator?.cancel()
        stopSweep()
        super.onDetachedFromWindow()
    }

    // Fallback direct touch handling when dragging on an empty/non-nested-scrolling area.

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        if (!isEnabled || isRefreshing || nestedScrollActive || canChildScrollUp()) {
            return false
        }
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                directPointerId = ev.getPointerId(0)
                directDownX = ev.x
                directDownY = ev.y
                directLastY = ev.y
                directDragging = false
            }

            MotionEvent.ACTION_MOVE -> {
                val idx = ev.findPointerIndex(directPointerId)
                if (idx >= 0) {
                    val dx = abs(ev.getX(idx) - directDownX)
                    val dy = ev.getY(idx) - directDownY
                    if (dy > touchSlop && dy > dx * 1.2f) {
                        directDragging = true
                        directLastY = ev.getY(idx)
                        settleAnimator?.cancel()
                        return true
                    }
                }
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                directPointerId = MotionEvent.INVALID_POINTER_ID
                directDragging = false
            }
        }
        return false
    }

    override fun onTouchEvent(ev: MotionEvent): Boolean {
        if (!isEnabled || isRefreshing) return false
        when (ev.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val idx = ev.findPointerIndex(directPointerId)
                if (idx >= 0) {
                    val y = ev.getY(idx)
                    val dy = y - directLastY
                    directLastY = y
                    if (directDragging) {
                        updateFromRawPull(rawPullPx + dy)
                        return true
                    }
                }
            }

            MotionEvent.ACTION_UP -> {
                directPointerId = MotionEvent.INVALID_POINTER_ID
                val wasDragging = directDragging
                directDragging = false
                if (wasDragging) {
                    finishPull()
                    return true
                }
            }

            MotionEvent.ACTION_CANCEL -> {
                directPointerId = MotionEvent.INVALID_POINTER_ID
                val wasDragging = directDragging
                directDragging = false
                if (wasDragging) {
                    cancelPull()
                    return true
                }
            }
        }
        return super.onTouchEvent(ev)
    }

    private fun canChildScrollUp(): Boolean {
        onChildScrollUpCallback?.let { cb ->
            return cb(this, getChildAt(0))
        }
        for (i in 0 until childCount) {
            if (canViewScrollUp(getChildAt(i))) return true
        }
        return false
    }

    private fun canViewScrollUp(view: View): Boolean {
        if (!view.isVisible) return false
        if (view.canScrollVertically(-1)) return true
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                if (canViewScrollUp(view.getChildAt(i))) return true
            }
        }
        return false
    }

    // NestedScrollingParent3 — consumes top touch overscroll to drive the elastic stretch and
    // extending M3 pill, forwarding all other scroll cleanly to outer CoordinatorLayout/AppBarLayout.

    override fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int): Boolean {
        val vertical = (axes and ViewCompat.SCROLL_AXIS_VERTICAL) != 0
        if (vertical) {
            startNestedScroll(ViewCompat.SCROLL_AXIS_VERTICAL, type)
        }
        return vertical
    }

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int, type: Int) {
        parentHelper.onNestedScrollAccepted(child, target, axes, type)
        if (type == ViewCompat.TYPE_TOUCH) {
            nestedScrollActive = true
            settleAnimator?.cancel()
            if (!isRefreshing) {
                rawPullPx = 0f
                armed = false
            }
        }
    }

    override fun onStopNestedScroll(target: View, type: Int) {
        parentHelper.onStopNestedScroll(target, type)
        stopNestedScroll(type)
        if (type == ViewCompat.TYPE_TOUCH) {
            nestedScrollActive = false
            if (rawPullPx > 0f) {
                finishPull()
            }
        }
    }

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray, type: Int) {
        var remainingDy = dy
        if (type == ViewCompat.TYPE_TOUCH && rawPullPx > 0f && remainingDy > 0) {
            val consume = min(remainingDy.toFloat(), rawPullPx)
            val consumeInt = consume.roundToInt()
            consumed[1] += consumeInt
            remainingDy -= consumeInt
            updateFromRawPull(rawPullPx - consume)
        }
        parentConsumed[0] = 0
        parentConsumed[1] = 0
        if (dispatchNestedPreScroll(dx, remainingDy, parentConsumed, null, type)) {
            consumed[0] += parentConsumed[0]
            consumed[1] += parentConsumed[1]
        }
    }

    override fun onNestedScroll(
        target: View,
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        type: Int,
        consumed: IntArray,
    ) {
        parentConsumed[0] = 0
        parentConsumed[1] = 0
        dispatchNestedScroll(
            dxConsumed,
            dyConsumed,
            dxUnconsumed,
            dyUnconsumed,
            null,
            type,
            parentConsumed,
        )
        consumed[0] += parentConsumed[0]
        consumed[1] += parentConsumed[1]

        val remainingUnconsumedY = dyUnconsumed - parentConsumed[1]
        if (type == ViewCompat.TYPE_TOUCH && isEnabled && !isRefreshing && remainingUnconsumedY < 0) {
            consumed[1] += remainingUnconsumedY
            settleAnimator?.cancel()
            updateFromRawPull(rawPullPx + (-remainingUnconsumedY))
        }
    }

    override fun onNestedScroll(
        target: View,
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        type: Int,
    ) {
        onNestedScroll(target, dxConsumed, dyConsumed, dxUnconsumed, dyUnconsumed, type, IntArray(2))
    }

    override fun onNestedPreFling(target: View, velocityX: Float, velocityY: Float): Boolean {
        return dispatchNestedPreFling(velocityX, velocityY)
    }

    override fun onNestedFling(
        target: View,
        velocityX: Float,
        velocityY: Float,
        consumed: Boolean,
    ): Boolean {
        return dispatchNestedFling(velocityX, velocityY, consumed)
    }

    override fun getNestedScrollAxes(): Int = parentHelper.nestedScrollAxes

    // NestedScrollingChild3

    override fun setNestedScrollingEnabled(enabled: Boolean) {
        childHelper.isNestedScrollingEnabled = enabled
    }

    override fun isNestedScrollingEnabled(): Boolean = childHelper.isNestedScrollingEnabled

    override fun startNestedScroll(axes: Int, type: Int): Boolean =
        childHelper.startNestedScroll(axes, type)

    override fun stopNestedScroll(type: Int) = childHelper.stopNestedScroll(type)

    override fun hasNestedScrollingParent(type: Int): Boolean =
        childHelper.hasNestedScrollingParent(type)

    override fun dispatchNestedPreScroll(
        dx: Int,
        dy: Int,
        consumed: IntArray?,
        offsetInWindow: IntArray?,
        type: Int,
    ): Boolean = childHelper.dispatchNestedPreScroll(dx, dy, consumed, offsetInWindow, type)

    override fun dispatchNestedScroll(
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        offsetInWindow: IntArray?,
        type: Int,
        consumed: IntArray,
    ) {
        childHelper.dispatchNestedScroll(
            dxConsumed,
            dyConsumed,
            dxUnconsumed,
            dyUnconsumed,
            offsetInWindow,
            type,
            consumed,
        )
    }

    override fun dispatchNestedScroll(
        dxConsumed: Int,
        dyConsumed: Int,
        dxUnconsumed: Int,
        dyUnconsumed: Int,
        offsetInWindow: IntArray?,
        type: Int,
    ): Boolean = childHelper.dispatchNestedScroll(
        dxConsumed,
        dyConsumed,
        dxUnconsumed,
        dyUnconsumed,
        offsetInWindow,
        type,
    )

    override fun dispatchNestedPreFling(velocityX: Float, velocityY: Float): Boolean =
        childHelper.dispatchNestedPreFling(velocityX, velocityY)

    override fun dispatchNestedFling(
        velocityX: Float,
        velocityY: Float,
        consumed: Boolean,
    ): Boolean = childHelper.dispatchNestedFling(velocityX, velocityY, consumed)

    companion object {
        private const val TRIGGER_RAW_DP = 104f
        private const val MAX_OFFSET_DP = 72f
        private const val HOLD_HEIGHT_DP = 28f
        private const val PILL_HEIGHT_DP = 5f
        private const val MIN_PILL_WIDTH_DP = 28f
        private const val ARMED_PILL_WIDTH_DP = 144f
        private const val MAX_SCALE_Y_DELTA = 0.055f
        private const val CANCEL_RATIO = 0.7f
        private const val POP_MS = 220L
        private const val SETTLE_MS = 220L
        private const val SWEEP_OUT_MS = 220L
        private const val SWEEP_MS = 950L

        internal fun dampedOffset(rawPullPx: Float, maxOffsetPx: Float): Float {
            if (rawPullPx <= 0f || maxOffsetPx <= 0f) return 0f
            return maxOffsetPx * (1f - exp(-rawPullPx / (maxOffsetPx * 1.9f)))
        }

        internal fun pullProgress(rawPullPx: Float, triggerRawPx: Float): Float {
            if (rawPullPx <= 0f || triggerRawPx <= 0f) return 0f
            return (rawPullPx / triggerRawPx).coerceIn(0f, 1.4f)
        }

        internal fun stretchScaleY(fraction: Float): Float {
            return 1f + MAX_SCALE_Y_DELTA * fraction.coerceIn(0f, 1f)
        }

        internal fun pillWidthPx(
            progress: Float,
            minWidthPx: Float,
            armedWidthPx: Float,
            maxWidthPx: Float,
        ): Float {
            val p = progress.coerceAtLeast(0f)
            val width = if (p <= 1f) {
                minWidthPx + (armedWidthPx - minWidthPx) * p
            } else {
                armedWidthPx + (maxWidthPx - armedWidthPx) * ((p - 1f) / 2.2f).coerceIn(0f, 1f)
            }
            return width.coerceIn(minWidthPx, maxWidthPx.coerceAtLeast(minWidthPx))
        }

        internal fun nextArmedState(
            currentlyArmed: Boolean,
            pullDistancePx: Float,
            triggerDistancePx: Float,
        ): Boolean = when {
            !currentlyArmed && pullDistancePx >= triggerDistancePx -> true
            currentlyArmed && pullDistancePx < triggerDistancePx * CANCEL_RATIO -> false
            else -> currentlyArmed
        }
    }
}
