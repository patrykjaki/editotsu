package ani.dantotsu.others

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import ani.dantotsu.getThemeColor
import ani.dantotsu.util.ColorEditor
import com.google.android.material.slider.Slider

/** Controls drawn on a dark layer in every theme: the readers' pill and the video player. */
object DarkOverlay {
    /** The readers' pill (80% #141416) over a white page, the lightest such a layer gets. */
    @ColorInt
    private const val LIGHTEST = 0xFF434345.toInt()

    /** The theme colour, lightened until it reads there in light themes too. */
    @ColorInt
    fun accent(@ColorInt primary: Int): Int = ColorEditor.adjustColorForContrast(primary, LIGHTEST)

    @ColorInt
    fun accent(context: Context): Int = accent(context.getThemeColor(androidx.appcompat.R.attr.colorPrimary))

    /** Icons on top of [accent]. */
    @ColorInt
    fun onAccent(context: Context): Int = if (ColorUtils.calculateLuminance(accent(context)) > 0.3) Color.BLACK else Color.WHITE

    fun tint(slider: Slider) {
        val color = ColorStateList.valueOf(accent(slider.context))
        slider.trackActiveTintList = color
        slider.thumbTintList = color
    }
}
