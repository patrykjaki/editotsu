package ani.dantotsu.others

import android.animation.ArgbEvaluator
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.view.View
import android.widget.Switch
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import ani.dantotsu.databinding.ItemIconTileBinding
import com.google.android.material.color.MaterialColors

/** An on/off tile, an icon over a short word: the profile sheet's modes, the navigation bar's tabs. */
class IconTile(private val b: ItemIconTileBinding, @DrawableRes icon: Int, @StringRes label: Int, @StringRes name: Int) {
    val card get() = b.root
    var checked = false
        private set
    private var animator: ValueAnimator? = null

    init {
        b.iconTileIcon.setImageResource(icon)
        b.iconTileLabel.setText(label)
        card.contentDescription = card.context.getString(name)
        ViewCompat.setAccessibilityDelegate(card, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = Switch::class.java.name
                info.isCheckable = true
                info.isChecked = checked
            }
        })
    }

    fun cancelAnimation() = animator?.cancel()

    fun show(checked: Boolean, animate: Boolean) {
        this.checked = checked
        val d = card.resources.displayMetrics.density
        val targetRadius = (if (checked) ON_CORNER_DP else OFF_CORNER_DP) * d
        val targetBg = MaterialColors.getColor(
            card,
            if (checked) com.google.android.material.R.attr.colorSecondaryContainer
            else com.google.android.material.R.attr.colorSurfaceContainerHighest
        )
        val targetFg = MaterialColors.getColor(
            card,
            if (checked) com.google.android.material.R.attr.colorOnSecondaryContainer
            else com.google.android.material.R.attr.colorOnSurfaceVariant
        )

        animator?.cancel()
        if (!animate || !card.isLaidOut || !card.isShown) {
            card.radius = targetRadius
            card.setCardBackgroundColor(targetBg)
            b.iconTileIcon.imageTintList = ColorStateList.valueOf(targetFg)
            b.iconTileLabel.setTextColor(targetFg)
            return
        }

        val startRadius = card.radius
        val startBg = card.cardBackgroundColor.defaultColor
        val startFg = b.iconTileLabel.currentTextColor
        val blend = ArgbEvaluator()
        val spring = SpringInterpolator(damping = 0.6f, stiffness = 800f)
        animator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = spring.durationMs
            interpolator = spring
            addUpdateListener { anim ->
                val f = anim.animatedValue as Float
                val cf = f.coerceIn(0f, 1f)
                card.radius = (startRadius + (targetRadius - startRadius) * f).coerceAtLeast(0f)
                card.setCardBackgroundColor(blend.evaluate(cf, startBg, targetBg) as Int)
                val fg = blend.evaluate(cf, startFg, targetFg) as Int
                b.iconTileIcon.imageTintList = ColorStateList.valueOf(fg)
                b.iconTileLabel.setTextColor(fg)
            }
            start()
        }
    }

    private companion object {
        const val OFF_CORNER_DP = 28f
        const val ON_CORNER_DP = 16f
    }
}
