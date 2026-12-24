package ani.dantotsu.others

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import ani.dantotsu.R
import java.text.NumberFormat
import kotlin.math.ceil

/*
 * Counts next to labels, no "·": that dot only separates two facts ("1,721h · 17%").
 * Every count looks the same, a total ("Watching 73") and a selection ("Filters 2"): no circle
 * around it, the filled chip already says that something is switched on.
 * The number is drawn on the label's baseline, 6dp after it, and never changes the line's height
 * (the app's Poppins files have different metrics, so a font change inside a line lifts the label).
 */

/** Light enough to step back, still 4.5:1 on every theme (EveryThemeTest). */
internal const val COUNT_ALPHA = 0.85f

/** "Watching 73": the number in regular weight and the label's own colour, a step lighter, so it follows the selected state. */
fun Context.labelWithCount(label: CharSequence, count: Int): CharSequence {
    val number = NumberFormat.getIntegerInstance().format(count)
    // an icon-only chip has no label to keep away from
    val gap = if (label.isEmpty()) 0f else 6f * resources.displayMetrics.density
    return SpannableStringBuilder(label).append(
        " $number",
        CountSpan(number, ResourcesCompat.getFont(this, R.font.poppins), gap, COUNT_ALPHA),
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
    )
}

/** [label], with its [count] when there is one; [spoken] is what a screen reader says instead of the bare number. */
fun TextView.showCount(label: CharSequence, count: Int, spoken: CharSequence? = null) {
    text = if (count > 0) context.labelWithCount(label, count) else label
    contentDescription = if (count > 0 && spoken != null) "$label, $spoken" else null
}

private fun ReplacementSpan.keepLine(paint: Paint, fm: Paint.FontMetricsInt?) {
    val m = paint.fontMetricsInt
    fm?.ascent = m.ascent; fm?.descent = m.descent; fm?.top = m.top; fm?.bottom = m.bottom
}

private class CountSpan(
    private val number: String,
    private val typeface: Typeface?,
    private val gap: Float,
    private val alpha: Float,
) : ReplacementSpan() {
    private fun numberPaint(paint: Paint) = Paint(paint).also { p ->
        typeface?.let { p.typeface = it }
        p.textSize = paint.textSize * 0.92f
        p.fontFeatureSettings = "tnum"
    }

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        keepLine(paint, fm)
        return ceil(gap + numberPaint(paint).measureText(number)).toInt()
    }

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val p = numberPaint(paint)
        p.color = ColorUtils.setAlphaComponent(paint.color, (Color.alpha(paint.color) * alpha).toInt())
        canvas.drawText(number, x + gap, y.toFloat(), p)
    }
}
