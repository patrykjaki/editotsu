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
 * The number is drawn on the label's baseline, 6dp after it, and never changes the line's height
 * (the app's Poppins files have different metrics, so a font change inside a line lifts the label).
 */

/** "Watching 73": the number at 68% of the label's current colour, so it follows the selected state. */
fun Context.labelWithCount(label: CharSequence, count: Int): CharSequence = withCount(label, count, 0.68f)

/** "Filters 2": the number in a filled accent pill, because it is something the user switched on. */
fun Context.labelWithActiveCount(label: CharSequence, count: Int): CharSequence {
    val number = NumberFormat.getIntegerInstance().format(count)
    val density = resources.displayMetrics.density
    return SpannableStringBuilder(label).append(
        " $number",
        CountPillSpan(
            number, ResourcesCompat.getFont(this, R.font.poppins_semi_bold), density,
            MaterialColors.getColor(this, androidx.appcompat.R.attr.colorPrimary, 0),
            MaterialColors.getColor(this, com.google.android.material.R.attr.colorOnPrimary, 0),
            leadingGap = 6f * density,
        ),
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
    )
}

/** Icon-only active count pill matching [labelWithActiveCount] with no leading text gap. */
fun Context.activeCountPill(count: Int): CharSequence {
    val number = NumberFormat.getIntegerInstance().format(count)
    return SpannableStringBuilder(number).apply {
        setSpan(
            CountPillSpan(
                number, ResourcesCompat.getFont(this@activeCountPill, R.font.poppins_semi_bold), resources.displayMetrics.density,
                MaterialColors.getColor(this@activeCountPill, androidx.appcompat.R.attr.colorPrimary, 0),
                MaterialColors.getColor(this@activeCountPill, com.google.android.material.R.attr.colorOnPrimary, 0),
                leadingGap = 0f,
            ),
            0, number.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
        )
    }
}

private fun Context.withCount(label: CharSequence, count: Int, alpha: Float): CharSequence {
    val number = NumberFormat.getIntegerInstance().format(count)
    val gap = 6f * resources.displayMetrics.density
    return SpannableStringBuilder(label).append(
        " $number",
        CountSpan(number, ResourcesCompat.getFont(this, R.font.poppins_semi_bold), gap, alpha),
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE,
    )
}

private fun ReplacementSpan.keepLine(paint: Paint, fm: Paint.FontMetricsInt?) {
    val m = paint.fontMetricsInt
    fm?.ascent = m.ascent; fm?.descent = m.descent; fm?.top = m.top; fm?.bottom = m.bottom
}

private class CountPillSpan(
    private val number: String,
    private val typeface: Typeface?,
    private val density: Float,
    private val fill: Int,
    private val onFill: Int,
    private val leadingGap: Float = 6f * density,
) : ReplacementSpan() {
    private fun numberPaint(paint: Paint) = Paint(paint).also { p ->
        typeface?.let { p.typeface = it }
        p.textSize = paint.textSize * 0.8f
    }

    private fun pillWidth(paint: Paint) =
        maxOf(18f * density, numberPaint(paint).measureText(number) + 10f * density)

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        keepLine(paint, fm)
        return ceil(leadingGap + pillWidth(paint)).toInt()
    }

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val p = numberPaint(paint)
        val left = x + leadingGap
        val width = pillWidth(paint)
        // centred on the label's capitals, so the pill sits level with the text
        val caps = android.graphics.Rect().also { paint.getTextBounds("H", 0, 1, it) }
        val cy = y + caps.exactCenterY()
        val alpha = Color.alpha(paint.color) / 255f
        p.color = ColorUtils.setAlphaComponent(fill, (255 * alpha).toInt())
        canvas.drawRoundRect(left, cy - 9f * density, left + width, cy + 9f * density, 9f * density, 9f * density, p)
        p.color = ColorUtils.setAlphaComponent(onFill, (255 * alpha).toInt())
        val digit = android.graphics.Rect().also { p.getTextBounds("0", 0, 1, it) }
        canvas.drawText(number, left + (width - p.measureText(number)) / 2f, cy - digit.exactCenterY(), p)
    }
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
