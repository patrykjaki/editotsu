package ani.dantotsu.others

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.view.View
import androidx.annotation.DrawableRes
import androidx.core.content.ContextCompat
import ani.dantotsu.R
import com.google.android.material.chip.Chip

/**
 * Sets a dropdown chip's label with the arrow drawn after it. The arrow lives in the text, not in the
 * chip's close-icon slot, so the chip has one touch target and one ripple, like Google's own filter rows.
 * The plain label stays the content description. Sized like the Play Store's chips (measured): a 24dp
 * arrow, whose own whitespace makes the visible gaps about 15dp before it and 13dp after it.
 */
fun Chip.setDropdownText(label: CharSequence) =
    setTextWithIcon(label, R.drawable.ic_round_arrow_drop_down_24, sizeDp = 24, gapDp = 6)

/** The label with a close icon after it, for a chip that is one target: tapping anywhere clears it. */
fun Chip.setClearableText(label: CharSequence) =
    setTextWithIcon(label, R.drawable.ic_round_close_24, sizeDp = 18, gapDp = 8)

private fun Chip.setTextWithIcon(label: CharSequence, @DrawableRes iconRes: Int, sizeDp: Int, gapDp: Int) {
    val density = resources.displayMetrics.density
    val icon = ContextCompat.getDrawable(context, iconRes)!!.mutate()
    text = SpannableStringBuilder(label).append(
        "￼",
        TrailingIconSpan(icon, (sizeDp * density).toInt(), (gapDp * density).toInt()),
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
    )
    contentDescription = label
}

internal fun View.trailingIcon(): TrailingIconSpan? =
    ((this as? Chip)?.text as? Spanned)?.let { it.getSpans(0, it.length, TrailingIconSpan::class.java).firstOrNull() }

/** An icon after the label, drawn in the label's current colour so it follows the selected state. */
internal class TrailingIconSpan(private val icon: Drawable, val size: Int, private val gap: Int) : ReplacementSpan() {
    private val clip = Rect()
    /** How much of the icon there is yet, while its chip grows to make room for it. */
    var shown = 1f

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?) = gap + size

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        // never cut by a chip that is still narrower than its text
        val room = if (canvas.getClipBounds(clip)) clip.right - (x + gap) else size.toFloat()
        drawIcon(canvas, x + gap, (top + bottom) / 2f, (room / size).coerceIn(0f, shown), paint.color)
    }

    fun drawIcon(canvas: Canvas, x: Float, centerY: Float, scale: Float, color: Int) {
        if (scale == 0f) return
        icon.setBounds(0, 0, size, size)
        icon.setTint(color)
        // small, it would be a dot: it fades as it goes
        icon.alpha = (((scale - 0.2f) / 0.8f).coerceIn(0f, 1f) * 255).toInt()
        canvas.save()
        canvas.translate(x, centerY - size * scale / 2f)
        canvas.scale(scale, scale)
        icon.draw(canvas)
        canvas.restore()
    }
}
