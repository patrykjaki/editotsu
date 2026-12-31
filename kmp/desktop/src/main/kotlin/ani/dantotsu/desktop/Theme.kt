package ani.dantotsu.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.sp
import ani.dantotsu.ThemeColors
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** How the app looks, as chosen in the settings. The same values the Android app keeps. */
data class Look(val theme: String, val mode: Int, val black: Boolean) {
    companion object {
        const val AUTO = 0
        const val LIGHT = 1
        const val DARK = 2

        /** In the order of the Android app's picker. */
        val themes = listOf("OCEAN", "SAIKOU", "PURPLE", "BLUE", "GREEN", "PINK", "ORIAX", "RED", "LAVENDER", "MONOCHROME (BETA)")

        fun saved() = Look(PrefManager.getVal(PrefName.Theme), PrefManager.getVal(PrefName.DarkMode), PrefManager.getVal(PrefName.UseOLED))
    }
}

fun themeName(theme: String) = theme.substringBefore(' ').lowercase().replaceFirstChar(Char::uppercase)

/** The theme's colours from the Android app's own files. */
fun colours(theme: String, dark: Boolean, black: Boolean): ColorScheme {
    val all = if (dark) ThemeColors.DARK else ThemeColors.LIGHT
    val name = themeName(theme)
    val items = (all[name + "OLED"].takeIf { dark && black } ?: all[name] ?: all.getValue("Ocean")).split(';').associate { it.substringBefore('=') to it.substringAfter('=') }
    val base = if (dark) darkColorScheme() else lightColorScheme()
    fun of(item: String, or: Color) = items[item]?.let { Color(it.toLong(16)) } ?: or
    return base.copy(
        primary = of("colorPrimary", base.primary), onPrimary = of("colorOnPrimary", base.onPrimary),
        primaryContainer = of("colorPrimaryContainer", base.primaryContainer), onPrimaryContainer = of("colorOnPrimaryContainer", base.onPrimaryContainer),
        inversePrimary = of("colorPrimaryInverse", base.inversePrimary), surfaceTint = of("colorPrimary", base.surfaceTint),
        secondary = of("colorSecondary", base.secondary), onSecondary = of("colorOnSecondary", base.onSecondary),
        secondaryContainer = of("colorSecondaryContainer", base.secondaryContainer), onSecondaryContainer = of("colorOnSecondaryContainer", base.onSecondaryContainer),
        tertiary = of("colorTertiary", base.tertiary), onTertiary = of("colorOnTertiary", base.onTertiary),
        tertiaryContainer = of("colorTertiaryContainer", base.tertiaryContainer), onTertiaryContainer = of("colorOnTertiaryContainer", base.onTertiaryContainer),
        error = of("colorError", base.error), onError = of("colorOnError", base.onError),
        errorContainer = of("colorErrorContainer", base.errorContainer), onErrorContainer = of("colorOnErrorContainer", base.onErrorContainer),
        background = of("colorBackground", base.background), onBackground = of("colorOnBackground", base.onBackground),
        surface = of("colorSurface", base.surface), onSurface = of("colorOnSurface", base.onSurface),
        surfaceVariant = of("colorSurfaceVariant", base.surfaceVariant), onSurfaceVariant = of("colorOnSurfaceVariant", base.onSurfaceVariant),
        inverseSurface = of("colorSurfaceInverse", base.inverseSurface), inverseOnSurface = of("colorOnSurfaceInverse", base.inverseOnSurface),
        outline = of("colorOutline", base.outline), outlineVariant = of("colorOutlineVariant", base.outlineVariant),
        surfaceContainerLowest = of("colorSurfaceContainerLowest", base.surfaceContainerLowest), surfaceContainerLow = of("colorSurfaceContainerLow", base.surfaceContainerLow),
        surfaceContainer = of("colorSurfaceContainer", base.surfaceContainer), surfaceContainerHigh = of("colorSurfaceContainerHigh", base.surfaceContainerHigh),
        surfaceContainerHighest = of("colorSurfaceContainerHighest", base.surfaceContainerHighest),
    )
}

/** The font files of the Android app. */
private val poppins = FontFamily(
    Font("font/poppins.ttf", FontWeight.Normal),
    Font("font/poppins_semi_bold.ttf", FontWeight.SemiBold),
    Font("font/poppins_bold.ttf", FontWeight.Bold),
)

private fun typography(family: FontFamily) = Typography().run {
    fun TextStyle.of(weight: FontWeight = FontWeight.Normal) = copy(fontFamily = family, fontWeight = weight)
    copy(
        headlineLarge = headlineLarge.of(FontWeight.Bold),
        headlineMedium = headlineMedium.of(FontWeight.Bold),
        headlineSmall = headlineSmall.of(FontWeight.Bold),
        titleLarge = titleLarge.of(FontWeight.Bold),
        titleMedium = titleMedium.of(FontWeight.SemiBold),
        titleSmall = titleSmall.of(FontWeight.SemiBold),
        bodyLarge = bodyLarge.of(),
        bodyMedium = bodyMedium.of(),
        bodySmall = bodySmall.of(),
        labelLarge = labelLarge.of(FontWeight.SemiBold),
        labelMedium = labelMedium.of(FontWeight.SemiBold),
        labelSmall = labelSmall.of(FontWeight.SemiBold),
    )
}

/** Apple's sizes: 13 for text, 20 for headings, and no extra space between letters. */
private val macTypography = typography(FontFamily.Default).run {
    fun TextStyle.sized(size: Int, line: Int) = copy(fontSize = size.sp, lineHeight = line.sp, letterSpacing = 0.sp)
    copy(
        headlineMedium = headlineMedium.sized(30, 36),
        titleLarge = titleLarge.sized(20, 25),
        titleMedium = titleMedium.sized(15, 20),
        titleSmall = titleSmall.sized(13, 17).copy(fontWeight = FontWeight.Medium),
        bodyLarge = bodyLarge.sized(14, 21),
        bodyMedium = bodyMedium.sized(13, 18),
        labelLarge = labelLarge.sized(13, 16).copy(fontWeight = FontWeight.Medium),
        labelMedium = labelMedium.sized(12, 15),
    )
}

@Composable
fun Look.isDark() = if (mode == Look.AUTO) isSystemInDarkTheme() else mode == Look.DARK

/** Whether controls look like those of macOS, not like Material's. */
val LocalMac = staticCompositionLocalOf { false }

/** The app's own colours everywhere. On a Mac only the letters are Apple's, to go with the parts macOS draws. */
@Composable
fun EditotsuTheme(look: Look, mac: Boolean, content: @Composable () -> Unit) {
    val dark = look.isDark()
    MaterialTheme(
        remember(look, dark) { colours(look.theme, dark, look.black) },
        typography = remember(mac) { if (mac) macTypography else typography(poppins) },
    ) { CompositionLocalProvider(LocalMac provides mac, content = content) }
}
