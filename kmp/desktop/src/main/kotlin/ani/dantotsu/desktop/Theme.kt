package ani.dantotsu.desktop

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalContextMenuRepresentation
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.LocalTextContextMenu
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.sp
import ani.dantotsu.ThemeColors
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import com.materialkolor.hct.Hct
import com.materialkolor.scheme.SchemeMonochrome
import com.materialkolor.scheme.SchemeTonalSpot

/** How the app looks, as chosen in the settings. The same values the Android app keeps. */
data class Look(val theme: String, val mode: Int, val black: Boolean) {
    companion object {
        const val AUTO = 0
        const val LIGHT = 1
        const val DARK = 2

        /** In the order of the Android app's picker. */
        val themes = listOf(SYSTEM, "OCEAN", "SAIKOU", "PURPLE", "BLUE", "GREEN", "PINK", "ORIAX", "RED", "LAVENDER", "MONOCHROME (BETA)")

        /** Made out of the system's own colour. The Android app calls it Material You, and both keep it in the same place. */
        const val SYSTEM = "SYSTEM"

        /** Made out of a colour the person chose, which stands behind this word. */
        private const val OWN = "OWN "
        fun own(colour: Int) = OWN + colour
        fun ownColour(theme: String): Int? = theme.takeIf { it.startsWith(OWN) }?.removePrefix(OWN)?.toIntOrNull()

        /** Until somebody picks a theme it is the system's. */
        private fun savedTheme(): String =
            if (PrefManager.getVal(PrefName.UseCustomTheme)) own(PrefManager.getVal(PrefName.CustomThemeInt))
            else if (PrefManager.getVal(PrefName.UseMaterialYou) || !PrefManager.contains(PrefName.Theme)) SYSTEM else PrefManager.getVal(PrefName.Theme)

        fun saved() = Look(savedTheme(), PrefManager.getVal(PrefName.DarkMode), PrefManager.getVal(PrefName.UseOLED))
    }
}

fun themeName(theme: String) = if (Look.ownColour(theme) != null) text(ani.dantotsu.R.string.use_custom_theme) else theme.substringBefore(' ').lowercase().replaceFirstChar(Char::uppercase)

/** The colour chosen in the system's settings, as the Mac's accent colour is; its usual blue until that is known. */
var systemColour by mutableStateOf(Color(0xFF007AFF))

/** Tones as Material You has them, but the main colour stays as strong as the system shows it, only as light or dark as reading needs. */
private fun systemColours(from: Color, dark: Boolean, black: Boolean): ColorScheme {
    val seed = Hct.fromInt(from.toArgb())
    val grey = seed.chroma < 12
    val all = if (grey) SchemeMonochrome(seed, dark, 0.0) else SchemeTonalSpot(seed, dark, 0.0)
    val primary = if (grey) Color(all.primary) else Color(Hct.from(seed.hue, seed.chroma, if (dark) seed.tone.coerceAtLeast(65.0) else seed.tone.coerceAtMost(45.0)).toInt())
    val onPrimary = if (grey) Color(all.onPrimary) else if (dark) Color(Hct.from(seed.hue, seed.chroma, 10.0).toInt()) else Color.White
    val page = if (dark && black) Color.Black else Color(all.surface)
    return (if (dark) darkColorScheme() else lightColorScheme()).copy(
        primary = primary, onPrimary = onPrimary, surfaceTint = primary, inversePrimary = Color(all.inversePrimary),
        primaryContainer = Color(all.primaryContainer), onPrimaryContainer = Color(all.onPrimaryContainer),
        secondary = Color(all.secondary), onSecondary = Color(all.onSecondary),
        secondaryContainer = Color(all.secondaryContainer), onSecondaryContainer = Color(all.onSecondaryContainer),
        tertiary = Color(all.tertiary), onTertiary = Color(all.onTertiary),
        tertiaryContainer = Color(all.tertiaryContainer), onTertiaryContainer = Color(all.onTertiaryContainer),
        error = Color(all.error), onError = Color(all.onError), errorContainer = Color(all.errorContainer), onErrorContainer = Color(all.onErrorContainer),
        background = page, onBackground = Color(all.onBackground), surface = page, onSurface = Color(all.onSurface),
        surfaceVariant = Color(all.surfaceVariant), onSurfaceVariant = Color(all.onSurfaceVariant),
        inverseSurface = Color(all.inverseSurface), inverseOnSurface = Color(all.inverseOnSurface),
        outline = Color(all.outline), outlineVariant = Color(all.outlineVariant),
        surfaceContainerLowest = if (dark && black) Color.Black else Color(all.surfaceContainerLowest), surfaceContainerLow = Color(all.surfaceContainerLow),
        surfaceContainer = Color(all.surfaceContainer), surfaceContainerHigh = Color(all.surfaceContainerHigh), surfaceContainerHighest = Color(all.surfaceContainerHighest),
    )
}

/** The theme's colours from the Android app's own files, or from the [system]'s colour. */
fun colours(theme: String, dark: Boolean, black: Boolean, system: Color): ColorScheme {
    if (theme == Look.SYSTEM) return systemColours(system, dark, black)
    Look.ownColour(theme)?.let { return systemColours(Color(it), dark, black) }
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
internal val poppins = FontFamily(
    Font("font/poppins.ttf", FontWeight.Normal),
    Font("font/poppins_semi_bold.ttf", FontWeight.SemiBold),
    Font("font/poppins_bold.ttf", FontWeight.Bold),
)

internal fun typography(family: FontFamily) = Typography().run {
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

/** The Android app's letters for names and headings on every system; texts and controls keep the system's. */
private fun Typography.named(): Typography {
    fun TextStyle.named(weight: FontWeight) = copy(fontFamily = poppins, fontWeight = weight)
    return copy(
        headlineLarge = headlineLarge.named(FontWeight.Bold), headlineMedium = headlineMedium.named(FontWeight.Bold), headlineSmall = headlineSmall.named(FontWeight.Bold),
        titleLarge = titleLarge.named(FontWeight.Bold), titleMedium = titleMedium.named(FontWeight.SemiBold), titleSmall = titleSmall.named(FontWeight.SemiBold),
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

/** Whether the pictures at the top of pages move about, as chosen in the settings. */
val LocalMovingBanners = staticCompositionLocalOf { true }

/** Whether controls look like those of macOS, not like Material's. */
val LocalSolid = staticCompositionLocalOf { false }
val LocalMac = staticCompositionLocalOf { false }

/** The app's own colours everywhere, and its own letters for names and headings. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun EditotsuTheme(look: Look, mac: Boolean, fluent: Boolean = !mac, gtkFont: FontFamily? = null, taste: Taste = Taste.saved(), display: Int = 0, content: @Composable () -> Unit) {
    val dark = look.isDark()
    MaterialTheme(
        remember(look, dark, systemColour, fluent, gtkFont, display, systemContrast) {
            val scheme = colours(look.theme, dark, look.black, systemColour)
            when {
                systemContrast != null -> checkNotNull(systemContrast).scheme()
                mac && display and 4 != 0 -> {
                    val ink = if (dark) Color.White else Color.Black
                    scheme.copy(onSurface = ink, onSurfaceVariant = ink, outline = ink, outlineVariant = ink.copy(alpha = 0.65f))
                }
                fluent || gtkFont != null -> scheme.calmer()
                else -> scheme
            }
        },
        typography = remember(mac, fluent, gtkFont, taste.systemFont) {
            val own = if (gtkFont != null) quiet(gtkFont) else if (mac) macTypography else if (fluent) fluentTypography else typography(poppins)
            if (taste.systemFont) own else own.named()
        },
    ) {
        CompositionLocalProvider(
            LocalSolid provides (mac && display and 2 != 0), LocalMac provides mac, LocalFluent provides fluent, LocalTaste provides taste, LocalMovingBanners provides taste.movingBanners,
            LocalContextMenuRepresentation provides if (fluent) FluentMenus else LocalContextMenuRepresentation.current, LocalTextContextMenu provides if (fluent) FluentTextMenu else LocalTextContextMenu.current,
            content = content,
        )
    }
}
