package ani.dantotsu.others

import android.content.Context
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextPaint
import android.text.style.MetricAffectingSpan
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import ani.dantotsu.R
import com.google.android.material.color.MaterialColors
import java.text.NumberFormat

/*
 * Counts next to labels, no "·": that dot only separates two facts ("1,721h · 17%").
 * A passive total is muted ("Watching 73"); an active selection count stands out ("Filters 2").
 */

/** "Watching 73": the count in regular weight, 90% size, at 72% of the label's current colour, so it follows the selected state. */
fun Context.labelWithCount(label: CharSequence, count: Int): CharSequence =
    SpannableStringBuilder(label).append(' ').also { b ->
        val start = b.length
        b.append(NumberFormat.getIntegerInstance().format(count))
        b.setSpan(CountSpan(ResourcesCompat.getFont(this, R.font.poppins), 0.9f, mutedAlpha = 0.72f, color = null),
            start, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

/** "Filters 2": the count bold and in the accent colour, because it is something the user switched on. */
fun Context.labelWithActiveCount(label: CharSequence, count: Int): CharSequence =
    SpannableStringBuilder(label).append(' ').also { b ->
        val start = b.length
        b.append(NumberFormat.getIntegerInstance().format(count))
        val primary = MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, 0)
        b.setSpan(CountSpan(ResourcesCompat.getFont(this, R.font.poppins_bold), 1f, mutedAlpha = 1f, color = primary),
            start, b.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

private class CountSpan(
    private val typeface: Typeface?,
    private val scale: Float,
    private val mutedAlpha: Float,
    private val color: Int?,
) : MetricAffectingSpan() {
    override fun updateMeasureState(paint: TextPaint) = apply(paint)
    override fun updateDrawState(paint: TextPaint) {
        apply(paint)
        paint.color = color ?: ColorUtils.setAlphaComponent(paint.color, (android.graphics.Color.alpha(paint.color) * mutedAlpha).toInt())
    }

    private fun apply(paint: TextPaint) {
        typeface?.let { paint.typeface = it }
        paint.textSize *= scale
    }
}
