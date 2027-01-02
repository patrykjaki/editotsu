package ani.dantotsu.desktop

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/** The few colours of a contrast theme, as the person chose them in Windows. Nothing may have another one. */
data class Contrast(val page: Color, val words: Color, val chosen: Color, val onChosen: Color) {
    fun scheme(): ColorScheme = (if (page.luminance() < 0.5f) darkColorScheme() else lightColorScheme()).copy(
        primary = chosen, onPrimary = onChosen, primaryContainer = chosen, onPrimaryContainer = onChosen, inversePrimary = onChosen, surfaceTint = page,
        secondary = chosen, onSecondary = onChosen, secondaryContainer = chosen, onSecondaryContainer = onChosen,
        tertiary = chosen, onTertiary = onChosen, tertiaryContainer = chosen, onTertiaryContainer = onChosen,
        error = words, onError = page, errorContainer = words, onErrorContainer = page,
        background = page, onBackground = words, surface = page, onSurface = words, surfaceVariant = page, onSurfaceVariant = words,
        inverseSurface = words, inverseOnSurface = page, outline = words, outlineVariant = words, surfaceBright = page, surfaceDim = page,
        surfaceContainerLowest = page, surfaceContainerLow = page, surfaceContainer = page, surfaceContainerHigh = page, surfaceContainerHighest = page,
    )
}

/** Null while the system has no contrast theme, and always where it has none. It goes before the app's own theme. */
var systemContrast by mutableStateOf<Contrast?>(null)

/** The line around something, or between two. The [usual] one is hardly to be seen, which a contrast theme is there to change. */
internal fun rim(usual: Color) = systemContrast?.words ?: usual

/**
 * Around something that is [filled] with secondaryContainer because it is the chosen one. In a contrast theme that is a strong colour, and only
 * one other can be read on it, so everything inside gets that. Without one nothing changes.
 */
@Composable
internal fun OnFilled(filled: Boolean, content: @Composable () -> Unit) {
    val contrast = systemContrast
    if (!filled || contrast == null) return content()
    val (_, _, chosen, onChosen) = contrast
    val inside = Contrast(page = chosen, words = onChosen, chosen = onChosen, onChosen = chosen).scheme().copy(secondaryContainer = chosen, onSecondaryContainer = onChosen)
    MaterialTheme(inside, typography = MaterialTheme.typography) {
        CompositionLocalProvider(LocalContentColor provides onChosen, content = content)
    }
}
