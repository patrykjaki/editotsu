package ani.dantotsu.others

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import ani.dantotsu.R
import com.google.android.material.color.MaterialColors
import java.text.NumberFormat
import kotlin.math.ceil

/*
 * Counts next to labels, no "·": that dot only separates two facts ("1,721h · 17%").
 * A passive total is muted ("Watching 73"); an active selection count stands out ("Filters 2").
 * The number is drawn on the label's baseline, 8dp after it, and never changes the line's height
 * (the app's Poppins files have different metrics, so a font change inside a line lifts the label).
 */

/** "Watching 73": the number at 72% of the label's current colour, so it follows the selected state. */
fun Context.labelWithCount(label: CharSequence, count: Int): CharSequence = withCount(label, count, 0.72f, null)

/** "Filters 2": the number in the accent colour, because it is something the user switched on. */
fun Context.labelWithActiveCount(label: CharSequence, count: Int): CharSequence =
    withCount(label, count, 1f, MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, 0))

private fun Context.withCount(label: CharSequence, count: Int, alpha: Float, color: Int?): CharSequence {
    val number = NumberFormat.getIntegerInstance().format(count)
    val gap = 8f * resources.displayMetrics.density
    return SpannableStringBuilder(label).append(
        " $number",
        CountSpan(number, ResourcesCompat.getFont(this, R.font.poppins_semi_bold), gap, alpha, color),
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
    )
}

private class CountSpan(
    private val number: String,
    private val typeface: Typeface?,
    private val gap: Float,
    private val alpha: Float,
    private val color: Int?,
) : ReplacementSpan() {
    private fun numberPaint(paint: Paint) = Paint(paint).also { p -> typeface?.let { p.typeface = it } }

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        paint.fontMetricsInt.let { m ->
            fm?.ascent = m.ascent; fm?.descent = m.descent; fm?.top = m.top; fm?.bottom = m.bottom
        }
        return ceil(gap + numberPaint(paint).measureText(number)).toInt()
    }

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val p = numberPaint(paint)
        p.color = color ?: ColorUtils.setAlphaComponent(paint.color, (Color.alpha(paint.color) * alpha).toInt())
        canvas.drawText(number, x + gap, y.toFloat(), p)
    }
}
