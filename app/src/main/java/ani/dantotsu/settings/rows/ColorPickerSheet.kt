package ani.dantotsu.settings.rows

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.LayoutInflater
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import androidx.core.graphics.ColorUtils
import androidx.core.view.HapticFeedbackConstantsCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.ImageViewCompat
import androidx.core.widget.doAfterTextChanged
import ani.dantotsu.R
import ani.dantotsu.databinding.SheetColorPickerBinding
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.color.MaterialColors
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Editotsu's single Material 3 Expressive color-picker bottom sheet (replaces
 * `SimpleColorDialog` / `SimpleColorWheelDialog` across theme, player subtitles, and widgets).
 */
object ColorPickerSheet {

    private val PALETTE: IntArray = intArrayOf(
        0xFFE53935.toInt(), 0xFFD81B60.toInt(), 0xFF8E24AA.toInt(), 0xFF5E35B1.toInt(), 0xFF3949AB.toInt(),
        0xFF1E88E5.toInt(), 0xFF039BE5.toInt(), 0xFF00ACC1.toInt(), 0xFF00897B.toInt(), 0xFF43A047.toInt(),
        0xFF7CB342.toInt(), 0xFFC0CA33.toInt(), 0xFFFDD835.toInt(), 0xFFFFB300.toInt(), 0xFFFB8C00.toInt(),
        0xFFF4511E.toInt(), 0xFF6D4C41.toInt(), 0xFF757575.toInt(), 0xFF546E7A.toInt(), 0xFF263238.toInt(),
    )

    fun show(
        context: Context,
        title: CharSequence,
        initialColor: Int,
        allowAlpha: Boolean = false,
        onCancel: (() -> Unit)? = null,
        onPick: (Int) -> Unit,
    ) {
        val dialog = BottomSheetDialog(context)
        val b = SheetColorPickerBinding.inflate(LayoutInflater.from(context))
        dialog.setContentView(b.root)
        dialog.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dialog.behavior.skipCollapsed = true

        val baseBottom = b.colorPickerContent.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(b.colorPickerContent) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            v.updatePadding(bottom = baseBottom + maxOf(nav, ime))
            insets
        }
        ViewCompat.requestApplyInsets(b.colorPickerContent)

        val d = context.resources.displayMetrics.density
        val outlineColor = MaterialColors.getColor(
            b.root,
            com.google.android.material.R.attr.colorOutlineVariant,
            Color.GRAY,
        )
        val primaryColor = MaterialColors.getColor(
            b.root,
            androidx.appcompat.R.attr.colorPrimary,
            Color.CYAN,
        )

        b.colorPickerTitle.text = title
        b.colorPickerAlphaRow.isVisible = allowAlpha

        var currentColor = if (allowAlpha) initialColor else (initialColor or 0xFF000000.toInt())
        var updatingUi = false
        var confirmed = false
        val swatchViews = ArrayList<Pair<Int, ImageView>>(PALETTE.size)

        fun updatePreviewAndSwatches(color: Int) {
            b.colorPickerPreview.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
                setStroke((1.5f * d).toInt(), outlineColor)
            }
            val rgb = color or 0xFF000000.toInt()
            swatchViews.forEach { (swatchColor, check) ->
                val selected = swatchColor == rgb
                check.isVisible = selected
                val container = check.parent as FrameLayout
                container.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(swatchColor)
                    setStroke(
                        ((if (selected) 3f else 1f) * d).toInt(),
                        if (selected) primaryColor else outlineColor,
                    )
                }
                if (selected) {
                    val onSwatch = if (ColorUtils.calculateLuminance(swatchColor) > 0.5) Color.BLACK else Color.WHITE
                    ImageViewCompat.setImageTintList(check, ColorStateList.valueOf(onSwatch))
                }
            }
        }

        fun syncSlidersFromColor(color: Int, updateHex: Boolean) {
            updatingUi = true
            val hsv = FloatArray(3)
            Color.colorToHSV(color or 0xFF000000.toInt(), hsv)
            b.colorPickerHue.value = hsv[0].coerceIn(0f, 360f)
            b.colorPickerSat.value = (hsv[1] * 100f).coerceIn(0f, 100f)
            b.colorPickerVal.value = (hsv[2] * 100f).coerceIn(0f, 100f)
            if (allowAlpha) {
                b.colorPickerAlpha.value = ((Color.alpha(color) / 255f) * 100f).coerceIn(0f, 100f)
            }
            if (updateHex) {
                val hex = formatHex(color, allowAlpha)
                b.colorPickerHexInput.setText(hex)
                b.colorPickerHexInput.setSelection(hex.length)
                b.colorPickerHexLayout.error = null
                b.colorPickerHexLayout.isErrorEnabled = false
            }
            updatePreviewAndSwatches(color)
            updatingUi = false
        }

        fun colorFromSliders(): Int {
            val hsv = floatArrayOf(
                b.colorPickerHue.value.coerceIn(0f, 360f),
                (b.colorPickerSat.value / 100f).coerceIn(0f, 1f),
                (b.colorPickerVal.value / 100f).coerceIn(0f, 1f),
            )
            val alpha = if (allowAlpha) ((b.colorPickerAlpha.value / 100f) * 255f).roundToInt().coerceIn(0, 255) else 255
            return Color.HSVToColor(alpha, hsv)
        }

        val cellPad = (4 * d).toInt()
        val circleSize = (42 * d).toInt()
        PALETTE.forEachIndexed { index, swatchColor ->
            val cell = FrameLayout(context).apply {
                layoutParams = GridLayout.LayoutParams(
                    GridLayout.spec(index / 5),
                    GridLayout.spec(index % 5, 1f),
                ).apply {
                    width = 0
                    height = (50 * d).toInt()
                    setMargins(cellPad, cellPad, cellPad, cellPad)
                }
                contentDescription = formatHex(swatchColor, false)
                isClickable = true
                isFocusable = true
            }
            val circle = FrameLayout(context).apply {
                layoutParams = FrameLayout.LayoutParams(circleSize, circleSize, Gravity.CENTER)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(swatchColor)
                    setStroke((1f * d).toInt(), outlineColor)
                }
            }
            val check = ImageView(context).apply {
                layoutParams = FrameLayout.LayoutParams((20 * d).toInt(), (20 * d).toInt(), Gravity.CENTER)
                setImageResource(R.drawable.ic_chip_check)
                isVisible = false
            }
            circle.addView(check)
            cell.addView(circle)
            cell.setOnClickListener { v ->
                ViewCompat.performHapticFeedback(v, HapticFeedbackConstantsCompat.CLOCK_TICK)
                currentColor = if (allowAlpha) {
                    (swatchColor and 0x00FFFFFF) or (Color.alpha(currentColor) shl 24)
                } else {
                    swatchColor
                }
                syncSlidersFromColor(currentColor, updateHex = true)
            }
            swatchViews += swatchColor to check
            b.colorPickerGrid.addView(cell)
        }

        val onSliderChange = { _: com.google.android.material.slider.Slider, _: Float, fromUser: Boolean ->
            if (fromUser && !updatingUi) {
                currentColor = colorFromSliders()
                updatingUi = true
                val hex = formatHex(currentColor, allowAlpha)
                b.colorPickerHexInput.setText(hex)
                b.colorPickerHexInput.setSelection(hex.length)
                b.colorPickerHexLayout.error = null
                b.colorPickerHexLayout.isErrorEnabled = false
                updatePreviewAndSwatches(currentColor)
                updatingUi = false
            }
        }
        b.colorPickerHue.addOnChangeListener(onSliderChange)
        b.colorPickerSat.addOnChangeListener(onSliderChange)
        b.colorPickerVal.addOnChangeListener(onSliderChange)
        b.colorPickerAlpha.addOnChangeListener(onSliderChange)

        b.colorPickerHexInput.doAfterTextChanged { text ->
            if (updatingUi) return@doAfterTextChanged
            val parsed = parseHex(text?.toString().orEmpty(), allowAlpha)
            if (parsed != null) {
                currentColor = parsed
                b.colorPickerHexLayout.error = null
                b.colorPickerHexLayout.isErrorEnabled = false
                syncSlidersFromColor(parsed, updateHex = false)
            }
        }

        b.colorPickerCancel.setOnClickListener { dialog.dismiss() }
        b.colorPickerApply.setOnClickListener {
            confirmed = true
            onPick(currentColor)
            dialog.dismiss()
        }
        dialog.setOnDismissListener {
            if (!confirmed) onCancel?.invoke()
        }

        syncSlidersFromColor(currentColor, updateHex = true)
        dialog.show()
    }

    internal fun formatHex(color: Int, allowAlpha: Boolean): String = if (allowAlpha) {
        String.format(Locale.US, "#%08X", color)
    } else {
        String.format(Locale.US, "#%06X", color and 0x00FFFFFF)
    }

    internal fun parseHex(input: String, allowAlpha: Boolean): Int? {
        val raw = input.trim().removePrefix("#").uppercase(Locale.US)
        if (!raw.all { it in '0'..'9' || it in 'A'..'F' }) return null
        return when (raw.length) {
            6 -> (0xFF000000L or raw.toLong(16)).toInt()
            8 -> {
                val parsed = raw.toLong(16).toInt()
                if (allowAlpha) parsed else (parsed or 0xFF000000.toInt())
            }
            else -> null
        }
    }
}
