package ani.dantotsu.others

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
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

/** An icon after the label, drawn in the label's current colour so it follows the selected state. */
private class TrailingIconSpan(private val icon: Drawable, private val size: Int, private val gap: Int) : ReplacementSpan() {
    private val clip = Rect()

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?) = gap + size

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        icon.setBounds(0, 0, size, size)
        icon.setTint(paint.color)
        // while the chip is still growing, the icon grows with the room there is and is never cut
        val room = if (canvas.getClipBounds(clip)) clip.right - (x + gap) else size.toFloat()
        val scale = (room / size).coerceIn(0f, 1f)
        if (scale == 0f) return
        canvas.save()
        canvas.translate(x + gap, (top + bottom - size * scale) / 2f)
        canvas.scale(scale, scale)
        icon.draw(canvas)
        canvas.restore()
    }
}
