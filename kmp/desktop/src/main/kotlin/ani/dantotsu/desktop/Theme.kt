package ani.dantotsu.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.unit.sp

// The colours of Theme.Dantotsu.Ocean, the default theme of the Android app.
private val lightOcean = lightColorScheme(
    primary = Color(0xFF006A65),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF70F7EF),
    onPrimaryContainer = Color(0xFF00201E),
    secondary = Color(0xFF4A6361),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFC1E3DF),
    onSecondaryContainer = Color(0xFF051F1E),
    tertiary = Color(0xFF48607B),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFD0E4FF),
    onTertiaryContainer = Color(0xFF001D34),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFAFDFB),
    onBackground = Color(0xFF191C1C),
    surface = Color(0xFFFAFDFB),
    onSurface = Color(0xFF191C1C),
    surfaceVariant = Color(0xFFDAE5E3),
    onSurfaceVariant = Color(0xFF3F4948),
    outline = Color(0xFF6F7978),
    outlineVariant = Color(0xFFBFC9C7),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F5F3),
    surfaceContainer = Color(0xFFECF1EF),
    surfaceContainerHigh = Color(0xFFE5EBE9),
    surfaceContainerHighest = Color(0xFFDEE5E3),
)

private val darkOcean = darkColorScheme(
    primary = Color(0xFF4FDAD2),
    onPrimary = Color(0xFF003734),
    primaryContainer = Color(0xFF00504C),
    onPrimaryContainer = Color(0xFF70F7EF),
    secondary = Color(0xFFB0CCC9),
    onSecondary = Color(0xFF1B3533),
    secondaryContainer = Color(0xFF324B49),
    onSecondaryContainer = Color(0xFFCCE8E5),
    tertiary = Color(0xFFB0C9E7),
    onTertiary = Color(0xFF19324A),
    tertiaryContainer = Color(0xFF314962),
    onTertiaryContainer = Color(0xFFD0E4FF),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF191C1C),
    onBackground = Color(0xFFE0E3E2),
    surface = Color(0xFF191C1C),
    onSurface = Color(0xFFE0E3E2),
    surfaceVariant = Color(0xFF3F4948),
    onSurfaceVariant = Color(0xFFBEC9C7),
    outline = Color(0xFF889391),
    outlineVariant = Color(0xFF3F4948),
    surfaceContainerLowest = Color(0xFF0F1111),
    surfaceContainerLow = Color(0xFF1F2424),
    surfaceContainer = Color(0xFF222828),
    surfaceContainerHigh = Color(0xFF262E2D),
    surfaceContainerHighest = Color(0xFF2B3433),
)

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

/** The app's own colours everywhere. On a Mac only the letters are Apple's, to go with the parts macOS draws. */
@Composable
fun EditotsuTheme(mac: Boolean, content: @Composable () -> Unit) = MaterialTheme(
    if (isSystemInDarkTheme()) darkOcean else lightOcean,
    typography = remember(mac) { if (mac) macTypography else typography(poppins) },
    content = content,
)
