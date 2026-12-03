package ani.dantotsu.others

import android.content.Context
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.core.view.NestedScrollingChild3
import androidx.core.view.NestedScrollingChildHelper
import androidx.core.view.NestedScrollingParent3
import androidx.core.view.NestedScrollingParentHelper
import androidx.core.view.ViewCompat
import androidx.core.view.isVisible
import kotlin.math.abs

/**
 * Pull-to-refresh container that lets Android's native overscroll stretch (EdgeEffect) provide
 * the drag feedback instead of a circular SwipeRefreshLayout wheel. Pulling past [triggerDistancePx]
 * while at the top gives a haptic tick and invokes the refresh listener on release, letting the
 * host screen show its SkeletonView cleanly.
 */
class OverscrollRefreshLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr), NestedScrollingParent3, NestedScrollingChild3 {

    private val parentHelper = NestedScrollingParentHelper(this)
    private val childHelper = NestedScrollingChildHelper(this)
    private val parentConsumed = IntArray(2)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val triggerDistancePx = TRIGGER_DISTANCE_DP * resources.displayMetrics.density

    private var onRefreshListener: (() -> Unit)? = null

    var isRefreshing: Boolean = false
        set(value) {
            field = value
            if (value) resetPull()
        }

    private var activePointerId = MotionEvent.INVALID_POINTER_ID
    private var downX = 0f
    private var downY = 0f
    private var lastY = 0f
    private var pullDistancePx = 0f
    private var trackingPull = false
    private var armed = false
    private var parentExpandedThisFrame = false

    init {
        isNestedScrollingEnabled = true
    }

    fun setOnRefreshListener(listener: (() -> Unit)?) {
        onRefreshListener = listener
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetPull()
                activePointerId = ev.getPointerId(0)
                downX = ev.x
                downY = ev.y
                lastY = ev.y
            }

            MotionEvent.ACTION_POINTER_DOWN -> {
                val index = ev.actionIndex
                activePointerId = ev.getPointerId(index)
                lastY = ev.getY(index)
            }

            MotionEvent.ACTION_POINTER_UP -> {
                val index = ev.actionIndex
                if (ev.getPointerId(index) == activePointerId) {
                    val nextIndex = if (index == 0) 1 else 0
                    if (nextIndex < ev.pointerCount) {
                        activePointerId = ev.getPointerId(nextIndex)
                        lastY = ev.getY(nextIndex)
                    }
                }
            }

            MotionEvent.ACTION_MOVE -> {
                parentExpandedThisFrame = false
                val handled = super.dispatchTouchEvent(ev)
                val idx = ev.findPointerIndex(activePointerId)
                if (idx >= 0) {
                    val x = ev.getX(idx)
                    val y = ev.getY(idx)
                    val dy = y - lastY
                    lastY = y

                    if (isEnabled && !isRefreshing) {
                        val atTop = !canChildScrollUp()
                        if (!atTop || parentExpandedThisFrame) {
                            resetPull()
                            downX = x
                            downY = y
                        } else {
                            val totalDy = y - downY
                            val totalDx = abs(x - downX)
                            if (!trackingPull && dy > 0f && totalDy > touchSlop && totalDy > totalDx) {
                                trackingPull = true
                            }
                            if (trackingPull) {
                                val nextPull = (pullDistancePx + dy).coerceAtLeast(0f)
                                val nextArmed = nextArmedState(
                                    currentlyArmed = armed,
                                    pullDistancePx = nextPull,
                                    triggerDistancePx = triggerDistancePx,
                                )
                                if (nextArmed && !armed) {
                                    performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                }
                                pullDistancePx = nextPull
                                armed = nextArmed
                            }
                        }
                    }
                    parentExpandedThisFrame = false
                }
                return handled
            }

            MotionEvent.ACTION_UP -> {
                val shouldRefresh = armed && isEnabled && !isRefreshing && !canChildScrollUp()
                resetPull()
                activePointerId = MotionEvent.INVALID_POINTER_ID
                val handled = super.dispatchTouchEvent(ev)
                if (shouldRefresh) {
                    isRefreshing = true
                    onRefreshListener?.invoke()
                }
                return handled
            }

            MotionEvent.ACTION_CANCEL -> {
                resetPull()
                activePointerId = MotionEvent.INVALID_POINTER_ID
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun resetPull() {
        pullDistancePx = 0f
        trackingPull = false
        armed = false
        parentExpandedThisFrame = false
    }

    private fun canChildScrollUp(): Boolean {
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

    // NestedScrollingParent3 — forward cleanly to outer CoordinatorLayout/AppBarLayout without
    // consuming remaining unconsumed scroll so the child renders Android's native overscroll stretch.

    override fun onStartNestedScroll(child: View, target: View, axes: Int, type: Int): Boolean {
        val vertical = (axes and ViewCompat.SCROLL_AXIS_VERTICAL) != 0
        if (vertical) {
            startNestedScroll(ViewCompat.SCROLL_AXIS_VERTICAL, type)
        }
        return vertical
    }

    override fun onNestedScrollAccepted(child: View, target: View, axes: Int, type: Int) {
        parentHelper.onNestedScrollAccepted(child, target, axes, type)
    }

    override fun onStopNestedScroll(target: View, type: Int) {
        parentHelper.onStopNestedScroll(target, type)
        stopNestedScroll(type)
    }

    override fun onNestedPreScroll(target: View, dx: Int, dy: Int, consumed: IntArray, type: Int) {
        parentConsumed[0] = 0
        parentConsumed[1] = 0
        if (dispatchNestedPreScroll(dx, dy, parentConsumed, null, type)) {
            consumed[0] += parentConsumed[0]
            consumed[1] += parentConsumed[1]
            if (parentConsumed[1] < 0) {
                parentExpandedThisFrame = true
                resetPull()
            }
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
        if (parentConsumed[1] < 0) {
            parentExpandedThisFrame = true
            resetPull()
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
        private const val TRIGGER_DISTANCE_DP = 96f
        private const val CANCEL_RATIO = 0.7f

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
