package ani.dantotsu.media.anime.player

import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.TextViewCompat
import ani.dantotsu.R
import ani.dantotsu.others.DarkOverlay
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.card.MaterialCardView
import com.google.android.material.loadingindicator.LoadingIndicator

/**
 * Puts the chosen [PlayerLook] on the [controls], also while the player is open. The looks only add to
 * the plain controls, so this remembers those once, before anything touched them, and starts from there.
 */
class PlayerDress(private val controls: View) {
    private val plain: List<() -> Unit> = touched().map(::remember)
    private var worn: List<Any>? = null
    private var buttons: Set<String> = emptySet()

    /** Dresses the controls when a setting they show changed; true when it did. */
    fun wear(): Boolean {
        val shown = PrefManager.getVal<Set<String>>(PrefName.PlayerButtons)
        val chosen = listOf(PlayerLook.chosen(), shown, PrefManager.getVal<Boolean>(PrefName.PlayerButtonBackgrounds))
        if (chosen == worn) return false
        val first = worn == null
        worn = chosen
        PlayerLook.wearChosen()
        if (!first) plain.forEach { it() }
        // Later only what was switched: the others may be hidden because the episode has no use for them.
        PlayerButtons.apply(controls) { first || (it.name in shown) != (it.name in buttons) }
        buttons = shown

        val color = DarkOverlay.accent(controls.context)
        controls.findViewById<ExtendedTimeBar>(androidx.media3.ui.R.id.exo_progress).run {
            wavy = PlayerLook.worn.lively
            setPlayedColor(color)
            setScrubberColor(color)
        }
        if (PlayerLook.worn.lively) {
            LivelyControls.dress(controls)
            (controls.findViewById<View>(androidx.media3.ui.R.id.exo_buffering) as? LoadingIndicator)?.setIndicatorColor(color)
        }
        touched().filterIsInstance<ImageButton>().forEach { button ->
            (button.getTag(R.id.player_button_active) as? Boolean)?.let(button::showActive)
        }
        return true
    }

    private fun touched(): Set<View> = buildSet {
        fun one(id: Int) = controls.findViewById<View>(id)?.also(::add)
        fun all(id: Int) = one(id)?.let { addAll((it as ViewGroup).descendants) }
        listOf(R.id.exo_top_actions, R.id.exo_bottom_start, R.id.exo_bottom_end, R.id.exo_skip_timestamp).forEach(::all)
        (one(R.id.exo_center_cont) as? ViewGroup)?.children?.forEach { child ->
            add(child)
            (child as? ViewGroup)?.children?.let { addAll(it) }
        }
        listOf(
            R.id.exo_skip, R.id.exo_ep_sel, R.id.exo_episodes, R.id.exo_bottom_row, R.id.exo_timeline_cont, R.id.exo_skip_cont,
            R.id.exo_fast_forward, R.id.exo_fast_rewind, R.id.exo_fast_forward_text, R.id.exo_fast_forward_anim,
            R.id.exo_fast_rewind_anim, R.id.exo_prev_ep, R.id.exo_next_ep, R.id.exo_fast_forward_button,
            R.id.exo_fast_rewind_button, androidx.media3.ui.R.id.exo_buffering,
        ).forEach(::one)
    }

    /** Returns what puts [view] back as it is now. Whether it shows is not part of it, except for the look's own button. */
    private fun remember(view: View): () -> Unit {
        val steps = mutableListOf<() -> Unit>()
        val (left, top, right, bottom) = listOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
        if (view is MaterialCardView) {
            val fill = view.cardBackgroundColor
            val edge = view.strokeColorStateList
            val width = view.strokeWidth
            steps += { view.setCardBackgroundColor(fill); view.setStrokeColor(edge); view.strokeWidth = width }
        } else {
            val background = view.background
            val tint = view.backgroundTintList
            steps += { view.background = background; view.backgroundTintList = tint; view.setPadding(left, top, right, bottom) }
        }
        val press = view.stateListAnimator
        val (across, down) = view.scaleX to view.scaleY // the subtitle icon is a mirrored one
        steps += {
            view.stateListAnimator = press
            view.translationX = 0f
            view.scaleX = across
            view.scaleY = down
        }
        // Only where a look sets them: writing an end margin makes a view forget a horizontal one.
        if (view.id in LivelyControls.moved) (view.layoutParams as ViewGroup.MarginLayoutParams).let { now ->
            val end = now.marginEnd
            val below = now.bottomMargin
            steps += { view.updateLayoutParams<ViewGroup.MarginLayoutParams> { marginEnd = end; bottomMargin = below } }
        }
        if (view is ImageView) view.imageTintList.let { tint -> steps += { view.imageTintList = tint } }
        if (view is TextView) {
            val colors = view.textColors
            val icons = view.compoundDrawables
            val bounds = icons.map { it?.copyBounds() }
            val iconTint = TextViewCompat.getCompoundDrawableTintList(view)
            val gap = view.compoundDrawablePadding
            val height = view.minHeight
            val gravity = view.gravity
            steps += {
                view.setTextColor(colors)
                icons.forEachIndexed { i, icon -> bounds[i]?.let { icon?.bounds = it } }
                view.setCompoundDrawables(icons[0], icons[1], icons[2], icons[3])
                TextViewCompat.setCompoundDrawableTintList(view, iconTint)
                view.compoundDrawablePadding = gap
                view.minHeight = height
                view.gravity = gravity
            }
        }
        if (view is LoadingIndicator) view.indicatorColor.let { colors -> steps += { view.setIndicatorColor(*colors) } }
        if (view.id == R.id.exo_episodes) view.isVisible.let { shown -> steps += { view.isVisible = shown } }
        return { steps.forEach { it() } }
    }
}
