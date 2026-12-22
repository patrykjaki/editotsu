package ani.dantotsu.others

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.OvershootInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.doOnLayout
import androidx.core.view.doOnNextLayout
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
 * 5-slot M3 Expressive floating navigation pill with Saikou's icon-to-text spring morph
 * and horizontal thumb-scrubbing across all 5 slots:
 *   [ Anime | Manga | Home (center) | Search | Profile avatar ]
 * Holding a tab lifts it to another place; the profile always stays last.
 *
 * ViewPager2 keeps the legacy 0=Anime, 1=Home, 2=Manga order (matching [PrefName.DefaultStartUpTab])
 * and adds 3=Search so Search runs embedded with the pill visible underneath.
 */
class ExpressiveNavPill @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    private data class TabSlot(val container: View, val icon: ImageView, val label: TextView)

    private val indicator: View
    private val tabs: List<TabSlot>
    private val profileSlot: View
    private val avatarView: ShapeableImageView
    private val notifDot: View
    private val incognitoBadge: ImageView
    private val allSlots: List<View>
    private val row: LinearLayout

    /** The tabs without the profile from start to end, by slot; a hidden one keeps its place. */
    private var tabOrder: List<Int> = TABS
    private var moving: TabMove? = null

    /** A tab held and pulled along. [places] are the positions there are, [shown] who would stand there if let go now. */
    private class TabMove(val slot: Int, val places: List<Float>, var shown: List<Int>)

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private var selectedSlot: Int = SLOT_HOME
    private var displayedSlot: Int = SLOT_HOME
    private var offlineMode: Boolean = false
    private var incognitoOn: Boolean = false
    private var hasAvatarPhoto: Boolean = false
    private var loadedAvatarUrl: String? = null
    private var indicatorSpring: SpringAnimation? = null
    private val tabSprings = arrayOfNulls<SpringAnimation>(4)

    private var downX = 0f
    private var downY = 0f
    private var scrubbing = false
    private var hoveredSlot = -1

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
        tabs = listOf(
            TabSlot(findViewById(R.id.navTabAnimeSlot), findViewById(R.id.navTabAnime), findViewById(R.id.navTabAnimeLabel)),
            TabSlot(findViewById(R.id.navTabMangaSlot), findViewById(R.id.navTabManga), findViewById(R.id.navTabMangaLabel)),
            TabSlot(findViewById(R.id.navTabHomeSlot), findViewById(R.id.navTabHome), findViewById(R.id.navTabHomeLabel)),
            TabSlot(findViewById(R.id.navTabSearchSlot), findViewById(R.id.navTabSearch), findViewById(R.id.navTabSearchLabel)),
        )
        profileSlot = findViewById(R.id.navActionProfile)
        avatarView = findViewById(R.id.navProfileAvatar)
        notifDot = findViewById(R.id.navProfileNotifDot)
        incognitoBadge = findViewById(R.id.navProfileIncognitoBadge)
        allSlots = listOf(
            tabs[0].container,
            tabs[1].container,
            tabs[2].container,
            tabs[3].container,
            profileSlot,
        )

        applyThemeSurface(d)
        allSlots.forEach(ExpressivePillHelper::squishOnPress)

        tabs.forEachIndexed { slot, tab ->
            tab.container.setOnClickListener {
                if (slot == SLOT_SEARCH && offlineMode) return@setOnClickListener
                ViewCompat.performHapticFeedback(tab.container, HapticFeedbackConstantsCompat.CLOCK_TICK)
                if (selectedSlot == slot) {
                    popTap(tab.label)
                    onTabReselected?.invoke(pagerForSlot(slot))
                } else {
                    selectSlot(slot, animate = true, notify = true)
                }
            }
            tab.container.setOnLongClickListener { beginMove(slot) }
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
            ViewCompat.performHapticFeedback(profileSlot, HapticFeedbackConstantsCompat.LONG_PRESS)
            popTap(avatarView)
            onProfileLongClicked?.invoke() ?: false
        }

        applyVisibleTabs()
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
            }
            MotionEvent.ACTION_MOVE -> {
                if (moving != null) {
                    updateMove(ev.x)
                    return true
                }
                val dx = abs(ev.x - downX)
                val dy = abs(ev.y - downY)
                if (!scrubbing && dx > touchSlop && dx > dy) {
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
                MotionEvent.ACTION_MOVE -> updateMove(event.x)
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
        allSlots.forEach { slot ->
            slot.isPressed = false
            slot.jumpDrawablesToCurrentState()
        }
        indicatorSpring?.cancel()
        ExpressivePillHelper.animateScrubIndicator(indicator, scrubbing = true, activeScaleX = 1.12f)
        updateScrub(x)
    }

    private fun updateScrub(x: Float) {
        val centers = allSlots.filter { it.isVisible }.map { (it.left + it.right) * 0.5f }
        val clampedCenter = x.coerceIn(centers.min(), centers.max())
        val indicatorCenterAtRest = indicator.left + indicator.width * 0.5f
        indicator.translationX = clampedCenter - indicatorCenterAtRest

        val slot = allSlots.indices.filter { allSlots[it].isVisible }.let { shown ->
            shown[slotIndexForX(x, shown.map { allSlots[it].left.toFloat() to allSlots[it].right.toFloat() })]
        }
        if (slot != hoveredSlot) {
            hoveredSlot = slot
            ViewCompat.performHapticFeedback(this, HapticFeedbackConstantsCompat.CLOCK_TICK)
            val anim = animatorsEnabled(context)
            val activeTab = if (slot in 0..tabs.lastIndex && !(slot == SLOT_SEARCH && offlineMode)) slot else -1
            applyTabStates(activeSlot = activeTab, animate = anim)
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
            target in 0..tabs.lastIndex && !(target == SLOT_SEARCH && offlineMode) -> {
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

    private fun shownTabs() = tabOrder.filter { tabs[it].container.isVisible }

    /** Runs when a tab was held without sliding; sliding right away scrubs instead. The view gives the haptics. */
    private fun beginMove(slot: Int): Boolean {
        val shown = shownTabs()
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

    private fun updateMove(x: Float) {
        val move = moving ?: return
        val tab = tabs[move.slot].container
        val left = (tab.left + x - downX).coerceIn(move.places.min(), move.places.max())
        tab.translationX = left - tab.left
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
        duckUnderHeldTab()
        parent?.requestDisallowInterceptTouchEvent(false)
        val tab = tabs[move.slot].container
        tab.translationZ = 0f
        lift(move.slot, lifted = false)
        if (!commit || !saveShown(move.shown)) {
            shownTabs().forEachIndexed { index, slot -> slideTab(slot, move.places[index]) }
        }
    }

    /** For screen readers, which can't pull a tab along. */
    private fun moveTab(slot: Int, by: Int): Boolean {
        val shown = shownTabs()
        val place = shown.indexOf(slot) + by
        return place in shown.indices && saveShown(moved(shown, slot, place))
    }

    /** False when [shown] is the order there already is. */
    private fun saveShown(shown: List<Int>): Boolean {
        val order = withShown(tabOrder, shown)
        if (order == tabOrder) return false
        PrefManager.setVal(PrefName.TabOrder, order)
        // The tabs change places in the layout and slide there from where they were seen last.
        val seenAt = tabs.map { it.container.left + it.container.translationX }
        applyTabOrder(order)
        row.doOnNextLayout {
            shown.forEach { slot ->
                val tab = tabs[slot].container
                tabSprings[slot]?.cancel()
                tab.translationX = seenAt[slot] - tab.left
                slideTab(slot, tab.left.toFloat())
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

    /** Tabs fade while the held one passes over them, so two icons never show through each other. */
    private fun duckUnderHeldTab() {
        val held = moving?.let { tabs[it.slot].container }
        tabs.forEachIndexed { slot, (tab) ->
            val apart = if (held == null || tab === held) 1f
            else abs((tab.left + tab.translationX) - (held.left + held.translationX)) / tab.width.coerceAtLeast(1)
            tab.alpha = restAlpha(slot) * passedAlpha(apart)
        }
    }

    private fun indicatorFollowsTab() {
        val tab = tabs[selectedSlot].container
        indicatorSpring?.cancel()
        indicator.translationX = tab.left + tab.translationX - indicator.left
    }

    /** Puts the tabs in [order]; false when they already are. */
    private fun applyTabOrder(order: List<Int> = tabOrderOf(PrefManager.getVal(PrefName.TabOrder))): Boolean {
        if (order == tabOrder) return false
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
        notifDot.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(errorColor)
            setStroke((1.5f * d).toInt().coerceAtLeast(1), pillBg)
        }
    }

    /** Selects the tab matching ViewPager2 index (0 = Anime, 1 = Home, 2 = Manga, 3 = Search). */
    fun selectTabAt(pagerIndex: Int, animate: Boolean = true) {
        // A page whose tab is hidden can still be asked for ("Browse manga"): search finds both kinds.
        val hidden = !isTabShown(pagerIndex)
        val slot = if (!hidden) slotForPager(pagerIndex) else if (offlineMode) SLOT_HOME else SLOT_SEARCH
        selectSlot(slot, animate = animate, notify = true)
    }

    /** Updates the highlighted slot without re-firing [onTabSelected]. */
    fun setSelectedPagerIndex(pagerIndex: Int, animate: Boolean = false) {
        selectSlot(slotForPager(pagerIndex), animate = animate, notify = false)
    }

    /** Orders the tabs and hides the anime or manga one as set; goes home when the page on screen just lost its tab. */
    fun applyVisibleTabs() {
        if (applyTabOrder()) post { moveIndicatorToSlot(selectedSlot, animate = false) }
        val hidden = listOf(0, 2).filterNot(::isTabShown)
        if (tabs.indices.none { tabs[it].container.isVisible == (pagerForSlot(it) in hidden) }) return
        tabs.forEachIndexed { slot, tab -> tab.container.isVisible = pagerForSlot(slot) !in hidden }
        fitWidth()
        if (pagerForSlot(selectedSlot) in hidden) selectSlot(SLOT_HOME, animate = false, notify = true)
        else post { moveIndicatorToSlot(selectedSlot, animate = false) }
    }

    private fun fitWidth() {
        val width = (20 + 58 * allSlots.count { it.isVisible }) * resources.displayMetrics.density
        layoutParams = (layoutParams ?: return).apply { this.width = width.toInt() }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        fitWidth()
    }

    private fun selectSlot(slot: Int, animate: Boolean, notify: Boolean) {
        val clamped = slot.coerceIn(0, tabs.lastIndex)
        val changed = selectedSlot != clamped
        selectedSlot = clamped
        val shouldAnimate = animate && changed && isLaidOut && animatorsEnabled(context)
        applyTabStates(activeSlot = clamped, animate = shouldAnimate)
        if (isLaidOut) moveIndicatorToSlot(clamped, shouldAnimate)
        else doOnLayout { moveIndicatorToSlot(clamped, animate = false) }
        if (notify) onTabSelected?.invoke(pagerForSlot(clamped))
    }

    private fun moveIndicatorToSlot(slot: Int, animate: Boolean) {
        val targetView = tabs[slot].container
        val targetX = (targetView.left - indicator.left).toFloat()
        indicatorSpring?.cancel()
        if (!animate) {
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

    private fun restAlpha(slot: Int) = if (offlineMode && slot == SLOT_SEARCH) 0.38f else 1f

    fun setOffline(offline: Boolean) {
        offlineMode = offline
        val searchSlot = tabs[SLOT_SEARCH].container
        searchSlot.alpha = restAlpha(SLOT_SEARCH)
        searchSlot.isEnabled = !offline
        refreshAccount()
    }

    fun setIncognito(on: Boolean) {
        if (incognitoOn == on) return
        incognitoOn = on
        applyAvatarAppearance()
    }

    fun refreshAccount() {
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
        notifDot.isVisible = !offlineMode && !rescue && Anilist.token != null &&
            Anilist.unreadNotificationCount > 0 &&
            PrefManager.getVal<Boolean>(PrefName.ShowNotificationRedDot) == true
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
        const val SLOT_ANIME = 0
        const val SLOT_MANGA = 1
        const val SLOT_HOME = 2
        const val SLOT_SEARCH = 3
        const val SLOT_PROFILE = 4
        private val TABS = listOf(SLOT_ANIME, SLOT_MANGA, SLOT_HOME, SLOT_SEARCH)

        /** Every tab exactly once, whatever was saved. */
        internal fun tabOrderOf(saved: List<Int>): List<Int> = (saved.filter { it in TABS } + TABS).distinct()

        /** How visible a tab is with the held one [apart] tab widths away: gone when they would overlap. */
        internal fun passedAlpha(apart: Float): Float = ((apart - 0.5f) / 0.4f).coerceIn(0f, 1f)

        internal fun moved(order: List<Int>, slot: Int, place: Int): List<Int> =
            (order - slot).toMutableList().apply { add(place, slot) }

        /** [order] with its shown tabs rearranged like [shown]; the hidden ones stay where they are. */
        internal fun withShown(order: List<Int>, shown: List<Int>): List<Int> {
            val next = shown.iterator()
            return order.map { if (it in shown) next.next() else it }
        }

        /** Whether the anime (0) or manga (2) page has its tab; the other pages always do. */
        fun isTabShown(pagerIndex: Int, visibleTabs: Int = PrefManager.getVal(PrefName.VisibleTabs)): Boolean =
            when (pagerIndex) {
                0 -> visibleTabs != 2
                2 -> visibleTabs != 1
                else -> true
            }

        /** Maps ViewPager2 page index (0=Anime, 1=Home, 2=Manga, 3=Search) to pill slot. */
        fun slotForPager(pagerIndex: Int): Int = when (pagerIndex) {
            0 -> SLOT_ANIME
            2 -> SLOT_MANGA
            3 -> SLOT_SEARCH
            else -> SLOT_HOME
        }

        /** Maps pill slot (0=Anime, 1=Manga, 2=Home, 3=Search) back to ViewPager2 page index. */
        fun pagerForSlot(slot: Int): Int = when (slot) {
            SLOT_ANIME -> 0
            SLOT_MANGA -> 2
            SLOT_SEARCH -> 3
            else -> 1
        }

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
