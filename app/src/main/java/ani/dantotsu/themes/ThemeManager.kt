package ani.dantotsu.themes

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.os.Build
import android.view.ContextThemeWrapper
import android.view.View
import android.view.Window
import android.view.WindowManager
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.media.CoverShape
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.google.android.material.color.DynamicColors
import com.google.android.material.color.DynamicColorsOptions


class ThemeManager(private val context: Activity) {
    fun applyTheme(fromImage: Bitmap? = null) {
        val useOLED = PrefManager.getVal(PrefName.UseOLED) && isDarkThemeActive(context)
        val useCustomTheme: Boolean = PrefManager.getVal(PrefName.UseCustomTheme)
        val customTheme: Int = PrefManager.getVal(PrefName.CustomThemeInt)
        val useSource: Boolean = PrefManager.getVal(PrefName.UseSourceTheme)
        val useMaterial: Boolean = PrefManager.getVal(PrefName.UseMaterialYou)
        val applyPreset = if (useSource) {
            applyDynamicColors(
                useMaterial,
                context,
                useOLED,
                fromImage,
                useCustom = if (useCustomTheme) customTheme else null
            )
        } else if (useCustomTheme) {
            applyDynamicColors(useMaterial, context, useOLED, useCustom = customTheme)
        } else {
            applyDynamicColors(useMaterial, context, useOLED, useCustom = null)
        }
        val window = context.window
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            @Suppress("DEPRECATION")
            window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = 0x00000000
        if (applyPreset) {
            val theme: String = PrefManager.getVal(PrefName.Theme)
            context.setTheme(styleResFor(theme, useOLED))
        }
        // MAX MERGE M3 (upstream 3dbce385): opt-in device-font overlay, after the theme, which sets fonts of its own.
        // Stateless: survives recreation, no listener to leak.
        if (PrefManager.getVal<Boolean>(PrefName.UseSystemFont)) {
            context.theme.applyStyle(R.style.ThemeOverlay_Dantotsu_SystemFont, true)
        }
        // after the theme, which has the default corners
        context.theme.applyStyle(CoverShape.chosen().overlay, true)
        window.decorView.layoutDirection = View.LAYOUT_DIRECTION_LTR
        // one place for every screen: dark icons on light backgrounds, light on dark. Screens with
        // artwork under the status bar (home banners, media page, character banner, player,
        // readers) switch to white icons themselves with statusBarOverArtwork(true). The plain case
        // also gets the background-coloured backdrop, so scrolled content never sits under the clock.
        context.statusBarOverArtwork(false)
    }

    fun setWindowFlag(activity: Activity, bits: Int, on: Boolean) {
        val win: Window = activity.window
        val winParams: WindowManager.LayoutParams = win.attributes
        if (on) {
            winParams.flags = winParams.flags or bits
        } else {
            winParams.flags = winParams.flags and bits.inv()
        }
        win.attributes = winParams
    }

    private fun applyDynamicColors(
        useMaterialYou: Boolean,
        context: Context,
        useOLED: Boolean,
        bitmap: Bitmap? = null,
        useCustom: Int? = null
    ): Boolean {
        val builder = DynamicColorsOptions.Builder()
        var needMaterial = true

        // Set content-based source if a bitmap is provided
        if (bitmap != null) {
            builder.setContentBasedSource(bitmap)
            needMaterial = false
        } else if (useCustom != null) {
            builder.setContentBasedSource(useCustom)
            needMaterial = false
        }

        if (needMaterial && !useMaterialYou) return true

        // Apply dynamic/custom palette first, then layer OLED black surfaces on top so
        // AppTheme.Amoled does not replace the dynamic color overlay.
        val activity = context as Activity
        DynamicColors.applyToActivityIfAvailable(activity, builder.build())

        if (useOLED) {
            activity.theme.applyStyle(R.style.AppTheme_Amoled, true)
        }

        return false
    }

    private fun isDarkThemeActive(context: Context): Boolean {
        return when (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) {
            Configuration.UI_MODE_NIGHT_YES -> true
            Configuration.UI_MODE_NIGHT_NO -> false
            Configuration.UI_MODE_NIGHT_UNDEFINED -> false
            else -> false
        }
    }


    companion object {
        /** The app's theme for colours outside a screen: widgets and launcher shortcuts. */
        fun themedContext(base: Context, dark: Boolean): Context {
            val night = if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
            val config = Configuration(base.resources.configuration)
            config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
            val themed = ContextThemeWrapper(base.createConfigurationContext(config), R.style.Theme_Dantotsu)

            val oled = dark && PrefManager.getVal<Boolean>(PrefName.UseOLED)
            val custom = PrefManager.getVal<Int>(PrefName.CustomThemeInt)
                .takeIf { PrefManager.getVal<Boolean>(PrefName.UseCustomTheme) }
            if (custom == null && !PrefManager.getVal<Boolean>(PrefName.UseMaterialYou)) {
                themed.setTheme(styleResFor(PrefManager.getVal(PrefName.Theme), oled))
                return themed
            }
            val options = DynamicColorsOptions.Builder().apply { custom?.let { setContentBasedSource(it) } }.build()
            return DynamicColors.wrapContextIfAvailable(themed, options)
                .also { if (oled) it.theme.applyStyle(R.style.AppTheme_Amoled, true) }
        }

        fun styleResFor(theme: String, useOLED: Boolean): Int = when (theme) {
            "BLUE" -> if (useOLED) R.style.Theme_Dantotsu_BlueOLED else R.style.Theme_Dantotsu_Blue
            "GREEN" -> if (useOLED) R.style.Theme_Dantotsu_GreenOLED else R.style.Theme_Dantotsu_Green
            "PURPLE" -> if (useOLED) R.style.Theme_Dantotsu_PurpleOLED else R.style.Theme_Dantotsu_Purple
            "PINK" -> if (useOLED) R.style.Theme_Dantotsu_PinkOLED else R.style.Theme_Dantotsu_Pink
            "ORIAX" -> if (useOLED) R.style.Theme_Dantotsu_OriaxOLED else R.style.Theme_Dantotsu_Oriax
            "SAIKOU" -> if (useOLED) R.style.Theme_Dantotsu_SaikouOLED else R.style.Theme_Dantotsu_Saikou
            "RED" -> if (useOLED) R.style.Theme_Dantotsu_RedOLED else R.style.Theme_Dantotsu_Red
            "LAVENDER" -> if (useOLED) R.style.Theme_Dantotsu_LavenderOLED else R.style.Theme_Dantotsu_Lavender
            "OCEAN" -> if (useOLED) R.style.Theme_Dantotsu_OceanOLED else R.style.Theme_Dantotsu_Ocean
            "MONOCHROME (BETA)" -> if (useOLED) R.style.Theme_Dantotsu_MonochromeOLED else R.style.Theme_Dantotsu_Monochrome
            else -> if (useOLED) R.style.Theme_Dantotsu_OceanOLED else R.style.Theme_Dantotsu_Ocean
        }

        enum class Theme(val theme: String) {
            BLUE("BLUE"),
            GREEN("GREEN"),
            PURPLE("PURPLE"),
            PINK("PINK"),
            ORIAX("ORIAX"),
            SAIKOU("SAIKOU"),
            RED("RED"),
            LAVENDER("LAVENDER"),
            OCEAN("OCEAN"),
            MONOCHROME("MONOCHROME (BETA)");

            companion object {
                fun fromString(value: String): Theme {
                    return entries.find { it.theme == value } ?: OCEAN
                }
            }
        }
    }
}

/**
 * Status bar icons that follow the theme: dark icons on a light background. For screens with a plain
 * background under the status bar; screens with artwork there keep the white icons the theme sets.
 */
fun Activity.followThemeStatusBarIcons() {
    val background = getThemeColor(android.R.attr.colorBackground)
    androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars =
        androidx.core.graphics.ColorUtils.calculateLuminance(background) > 0.5
}

/**
 * White icons while artwork sits under the status bar, theme icons once a plain background does.
 *
 * Artwork can be any colour (a white portrait, a pale banner, a manga page), so white icons alone
 * are not enough: a short dark gradient is drawn behind the status bar while artwork is there, the
 * way Google's own apps protect their bars. Otherwise the bar gets the page background, fading out
 * just below it, so cards scrolling up never pass under the clock. Both live on the window's decor
 * view, so every screen that calls this gets them with no layout changes. The player passes
 * scrim = false: its controls already shade the top edge and the video should stay untouched.
 */
fun Activity.statusBarOverArtwork(artwork: Boolean, scrim: Boolean = true) {
    if (artwork) {
        androidx.core.view.WindowInsetsControllerCompat(window, window.decorView).isAppearanceLightStatusBars = false
    } else {
        followThemeStatusBarIcons()
    }
    if (scrim || !artwork) statusBarLayer(STATUS_BAR_SCRIM_TAG, 0x66000000, solidBar = false)
        .fadeTo(if (artwork) 1f else 0f)
    statusBarLayer(STATUS_BAR_BACKDROP_TAG, getThemeColor(android.R.attr.colorBackground), solidBar = true)
        .fadeTo(if (artwork) 0f else 1f)
}

/** Fades on a shown screen; before the first frame the layer just takes the value, so nothing flashes. */
private fun android.view.View.fadeTo(target: Float) {
    animate().cancel()
    if (isLaidOut) animate().alpha(target).setDuration(150).start() else alpha = target
}

private fun Activity.statusBarLayer(layerTag: String, color: Int, solidBar: Boolean): android.view.View {
    val decor = window.decorView as android.view.ViewGroup
    decor.findViewWithTag<android.view.View>(layerTag)?.let { return it }
    val transparent = androidx.core.graphics.ColorUtils.setAlphaComponent(color, 0)
    val layer = android.view.View(this).apply {
        tag = layerTag
        alpha = 0f
        isClickable = false
        isFocusable = false
        importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
    }
    decor.addView(layer, android.widget.FrameLayout.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, 0))
    // the backdrop is solid behind the bar and fades over 16dp below it; the artwork scrim fades all the way
    androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(layer) { v, insets ->
        val top = insets.getInsets(androidx.core.view.WindowInsetsCompat.Type.statusBars()).top
        val fade = (16 * resources.displayMetrics.density).toInt()
        val height = if (top == 0) 0 else top + fade
        v.layoutParams = v.layoutParams.apply { this.height = height }
        val solidUntil = if (height == 0 || !solidBar) 0f else top.toFloat() / height
        v.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(color, color, transparent),
        ).apply { setGradientCenter(0.5f, solidUntil.coerceIn(0f, 1f)) }
        insets
    }
    androidx.core.view.ViewCompat.requestApplyInsets(layer)
    return layer
}

private const val STATUS_BAR_SCRIM_TAG = "editotsu-status-bar-scrim"
private const val STATUS_BAR_BACKDROP_TAG = "editotsu-status-bar-backdrop"
