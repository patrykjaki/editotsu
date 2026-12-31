package ani.dantotsu.media.anime.player

import android.animation.ObjectAnimator
import android.animation.StateListAnimator
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.InsetDrawable
import android.graphics.drawable.StateListDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.OvershootInterpolator
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import androidx.core.view.children
import androidx.core.view.descendants
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.widget.TextViewCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import ani.dantotsu.R
import ani.dantotsu.others.DarkOverlay
import ani.dantotsu.others.ExpressivePillHelper
import ani.dantotsu.others.animatorsEnabled
import ani.dantotsu.px
import com.google.android.material.card.MaterialCardView
import com.google.android.material.progressindicator.CircularProgressIndicator

/** What a [PlayerLook.lively] player adds to the controls. The other looks never come here. */
object LivelyControls {
    private const val PILL = 0x99141416.toInt()
    private const val TEXT_PILL = 0xB8141416.toInt() // these show over the bare picture
    private const val PILL_EDGE = 0x33FFFFFF

    /** What [iconPills] gives other margins. */
    val moved = setOf(R.id.exo_top_actions, R.id.exo_bottom_row, R.id.exo_timeline_cont, R.id.exo_skip_cont, R.id.exo_skip_timestamp)

    /** Dresses the freshly inflated controls. */
    fun dress(player: View) {
        val accent = DarkOverlay.accent(player.context)
        iconPills(player)
        centreButtons(player, accent)

        player.findViewById<MaterialCardView>(R.id.exo_skip)?.run {
            strokeColor = accent
            strokeWidth = 1.5f.px
            ExpressivePillHelper.squishOnPress(this)
        }
        // An opening or ending is playing: the one moment this button is what you want.
        player.findViewById<MaterialCardView>(R.id.exo_skip_timestamp)?.run {
            val onAccent = DarkOverlay.onAccent(context)
            setCardBackgroundColor(accent)
            strokeWidth = 0
            descendants.forEach {
                when (it) {
                    is TextView -> it.setTextColor(onAccent)
                    is ImageView -> it.imageTintList = ColorStateList.valueOf(onAccent)
                }
            }
            ExpressivePillHelper.squishOnPress(this)
        }

        player.findViewById<MaterialCardView>(R.id.exo_up_next)?.run {
            strokeColor = accent
            strokeWidth = 1.5f.px
            findViewById<CircularProgressIndicator>(R.id.exo_up_next_ring).setIndicatorColor(accent)
            ExpressivePillHelper.squishOnPress(this)
        }

        seekPill(player.findViewById(R.id.exo_fast_rewind_anim), forward = false)
        seekPill(player.findViewById(R.id.exo_fast_forward_anim), forward = true)
        for (id in listOf(R.id.exo_fast_forward_text, R.id.exo_fast_forward_anim, R.id.exo_fast_rewind_anim)) {
            player.findViewById<TextView>(id)?.run {
                background = pill(TEXT_PILL, accent, 22f)
                TextViewCompat.setCompoundDrawableTintList(this, ColorStateList.valueOf(accent))
            }
        }
        val glow = ColorUtils.setAlphaComponent(accent, 0x24)
        for (id in listOf(R.id.exo_fast_forward, R.id.exo_fast_rewind)) {
            player.findViewById<MaterialCardView>(id)?.setCardBackgroundColor(glow)
        }
    }

    /** The double-tap badge as a 44dp pill like the others: the arrows go beside the number, on the side they point to. */
    private fun seekPill(badge: TextView?, forward: Boolean) = badge?.run {
        val arrows = compoundDrawables[1] ?: return@run
        arrows.setBounds(0, 0, 27f.px, 18f.px)
        if (forward) setCompoundDrawables(null, null, arrows, null) else setCompoundDrawables(arrows, null, null, null)
        compoundDrawablePadding = 8f.px
        minHeight = 44f.px
        gravity = Gravity.CENTER
        setPadding(16f.px, 0, 16f.px, 0)
    }

    /** One pill behind each group of icons. Without padding, a group with every button hidden leaves none behind. */
    private fun iconPills(player: View) {
        // The title draws the episode list's icon itself; here it is a button in the pill, and the title still opens it.
        val title = player.findViewById<View>(R.id.exo_ep_sel)
        player.findViewById<View>(R.id.exo_episodes)?.run {
            isVisible = PlayerButtons.EpisodeList.shown
            setOnClickListener { title.performClick() }
        }
        title?.run {
            background = null
            setPadding(0, 0, 8f.px, 0)
        }
        for (id in listOf(R.id.exo_top_actions, R.id.exo_bottom_start, R.id.exo_bottom_end)) {
            player.findViewById<ViewGroup>(id)?.run {
                background = InsetDrawable(pill(PILL, PILL_EDGE, 22f), 0, 2f.px, 0, 2f.px)
                setPadding(0, 0, 0, 0) // the inset would become padding and make the pill taller
                children.forEach(ExpressivePillHelper::squishOnPress)
            }
        }
        // The pills need air: off the screen edge, and clear of the seekbar and its handle. All of them end on one line at the right.
        player.margins(R.id.exo_top_actions) { bottomMargin = 0 }
        player.margins(R.id.exo_bottom_row) { bottomMargin = 4f.px; marginEnd = 8f.px }
        player.margins(R.id.exo_timeline_cont) { bottomMargin = 54f.px }
        player.margins(R.id.exo_skip_cont) { bottomMargin = 34f.px; marginEnd = 8f.px }
        player.margins(R.id.exo_up_next) { marginEnd = 8f.px }
        player.margins(R.id.exo_skip_timestamp) { bottomMargin = 86f.px; marginEnd = 8f.px }
    }

    /** Previous and next stay bare; under the finger a soft shape shows and the icon leans the way it goes. */
    private fun centreButtons(player: View, @ColorInt accent: Int) {
        val directions = mapOf(
            R.id.exo_prev_ep to -1f, R.id.exo_fast_rewind_button to -1f,
            R.id.exo_fast_forward_button to 1f, R.id.exo_next_ep to 1f,
        )
        directions.forEach { (id, direction) ->
            player.findViewById<View>(id)?.run {
                val (left, top, right, bottom) = listOf(paddingLeft, paddingTop, paddingRight, paddingBottom)
                background = StateListDrawable().apply {
                    addState(
                        intArrayOf(android.R.attr.state_pressed),
                        InsetDrawable(pill(ColorUtils.setAlphaComponent(accent, 0x52), Color.TRANSPARENT, 16f), 6f.px),
                    )
                    addState(intArrayOf(), pill(Color.TRANSPARENT, Color.TRANSPARENT, 0f))
                    setEnterFadeDuration(90)
                    setExitFadeDuration(220)
                }
                setPadding(left, top, right, bottom)
                fun lean(to: Float, ms: Long) = ObjectAnimator.ofFloat(this, View.TRANSLATION_X, to).apply {
                    duration = ms
                    interpolator = OvershootInterpolator(2f)
                }
                stateListAnimator = StateListAnimator().apply {
                    addState(intArrayOf(android.R.attr.state_pressed), lean(direction * 4f.px, 120L))
                    addState(intArrayOf(), lean(0f, 280L))
                }
            }
        }
    }

    private fun pill(@ColorInt fill: Int, @ColorInt edge: Int, radiusDp: Float): Drawable = GradientDrawable().apply {
        cornerRadius = radiusDp.px.toFloat()
        setColor(fill)
        setStroke(1f.px, edge)
    }

    private fun View.margins(id: Int, change: ViewGroup.MarginLayoutParams.() -> Unit) {
        findViewById<View>(id)?.updateLayoutParams(change)
    }

    /** The bars spring in from their edges and the centre grows to its size. Returns what is moving. */
    fun enter(player: View): List<SpringAnimation> {
        if (!animatorsEnabled(player.context)) return emptyList()
        fun move(id: Int, property: DynamicAnimation.ViewProperty, from: Float, to: Float) =
            SpringAnimation(player.findViewById<View>(id), property, to).apply {
                spring.setStiffness(420f).setDampingRatio(0.65f)
                setStartValue(from)
                start()
            }
        return listOf(
            move(R.id.exo_top_cont, DynamicAnimation.TRANSLATION_Y, -32f.px.toFloat(), 0f),
            move(R.id.exo_bottom_cont, DynamicAnimation.TRANSLATION_Y, 32f.px.toFloat(), 0f),
            move(R.id.exo_timeline_cont, DynamicAnimation.TRANSLATION_Y, 32f.px.toFloat(), 0f),
            move(R.id.exo_center_cont, DynamicAnimation.SCALE_X, 0.8f, 1f),
            move(R.id.exo_center_cont, DynamicAnimation.SCALE_Y, 0.8f, 1f),
        )
    }

    /** The loader is over: the play button grows out of its size. */
    fun growFromLoader(play: View) = ExpressivePillHelper.popTap(play, startScale = 0.65f, durationMs = 320L)
}

/** Marks a button of the icon rows whose function is on; only the lively look shows it. */
fun ImageButton.showActive(on: Boolean) {
    setTag(R.id.player_button_active, on)
    if (!PlayerLook.worn.lively) return
    val accent = DarkOverlay.accent(context)
    backgroundTintList = null
    background = if (!on) null else InsetDrawable(
        GradientDrawable().apply {
            cornerRadius = 18f.px.toFloat()
            setColor(ColorUtils.setAlphaComponent(accent, 0x47))
        },
        6f.px,
    )
    imageTintList = ColorStateList.valueOf(if (on) accent else Color.WHITE)
}
