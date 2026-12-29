package ani.dantotsu.others

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.DragEvent
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import androidx.core.view.doOnNextLayout
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.core.widget.ImageViewCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.loadImage
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.color.MaterialColors
import com.google.android.material.imageview.ShapeableImageView
import kotlin.math.abs

/**
 * M3 Expressive floating navigation pill with Saikou's icon-to-text spring morph and horizontal
 * thumb-scrubbing. It holds the [NavTab]s the user picked, in their order, and the profile, always last.
 * Holding a tab lifts it to another place. A slot is the tab's ordinal, wherever it stands.
 *
 * ViewPager2 keeps the legacy 0=Anime, 1=Home, 2=Manga order (matching [PrefName.DefaultStartUpTab])
 * and adds 3=Search so Search runs embedded with the pill visible underneath.
 */
class ExpressiveNavPill @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private data class TabSlot(val container: View, val icon: ImageView, val label: TextView, val dot: View)

    private val indicator: View
    private val tabs: List<TabSlot>
    private val profileSlot: View
    private val avatarView: ShapeableImageView
    private val notifDot: View
    private val incognitoBadge: ImageView
    private val row: LinearLayout

    /** The slots in the bar from start to end, without the profile. */
    private var tabOrder: List<Int> = emptyList()
    private var moving: TabMove? = null
    /** The tab let go last: the others stay faded under it until it has slid away from them. */
    private var landing = NO_SLOT
    /** The tab dragged over the bar from the tiles; the highlight marks the place it takes. */
    private var dragged = NO_SLOT

    /** A tab held and pulled along. [places] are the positions there are, [shown] who would stand there if let go now. */
    private class TabMove(val slot: Int, val places: List<Float>, var shown: List<Int>) {
        /** Pulled out of the bar, which takes it out when let go. */
        var out = false
    }

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    /** [NO_SLOT] while the page on screen has no tab. */
    private var selectedSlot: Int = SLOT_HOME
    private var displayedSlot: Int = SLOT_HOME
    private var offlineMode: Boolean = false
    /** Tabs that can't be opened now: without internet, or without the account they need (the feed in rescue mode). */
    private var off: Set<NavTab> = emptySet()
    private var incognitoOn: Boolean = false
    private var hasAvatarPhoto: Boolean = false
    private var loadedAvatarUrl: String? = null
    private var indicatorSpring: SpringAnimation? = null
    private val tabSprings = arrayOfNulls<SpringAnimation>(NavTab.entries.size)

    private var downX = 0f
    private var downY = 0f
    private var scrubbing = false
    private var hoveredSlot = -1

    /**
     * For the picker in Settings: the tabs open nothing, they only move, go when pulled out of the bar and
     * come in when dropped on it (a drag with the [NavTab] as local state). Called after each change.
     */
    var onArranged: (() -> Unit)? = null
        set(value) {
            field = value
            setOnDragListener(if (value == null) null else OnDragListener { _, event -> onTabDragged(event) })
            // nothing is open in the picker, so no tab may look chosen
            if (value != null) selectSlot(NO_SLOT, animate = false, notify = false)
        }
    private val arranging get() = onArranged != null

    var onTabSelected: ((pagerIndex: Int) -> Unit)? = null
    var onTabReselected: ((pagerIndex: Int) -> Unit)? = null
    var onProfileClicked: (() -> Unit)? = null
    var onProfileLongClicked: (() -> Boolean)? = null

    init {
        LayoutInflater.from(context).inflate(R.layout.view_expressive_nav_pill, this, true)
        clipChildren = false
        clipToPadding = false
        val d = resources.displayMetrics.density
        elevation = 6f * d

        indicator = findViewById(R.id.navPillIndicator)
        row = findViewById(R.id.navPillRow)
        tabs = NavTab.entries.map { tab ->
            val view = LayoutInflater.from(context).inflate(R.layout.item_nav_tab, row, false)
            val name = context.getString(tab.label)
            view.contentDescription = name
            TabSlot(view, view.findViewById(R.id.navTabIcon), view.findViewById(R.id.navTabLabel), view.findViewById(R.id.navTabDot)).apply {
                icon.setImageResource(tab.icon)
                label.setText(tab.label)
            }
        }
        profileSlot = findViewById(R.id.navActionProfile)
        avatarView = findViewById(R.id.navProfileAvatar)
        notifDot = findViewById(R.id.navProfileNotifDot)
        incognitoBadge = findViewById(R.id.navProfileIncognitoBadge)

        applyThemeSurface(d)
        (tabs.map { it.container } + profileSlot).forEach {
            ExpressivePillHelper.squishOnPress(it)
            ExpressivePillHelper.showFocusAsPill(it)
        }

        tabs.forEachIndexed { slot, tab ->
            tab.container.setOnClickListener {
                if (isOff(slot)) return@setOnClickListener
                if (arranging) return@setOnClickListener popTap(tab.icon)
                ViewCompat.performHapticFeedback(tab.container, HapticFeedbackConstantsCompat.CLOCK_TICK)
                if (selectedSlot == slot) {
                    popTap(tab.label)
                    onTabReselected?.invoke(pagerForSlot(slot))
                } else {
                    selectSlot(slot, animate = true, notify = true)
                }
            }
            tab.container.setOnLongClickListener { beginMove(slot) }
            // one that is off opens nothing but can still be moved, so only screen readers hear "disabled"
            ViewCompat.setAccessibilityDelegate(tab.container, object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.isEnabled = !isOff(slot)
                }
            })
            listOf(R.string.move_left to -1, R.string.move_right to 1).forEach { (label, by) ->
                ViewCompat.addAccessibilityAction(tab.container, context.getString(label)) { _, _ -> moveTab(slot, by) }
            }
        }
        profileSlot.setOnClickListener {
            ViewCompat.performHapticFeedback(profileSlot, HapticFeedbackConstantsCompat.CLOCK_TICK)
            popTap(avatarView)
            onProfileClicked?.invoke()
        }
        profileSlot.setOnLongClickListener {
            if (arranging) return@setOnLongClickListener false
            ViewCompat.performHapticFeedback(profileSlot, HapticFeedbackConstantsCompat.LONG_PRESS)
            popTap(avatarView)
            onProfileLongClicked?.invoke() ?: false
        }

        applyTabs()
        applyColors()
        applyTabStates(activeSlot = selectedSlot, animate = false)
        applyAvatarAppearance()
        doOnLayout { moveIndicatorToSlot(selectedSlot, animate = false) }
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                scrubbing = false
                hoveredSlot = -1
                // the sheet around the picker would follow a tab pulled down
                if (arranging && tabAt(ev.x) != null) parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                if (moving != null) {
                    updateMove(ev.x, ev.y)
                    return true
                }
                val dx = abs(ev.x - downX)
                val dy = abs(ev.y - downY)
                if (arranging) {
                    if (maxOf(dx, dy) > touchSlop) {
                        tabAt(downX)?.let(::beginMove)
                        return true
                    }
                } else if (!scrubbing && dx > touchSlop && dx > dy) {
                    beginScrub(ev.x)
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                scrubbing = false
                if (moving != null) {
                    endMove(commit = ev.actionMasked == MotionEvent.ACTION_UP)
                    return true
                }
            }
        }
        return super.onInterceptTouchEvent(ev)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (moving != null) {
            when (event.actionMasked) {
                MotionEvent.ACTION_MOVE -> updateMove(event.x, event.y)
                MotionEvent.ACTION_UP -> endMove(commit = true)
                MotionEvent.ACTION_CANCEL -> endMove(commit = false)
            }
            return true
        }
        if (!scrubbing) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> updateScrub(event.x)
            MotionEvent.ACTION_UP -> endScrub(commit = true)
            MotionEvent.ACTION_CANCEL -> endScrub(commit = false)
        }
        return true
    }

    private fun beginScrub(x: Float) {
        scrubbing = true
        parent?.requestDisallowInterceptTouchEvent(true)
        indicator.alpha = 1f
        barSlots().map(::viewOf).forEach { slot ->
            slot.isPressed = false
            slot.jumpDrawablesToCurrentState()
        }
        indicatorSpring?.cancel()
        ExpressivePillHelper.animateScrubIndicator(indicator, scrubbing = true, activeScaleX = 1.12f)
        updateScrub(x)
    }

    private fun updateScrub(x: Float) {
        val inBar = barSlots()
        val bounds = inBar.map { viewOf(it).left.toFloat() to viewOf(it).right.toFloat() }
        val centers = bounds.map { (left, right) -> (left + right) * 0.5f }
        val clampedCenter = x.coerceIn(centers.min(), centers.max())
        val indicatorCenterAtRest = indicator.left + indicator.width * 0.5f
        indicator.translationX = clampedCenter - indicatorCenterAtRest

        val slot = inBar[slotIndexForX(x, bounds)]
        if (slot != hoveredSlot) {
            hoveredSlot = slot
            ViewCompat.performHapticFeedback(this, HapticFeedbackConstantsCompat.CLOCK_TICK)
            val anim = animatorsEnabled(context)
            applyTabStates(activeSlot = if (slot in tabs.indices && !isOff(slot)) slot else NO_SLOT, animate = anim)
            setActionHover(avatarView, hovered = slot == SLOT_PROFILE, animate = anim)
        }
    }

    private fun endScrub(commit: Boolean) {
        scrubbing = false
        parent?.requestDisallowInterceptTouchEvent(false)
        val target = hoveredSlot
        hoveredSlot = -1

        val anim = animatorsEnabled(context)
        ExpressivePillHelper.animateScrubIndicator(indicator, scrubbing = false, animate = anim)
        setActionHover(avatarView, hovered = false, animate = anim)

        if (!commit) {
            applyTabStates(activeSlot = selectedSlot, animate = anim)
            moveIndicatorToSlot(selectedSlot, animate = anim)
            return
        }
        when {
            target in tabs.indices && !isOff(target) && NavTab.entries[target].available(context) -> {
                val changed = selectedSlot != target
                selectedSlot = target
                applyTabStates(activeSlot = target, animate = anim)
                moveIndicatorToSlot(target, animate = anim)
                if (changed) onTabSelected?.invoke(pagerForSlot(target))
            }
            target == SLOT_PROFILE -> {
                applyTabStates(activeSlot = selectedSlot, animate = anim)
                moveIndicatorToSlot(selectedSlot, animate = anim)
                onProfileClicked?.invoke()
            }
            else -> {
                applyTabStates(activeSlot = selectedSlot, animate = anim)
                moveIndicatorToSlot(selectedSlot, animate = anim)
            }
        }
    }

    private fun tabAt(x: Float): Int? = tabOrder.firstOrNull { x >= viewOf(it).left && x < viewOf(it).right }

    private fun barSlots() = tabOrder + SLOT_PROFILE

    private fun viewOf(slot: Int) = if (slot == SLOT_PROFILE) profileSlot else tabs[slot].container

    private fun isOff(slot: Int) = NavTab.entries[slot] in off

    /** Runs when a tab was held without sliding; sliding right away scrubs instead. The view gives the haptics. */
    private fun beginMove(slot: Int): Boolean {
        val shown = tabOrder
        if (scrubbing || shown.size < 2) return false
        moving = TabMove(slot, shown.map { tabs[it].container.left.toFloat() }, shown)
        parent?.requestDisallowInterceptTouchEvent(true)
        val tab = tabs[slot].container
        tab.isPressed = false
        tab.jumpDrawablesToCurrentState()
        tab.translationZ = resources.displayMetrics.density
        tabSprings[slot]?.cancel()
        lift(slot, lifted = true)
        return true
    }

    private fun updateMove(x: Float, y: Float) {
        val move = moving ?: return
        val tab = tabs[move.slot].container
        val left = (tab.left + x - downX).coerceIn(move.places.min(), move.places.max())
        tab.translationX = left - tab.left
        if (arranging && move.slot != SLOT_HOME) {
            // it stays in the bar until the finger leaves it
            tab.translationY = if (y < 0f) y else (y - height).coerceAtLeast(0f)
            val out = abs(tab.translationY) > OUT_DP * resources.displayMetrics.density
            if (out != move.out) ViewCompat.performHapticFeedback(this, HapticFeedbackConstantsCompat.CLOCK_TICK)
            move.out = out
        }
        if (move.slot == selectedSlot) indicatorFollowsTab()
        duckUnderHeldTab()

        val place = move.places.indices.minBy { abs(move.places[it] - left) }
        val shown = moved(move.shown, move.slot, place)
        if (shown == move.shown) return
        move.shown = shown
        ViewCompat.performHapticFeedback(this, HapticFeedbackConstantsCompat.CLOCK_TICK)
        shown.forEachIndexed { index, slot -> if (slot != move.slot) slideTab(slot, move.places[index]) }
    }

    private fun endMove(commit: Boolean) {
        val move = moving ?: return
        moving = null
        landing = if (move.out) NO_SLOT else move.slot
        duckUnderHeldTab()
        tabs[move.slot].container.translationY = 0f
        parent?.requestDisallowInterceptTouchEvent(false)
        val tab = tabs[move.slot].container
        tab.translationZ = 0f
        lift(move.slot, lifted = false)
        val shown = if (move.out) move.shown - move.slot else move.shown
        if (!commit || !saveShown(shown)) {
            tabOrder.forEachIndexed { index, slot -> slideTab(slot, move.places[index]) }
        }
    }

    /** For screen readers, which can't pull a tab along. */
    private fun moveTab(slot: Int, by: Int): Boolean {
        val place = tabOrder.indexOf(slot) + by
        return place in tabOrder.indices && saveShown(moved(tabOrder, slot, place))
    }

    /** False when [shown] is the order there already is. */
    private fun saveShown(shown: List<Int>): Boolean {
        if (shown == tabOrder) return false
        NavTab.save(shown.map(NavTab.entries::get))
        showOrder(shown)
        onArranged?.invoke()
        return true
    }

    /** The tabs change places in the layout and slide there from where they were seen last. */
    private fun showOrder(shown: List<Int>) {
        val added = shown - tabOrder.toSet()
        // on the screen: the bar gets narrower or wider around its middle
        val seenAt = tabs.map { left + it.container.left + it.container.translationX }
        if (!applyTabOrder(shown)) return
        fitWidth()
        row.doOnNextLayout {
            if (tabOrder != shown) return@doOnNextLayout // changed again since
            // the bar itself changes its width at once, so nothing may start outside of it
            val places = shown.map { tabs[it].container.left.toFloat() } // right to left in RTL
            val room = places.min()..places.max()
            shown.forEach { slot ->
                val tab = tabs[slot].container
                tabSprings[slot]?.cancel()
                if (slot in added) {
                    tab.translationX = 0f
                    popTap(tabs[slot].icon)
                    return@forEach
                }
                tab.translationX = (seenAt[slot] - left).coerceIn(room) - tab.left
                slideTab(slot, tab.left.toFloat())
            }
            if (dragged != NO_SLOT) moveIndicatorToSlot(dragged, animate = animatorsEnabled(context))
            else if (selectedSlot != NO_SLOT) indicatorFollowsTab()
            duckUnderHeldTab()
        }
    }

    private fun markDragged(slot: Int) {
        if (dragged == slot) return
        dragged = slot
        // a tab that comes in only has its place after the next layout, see showOrder
        if (slot == NO_SLOT || !row.isLayoutRequested) moveIndicatorToSlot(if (slot == NO_SLOT) selectedSlot else slot, animate = false)
    }

    /** A tab from the tiles under the bar: it already stands where it would land while it is over the bar. */
    private fun onTabDragged(event: DragEvent): Boolean {
        val tab = event.localState as? NavTab ?: return false
        when (event.action) {
            DragEvent.ACTION_DRAG_LOCATION, DragEvent.ACTION_DROP -> {
                val bounds = tabOrder.map { viewOf(it).left.toFloat() to viewOf(it).right.toFloat() }
                val shown = NavTab.placed(NavTab.shown(), tab, slotIndexForX(event.x, bounds)).map { it.ordinal }
                if (shown != tabOrder) {
                    ViewCompat.performHapticFeedback(this, HapticFeedbackConstantsCompat.CLOCK_TICK)
                    showOrder(shown)
                }
                markDragged(tab.ordinal)
                if (event.action == DragEvent.ACTION_DROP) {
                    markDragged(NO_SLOT)
                    NavTab.save(shown.map(NavTab.entries::get))
                    onArranged?.invoke()
                }
            }
            // dropped somewhere else, or on its way there; after a drop this is the saved order already
            DragEvent.ACTION_DRAG_EXITED, DragEvent.ACTION_DRAG_ENDED -> {
                markDragged(NO_SLOT)
                showOrder(NavTab.shown().map { it.ordinal })
            }
        }
        return true
    }

    /** The held tab grows a little; the highlight grows with it when it is the selected one. */
    private fun lift(slot: Int, lifted: Boolean) {
        val animate = animatorsEnabled(context)
        setActionHover(tabs[slot].container, hovered = lifted, animate = animate)
        if (slot == selectedSlot) ExpressivePillHelper.animateScrubIndicator(indicator, scrubbing = lifted, animate = animate)
    }

    /** A spring keeps its speed when the held tab turns around and the others have to go back midway. */
    private fun slideTab(slot: Int, left: Float) {
        val tab = tabs[slot].container
        val target = left - tab.left
        if (!animatorsEnabled(context)) {
            tabSprings[slot]?.cancel()
            tab.translationX = target
            if (slot == selectedSlot) indicatorFollowsTab()
            duckUnderHeldTab()
            return
        }
        val spring = tabSprings[slot] ?: SpringAnimation(tab, DynamicAnimation.TRANSLATION_X).apply {
            spring = SpringForce().setDampingRatio(0.8f).setStiffness(380f)
            addUpdateListener { _, _, _ ->
                if (slot == selectedSlot && !scrubbing) indicatorFollowsTab()
                duckUnderHeldTab()
            }
            tabSprings[slot] = this
        }
        spring.animateToFinalPosition(target)
    }

    /** Back on its own place at once: one taken out halfway through a slide would come back beside it. */
    private fun settle(slot: Int) {
        tabSprings[slot]?.cancel()
        tabs[slot].container.translationX = 0f
        tabs[slot].container.translationY = 0f
    }

    /** Tabs fade while the held one passes over them, so two icons never show through each other. */
    private fun duckUnderHeldTab() {
        val held = (moving?.slot ?: landing.takeIf { it in tabOrder })?.let { tabs[it].container }
        tabs.forEachIndexed { slot, (tab) ->
            val apart = if (held == null || tab === held) 1f
            else abs((tab.left + tab.translationX) - (held.left + held.translationX)) / tab.width.coerceAtLeast(1)
            tab.alpha = restAlpha(slot) * if (tab === held && moving?.out == true) 0.5f else passedAlpha(apart)
        }
    }

    private fun indicatorFollowsTab() {
        val tab = tabs[selectedSlot].container
        indicatorSpring?.cancel()
        indicator.translationX = tab.left + tab.translationX - indicator.left
    }

    /** Fills the bar with the tabs of [order]; false when they already stand like that. */
    private fun applyTabOrder(order: List<Int> = NavTab.shown().map { it.ordinal }): Boolean {
        if (order == tabOrder) return false
        (tabOrder - order.toSet()).forEach { slot ->
            row.removeView(tabs[slot].container)
            settle(slot)
        }
        tabOrder = order
        val gap = (2 * resources.displayMetrics.density).toInt()
        order.forEachIndexed { place, slot ->
            val tab = tabs[slot].container
            row.removeView(tab)
            (tab.layoutParams as MarginLayoutParams).marginStart = if (place == 0) 0 else gap
            row.addView(tab, place)
        }
        return true
    }

    private fun setActionHover(view: View, hovered: Boolean, animate: Boolean) {
        val scale = if (hovered) 1.15f else 1f
        view.animate().cancel()
        if (!animate) {
            view.scaleX = scale
            view.scaleY = scale
        } else {
            view.animate()
                .scaleX(scale)
                .scaleY(scale)
                .setDuration(150L)
                .setInterpolator(OvershootInterpolator(1.4f))
                .start()
        }
    }

    private fun applyThemeSurface(d: Float) {
        val pillBg = ExpressivePillHelper.applyPillSurface(this, d)
        ExpressivePillHelper.applyIndicatorBackground(this, indicator, d)

        val badgeBg = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorTertiary
        )
        val badgeFg = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOnTertiary
        )
        incognitoBadge.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(badgeBg)
            setStroke((1.5f * d).toInt().coerceAtLeast(1), pillBg)
        }
        ImageViewCompat.setImageTintList(incognitoBadge, ColorStateList.valueOf(badgeFg))

        val errorColor = MaterialColors.getColor(
            this, androidx.appcompat.R.attr.colorError
        )
        listOf(notifDot, tabs[NavTab.NOTIFICATIONS.ordinal].dot).forEach { dot ->
            dot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(errorColor)
                setStroke((1.5f * d).toInt().coerceAtLeast(1), pillBg)
            }
        }
    }

    /** Opens a page (0 = Anime, 1 = Home, 2 = Manga, 3 = Search), also one without a tab ("Browse manga"). */
    fun selectTabAt(pagerIndex: Int, animate: Boolean = true) {
        val slot = slotForPager(pagerIndex)
        if (isOff(slot)) return
        selectSlot(slot, animate = animate, notify = false)
        onTabSelected?.invoke(pagerIndex)
    }

    /** Updates the highlighted slot without re-firing [onTabSelected]. */
    fun setSelectedPagerIndex(pagerIndex: Int, animate: Boolean = false) {
        selectSlot(slotForPager(pagerIndex), animate = animate, notify = false)
    }

    /** Shows the tabs as saved; goes home when the page on screen just lost its tab. */
    fun applyTabs() {
        if (!applyTabOrder()) return
        tabOrder.forEach(::settle)
        fitWidth()
        refreshAccount()
        if (selectedSlot != NO_SLOT && selectedSlot !in tabOrder) selectSlot(SLOT_HOME, animate = false, notify = true)
        else post { moveIndicatorToSlot(selectedSlot, animate = false) }
    }

    /** A small shake: no room for another tab. */
    fun refuse() {
        ViewCompat.performHapticFeedback(this, HapticFeedbackConstantsCompat.REJECT)
        if (!animatorsEnabled(context)) return
        SpringAnimation(this, DynamicAnimation.TRANSLATION_X, 0f).apply {
            spring.dampingRatio = 0.3f
            spring.stiffness = 800f
            setStartVelocity(600f * resources.displayMetrics.density)
            start()
        }
    }

    private fun fitWidth() {
        val width = (20 + 58 * barSlots().size) * resources.displayMetrics.density
        layoutParams = (layoutParams ?: return).apply { this.width = width.toInt() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        fitWidth()
    }

    private fun selectSlot(slot: Int, animate: Boolean, notify: Boolean) {
        if (notify && !NavTab.entries[slot].available(context)) return
        val target = if (slot in tabOrder) slot else NO_SLOT
        val shouldAnimate = animate && selectedSlot != target && isLaidOut && animatorsEnabled(context)
        selectedSlot = target
        applyTabStates(activeSlot = target, animate = shouldAnimate)
        if (isLaidOut) moveIndicatorToSlot(target, shouldAnimate)
        else doOnLayout { moveIndicatorToSlot(selectedSlot, animate = false) }
        if (notify) onTabSelected?.invoke(pagerForSlot(slot))
    }

    private fun moveIndicatorToSlot(slot: Int, animate: Boolean) {
        indicatorSpring?.cancel()
        val hidden = indicator.alpha == 0f
        indicator.alpha = if (slot == NO_SLOT) 0f else 1f
        if (slot == NO_SLOT) return
        val targetX = (tabs[slot].container.left - indicator.left).toFloat()
        if (!animate || hidden) {
            indicator.translationX = targetX
            return
        }
        indicatorSpring = SpringAnimation(indicator, DynamicAnimation.TRANSLATION_X, targetX).apply {
            spring.dampingRatio = 0.65f
            spring.stiffness = 420f
            start()
        }
    }

    private fun applyColors() {
        val activeText = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOnSecondaryContainer
        )
        val idleIcon = MaterialColors.getColor(
            this, com.google.android.material.R.attr.colorOnSurfaceVariant
        )
        tabs.forEach { tab ->
            ImageViewCompat.setImageTintList(tab.icon, ColorStateList.valueOf(idleIcon))
            tab.label.setTextColor(activeText)
        }
    }

    /** Saikou icon <-> bold label morph: active slot slides its icon up and springs its label in. */
    private fun applyTabStates(activeSlot: Int, animate: Boolean) {
        if (displayedSlot == activeSlot && animate) return
        displayedSlot = activeSlot
        val shift = 12f * resources.displayMetrics.density
        tabs.forEachIndexed { idx, tab ->
            ExpressivePillHelper.applySlotState(
                container = tab.container,
                icon = tab.icon,
                label = tab.label,
                selected = idx == activeSlot,
                shiftPx = shift,
                animate = animate,
            )
        }
    }

    private fun popTap(target: View) = ExpressivePillHelper.popTap(target, startScale = 0.84f, durationMs = 220L)

    private fun restAlpha(slot: Int) = if (isOff(slot)) 0.38f else 1f

    fun setOffline(offline: Boolean) {
        offlineMode = offline
        refreshAccount()
    }

    fun setIncognito(on: Boolean) {
        if (incognitoOn == on) return
        incognitoOn = on
        applyAvatarAppearance()
    }

    fun refreshAccount() {
        off = NavTab.entries.filterNot { it.opens(offlineMode) }.toSet()
        tabs.forEachIndexed { slot, tab ->
            tab.container.alpha = restAlpha(slot)
        }
        val rescue = PrefManager.getVal<Boolean>(PrefName.RescueMode)
        val signedIn = if (rescue) MAL.token != null else Anilist.token != null
        val avatarUrl = (if (rescue) MAL.avatar else Anilist.avatar).takeIf { signedIn }
        hasAvatarPhoto = !avatarUrl.isNullOrEmpty()
        if (hasAvatarPhoto) {
            if (avatarUrl != loadedAvatarUrl || avatarView.drawable == null) {
                loadedAvatarUrl = avatarUrl
                ImageViewCompat.setImageTintList(avatarView, null)
                avatarView.loadImage(avatarUrl)
            }
        } else {
            loadedAvatarUrl = null
        }
        val unread = !offlineMode && !rescue && Anilist.token != null &&
            Anilist.unreadNotificationCount > 0 &&
            PrefManager.getVal<Boolean>(PrefName.ShowNotificationRedDot) == true
        val bell = NavTab.NOTIFICATIONS.ordinal
        tabs[bell].dot.isVisible = unread
        notifDot.isVisible = unread && bell !in tabOrder
        applyAvatarAppearance()
    }

    private fun applyAvatarAppearance() {
        val d = resources.displayMetrics.density
        if (hasAvatarPhoto) {
            avatarView.setPadding((1f * d).toInt(), (1f * d).toInt(), (1f * d).toInt(), (1f * d).toInt())
            avatarView.strokeWidth = (if (incognitoOn) 1.5f else 1f) * d
            val ringAttr = if (incognitoOn) com.google.android.material.R.attr.colorTertiary
            else com.google.android.material.R.attr.colorOutlineVariant
            avatarView.strokeColor = ColorStateList.valueOf(MaterialColors.getColor(this, ringAttr))
            incognitoBadge.isVisible = incognitoOn
        } else {
            avatarView.setPadding((2f * d).toInt(), (2f * d).toInt(), (2f * d).toInt(), (2f * d).toInt())
            avatarView.strokeWidth = 0f
            avatarView.setImageResource(
                if (incognitoOn) R.drawable.ic_incognito_24 else R.drawable.ic_round_person_24
            )
            val iconAttr = if (incognitoOn) com.google.android.material.R.attr.colorTertiary
            else com.google.android.material.R.attr.colorOnSurfaceVariant
            ImageViewCompat.setImageTintList(avatarView, ColorStateList.valueOf(MaterialColors.getColor(this, iconAttr)))
            incognitoBadge.isVisible = false
        }
    }

    companion object {
        private const val NO_SLOT = -1

        /** How far below or above the bar a tab has to be to leave it. */
        private const val OUT_DP = 12f
        private val SLOT_HOME = NavTab.HOME.ordinal
        private val SLOT_PROFILE = NavTab.entries.size

        /** How visible a tab is with the held one [apart] tab widths away: gone when they would overlap. */
        internal fun passedAlpha(apart: Float): Float = ((apart - 0.5f) / 0.4f).coerceIn(0f, 1f)

        internal fun moved(order: List<Int>, slot: Int, place: Int): List<Int> =
            (order - slot).toMutableList().apply { add(place, slot) }

        /** Whether a page of the main screen (0 = Anime, 1 = Home, 2 = Manga, 3 = Search) has its tab. */
        fun isTabShown(pagerIndex: Int): Boolean = NavTab.ofPage(pagerIndex) in NavTab.shown()

        fun slotForPager(pagerIndex: Int): Int = NavTab.ofPage(pagerIndex).ordinal

        fun pagerForSlot(slot: Int): Int = NavTab.entries.getOrNull(slot)?.page ?: 1

        /** Nearest slot index for a horizontal touch position across [slotBounds] (left to right). */
        internal fun slotIndexForX(x: Float, slotBounds: List<Pair<Float, Float>>): Int {
            if (slotBounds.isEmpty()) return 0
            var best = 0
            var bestDist = Float.MAX_VALUE
            slotBounds.forEachIndexed { idx, (l, r) ->
                val center = (l + r) * 0.5f
                val dist = abs(x - center)
                if (dist < bestDist) {
                    bestDist = dist
                    best = idx
                }
            }
            return best
        }
    }
}
