package ani.dantotsu.profile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import androidx.core.graphics.ColorUtils
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import ani.dantotsu.profile.ChartBuilder.ChartEntry
import ani.dantotsu.profile.ChartBuilder.ChartSection
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Donut for part-of-a-whole stats (status, format, country) with the total in the centre and a legend
 * under it. One theme accent in tonal steps, like the other stats charts: no rainbow. Tapping a slice or
 * a legend row selects it and the centre shows that entry.
 */
internal class DonutChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : BaseStatsChartView(context, attrs, defStyleAttr) {

    private var entries: List<ChartEntry> = emptyList()
    private var total: Double = 0.0
    private var sweeps: FloatArray = FloatArray(0)
    private var starts: FloatArray = FloatArray(0)
    private var shareText: Array<String> = emptyArray()
    private var valueText: Array<String> = emptyArray()
    private var totalText: String = ""
    private var totalLabel: String = ""
    private var steps = STEPS

    private val ringSize = dp(168f)
    private val ringStroke = dp(22f)
    private val ringStrokeSelected = dp(28f)
    private val gapDegrees = 1.6f
    private val legendTop = dp(16f)
    private val legendRow = dp(40f)
    private val dotSize = dp(10f)

    private val slicePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.BUTT
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val selectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val centreValuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(24f)
        typeface = fontSemiBold ?: Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.CENTER
    }
    private val centreLabelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(12f)
        typeface = fontRegular ?: Typeface.DEFAULT
        textAlign = Paint.Align.CENTER
    }
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(13.5f)
        typeface = fontSemiBold ?: Typeface.DEFAULT_BOLD
    }
    private val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(12.5f)
        typeface = fontSemiBold ?: Typeface.DEFAULT_BOLD
        textAlign = Paint.Align.RIGHT
    }
    private val sharePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(11.5f)
        typeface = fontRegular ?: Typeface.DEFAULT
        textAlign = Paint.Align.RIGHT
    }
    private val arcRect = RectF()
    private val rowRect = RectF()

    init {
        resolveThemeColors()
    }

    override fun onColorsResolved() {
        // the faint tail steps vanish on a near-black card (dark, OLED); keep them above 3:1 there
        steps = if (ColorUtils.calculateLuminance(colorSurfaceCard) < 0.05) DARK_STEPS else STEPS
        selectionPaint.color = withAlpha(colorSelection, 0.72f)
        centreValuePaint.color = colorOnSurface
        centreLabelPaint.color = colorOnSurfaceVariant
        labelPaint.color = colorOnSurface
        valuePaint.color = colorOnSurface
        sharePaint.color = colorOnSurfaceVariant
    }

    /** Tonal step of the accent for slice [i]; the long tail shares the faintest step. */
    private fun sliceColor(i: Int): Int = withAlpha(colorPrimary, steps[min(i, steps.lastIndex)])

    fun bind(chartSection: ChartSection, selectedKey: String? = null) {
        section = chartSection
        entries = chartSection.entries.filter { it.value > 0.0 }
        total = entries.sumOf { it.value }
        val n = entries.size
        sweeps = FloatArray(n)
        starts = FloatArray(n)
        var angle = -90f
        entries.forEachIndexed { i, e ->
            val sweep = if (total > 0) (e.value / total * 360.0).toFloat() else 0f
            starts[i] = angle
            sweeps[i] = sweep
            angle += sweep
        }
        valueText = Array(n) {
            ChartBuilder.formatMetricValue(entries[it].value, chartSection.statType, chartSection.mediaType)
        }
        shareText = Array(n) {
            val pct = entries[it].sharePercent ?: if (total > 0) entries[it].value / total * 100.0 else 0.0
            if (pct > 0.0 && pct < 0.5) "<1%" else "${pct.roundToInt()}%"
        }
        totalText = ChartBuilder.formatMetricValue(total, chartSection.statType, chartSection.mediaType)
        totalLabel = context.getString(ani.dantotsu.R.string.total)
        selectedIndex = if (selectedKey == null) -1 else entries.indexOfFirst { it.key == selectedKey }
        contentDescription = buildString {
            append(chartSection.title).append(", ").append(totalText)
            entries.forEachIndexed { i, e -> append(", ${e.label} ${shareText[i]}") }
        }
        requestLayout()
        invalidate()
    }

    override fun visibleEntries(): List<ChartEntry> = entries

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val desired = paddingTop + ringSize + legendTop + entries.size * legendRow + paddingBottom
        setMeasuredDimension(width, resolveSize(desired.roundToInt(), heightMeasureSpec))
    }

    private fun ringCentreX() = width / 2f
    private fun ringCentreY() = paddingTop + ringSize / 2f
    private fun legendStartY() = paddingTop + ringSize + legendTop

    override fun hitTestIndex(x: Float, y: Float): Int {
        if (entries.isEmpty()) return -1
        if (y >= legendStartY()) {
            val i = ((y - legendStartY()) / legendRow).toInt()
            return if (i in entries.indices) i else -1
        }
        val dx = x - ringCentreX()
        val dy = y - ringCentreY()
        val r = hypot(dx, dy)
        val outer = ringSize / 2f
        if (r < outer - ringStrokeSelected - dp(8f) || r > outer + dp(8f)) return -1
        var deg = Math.toDegrees(atan2(dy, dx).toDouble()).toFloat()
        if (deg < -90f) deg += 360f
        for (i in entries.indices) {
            if (deg >= starts[i] && deg < starts[i] + sweeps[i]) return i
        }
        return -1
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (entries.isEmpty()) return
        val cx = ringCentreX()
        val cy = ringCentreY()
        val n = entries.size

        for (i in 0 until n) {
            val selected = i == selectedIndex
            val stroke = if (selected) ringStrokeSelected else ringStroke
            val radius = ringSize / 2f - ringStrokeSelected / 2f
            arcRect.set(cx - radius, cy - radius, cx + radius, cy + radius)
            slicePaint.strokeWidth = stroke
            slicePaint.color = sliceColor(i)
            val gap = if (n > 1 && sweeps[i] > gapDegrees * 2) gapDegrees else 0f
            canvas.drawArc(arcRect, starts[i] + gap / 2f, sweeps[i] - gap, false, slicePaint)
        }

        val sel = selectedIndex.takeIf { it in entries.indices }
        val bigText = if (sel != null) valueText[sel] else totalText
        val smallText = if (sel != null) entries[sel].label else totalLabel
        val maxCentre = ringSize - ringStrokeSelected * 2 - dp(12f)
        val big = TextUtils.ellipsize(bigText, centreValuePaint, maxCentre, TextUtils.TruncateAt.END)
        val small = TextUtils.ellipsize(smallText, centreLabelPaint, maxCentre, TextUtils.TruncateAt.END)
        canvas.drawText(big, 0, big.length, cx, cy + dp(2f), centreValuePaint)
        canvas.drawText(small, 0, small.length, cx, cy + dp(2f) + centreLabelPaint.fontSpacing, centreLabelPaint)

        val left = paddingLeft + dp(16f)
        val right = width - paddingRight - dp(16f)
        var top = legendStartY()
        for (i in 0 until n) {
            if (i == selectedIndex) {
                rowRect.set(left - dp(8f), top + dp(2f), right + dp(8f), top + legendRow - dp(2f))
                canvas.drawRoundRect(rowRect, dp(8f), dp(8f), selectionPaint)
            }
            val mid = top + legendRow / 2f
            dotPaint.color = sliceColor(i)
            canvas.drawCircle(left + dotSize / 2f, mid, dotSize / 2f, dotPaint)
            // fixed share column so the values line up whatever the percentage width
            val shareW = sharePaint.measureText("100%")
            val valueW = valuePaint.measureText(valueText[i])
            val textBase = mid - (labelPaint.descent() + labelPaint.ascent()) / 2f
            canvas.drawText(shareText[i], right, textBase, sharePaint)
            canvas.drawText(valueText[i], right - shareW - dp(12f), textBase, valuePaint)
            val labelMax = max(0f, right - shareW - valueW - dp(24f) - (left + dotSize + dp(12f)))
            val label = TextUtils.ellipsize(entries[i].label, labelPaint, labelMax, TextUtils.TruncateAt.END)
            canvas.drawText(label, 0, label.length, left + dotSize + dp(12f), textBase, labelPaint)
            top += legendRow
        }
    }

    private companion object {
        val STEPS = floatArrayOf(1f, 0.74f, 0.54f, 0.38f, 0.26f, 0.17f)
        val DARK_STEPS = floatArrayOf(1f, 0.8f, 0.66f, 0.54f, 0.44f, 0.36f)
    }
}
