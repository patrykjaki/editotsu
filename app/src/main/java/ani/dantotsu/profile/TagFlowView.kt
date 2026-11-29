package ani.dantotsu.profile

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.text.TextPaint
import android.text.TextUtils
import android.util.AttributeSet
import ani.dantotsu.profile.ChartBuilder.ChartEntry
import ani.dantotsu.profile.ChartBuilder.ChartSection
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Tags as wrapped pills, "Male protagonist  34", all one height so they read like the app's chips.
 * Rank shows as the shade of the accent (strongest first); exact numbers are on every pill.
 * Tap a pill to select it, like a bar row.
 */
internal class TagFlowView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : BaseStatsChartView(context, attrs, defStyleAttr) {

    private var entries: List<ChartEntry> = emptyList()
    private var valueText: Array<String> = emptyArray()
    private var pills: Array<RectF> = emptyArray()
    private var labelWidth: FloatArray = FloatArray(0)

    private val pillHeight = dp(32f)
    private val pillCorner = dp(8f)
    private val padH = dp(12f)
    private val innerGap = dp(6f)
    private val gapH = dp(8f)
    private val gapV = dp(8f)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
    }
    private val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(13f)
        typeface = fontSemiBold ?: Typeface.DEFAULT_BOLD
    }
    private val valuePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = sp(12f)
        typeface = fontRegular ?: Typeface.DEFAULT
    }

    init {
        resolveThemeColors()
    }

    override fun onColorsResolved() {
        strokePaint.color = colorPrimary
        labelPaint.color = colorOnSurface
        valuePaint.color = colorOnSurfaceVariant
    }

    /** Shade by rank: top three strongest, then two lighter steps. */
    private fun fillFor(i: Int): Int = withAlpha(
        colorPrimary,
        when {
            i < 3 -> 0.34f
            i < 8 -> 0.22f
            else -> 0.12f
        }
    )

    fun bind(chartSection: ChartSection, maxItems: Int = Int.MAX_VALUE, selectedKey: String? = null) {
        section = chartSection
        entries = chartSection.entries.take(maxItems)
        valueText = Array(entries.size) {
            ChartBuilder.formatMetricValue(entries[it].value, chartSection.statType, chartSection.mediaType)
        }
        pills = Array(entries.size) { RectF() }
        labelWidth = FloatArray(entries.size)
        selectedIndex = if (selectedKey == null) -1 else entries.indexOfFirst { it.key == selectedKey }
        contentDescription = buildString {
            append(chartSection.title)
            entries.forEachIndexed { i, e -> append(", ${e.label} ${valueText[i]}") }
        }
        requestLayout()
        invalidate()
    }

    override fun visibleEntries(): List<ChartEntry> = entries

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val width = MeasureSpec.getSize(widthMeasureSpec)
        val left = paddingLeft.toFloat()
        val right = (width - paddingRight).toFloat()
        val maxPill = (right - left).coerceAtLeast(dp(80f))
        var x = left
        var y = paddingTop.toFloat()
        for (i in entries.indices) {
            val vw = valuePaint.measureText(valueText[i])
            val fullLabel = labelPaint.measureText(entries[i].label)
            labelWidth[i] = min(fullLabel, maxPill - padH * 2 - innerGap - vw)
            val w = padH + labelWidth[i] + innerGap + vw + padH
            if (x > left && x + w > right) {
                x = left
                y += pillHeight + gapV
            }
            pills[i].set(x, y, x + w, y + pillHeight)
            x += w + gapH
        }
        val bottom = if (entries.isEmpty()) paddingTop.toFloat() else y + pillHeight
        setMeasuredDimension(width, resolveSize((bottom + paddingBottom).roundToInt(), heightMeasureSpec))
    }

    override fun hitTestIndex(x: Float, y: Float): Int {
        for (i in pills.indices) {
            val r = pills[i]
            // a little slop so the 32dp pills still take a 48dp-ish touch
            if (x >= r.left - gapH / 2 && x <= r.right + gapH / 2 && y >= r.top - gapV / 2 && y <= r.bottom + gapV / 2) {
                return i
            }
        }
        return -1
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (entries.isEmpty()) return
        val fm = labelPaint.fontMetrics
        for (i in entries.indices) {
            val r = pills[i]
            fillPaint.color = fillFor(i)
            canvas.drawRoundRect(r, pillCorner, pillCorner, fillPaint)
            if (i == selectedIndex) {
                val inset = strokePaint.strokeWidth / 2f
                r.inset(inset, inset)
                canvas.drawRoundRect(r, pillCorner, pillCorner, strokePaint)
                r.inset(-inset, -inset)
            }
            val base = r.centerY() - (fm.ascent + fm.descent) / 2f
            val label = TextUtils.ellipsize(entries[i].label, labelPaint, max(0f, labelWidth[i]), TextUtils.TruncateAt.END)
            canvas.drawText(label, 0, label.length, r.left + padH, base, labelPaint)
            canvas.drawText(valueText[i], r.left + padH + labelWidth[i] + innerGap, base, valuePaint)
        }
    }
}
