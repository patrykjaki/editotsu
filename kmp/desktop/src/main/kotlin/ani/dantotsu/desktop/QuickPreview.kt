package ani.dantotsu.desktop

import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.media.Media
import ani.dantotsu.shared.plainText

internal class PreviewTarget(val media: Media, val open: () -> Unit)

internal fun AppState.preview(target: PreviewTarget?): Boolean {
    if (target == null || openSheets != 0 || alone || pinching || viewingStories != null || preview != null) return false
    preview = target
    return true
}

private fun KeyEvent.plainSpace() = type == KeyEventType.KeyDown && key == Key.Spacebar &&
    !isAltPressed && !isCtrlPressed && !isMetaPressed && !isShiftPressed

/** Called after text fields have had first refusal. */
fun AppState.previewKey(event: KeyEvent) = event.plainSpace() && preview(pointedCover)

@Composable
internal fun Modifier.previewCover(media: Media, mouse: InteractionSource, open: () -> Unit): Modifier {
    val state = LocalApp.current ?: return this
    val current by rememberUpdatedState(open)
    val target = remember(media) { PreviewTarget(media) { current() } }
    val over by mouse.collectIsHoveredAsState()
    val pressed by mouse.collectIsPressedAsState()
    if (over || pressed) DisposableEffect(state, target) {
        state.pointedCover = target
        onDispose { if (state.pointedCover === target) state.pointedCover = null }
    }
    return onPreviewKeyEvent { it.plainSpace() && state.preview(target) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun QuickPreview(state: AppState, target: PreviewTarget) {
    val media = target.media
    val motion = rememberSheet { state.preview = null }
    val colors = MaterialTheme.colorScheme
    val more = state.told[media.id]
    LaunchedEffect(media.id) {
        if (!state.offlineMode) {
            state.saw(media)
            state.tell(media)
        }
    }
    Sheet(motion, header = {}, widest = 540.dp) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(18.dp), Alignment.Top) {
            Cover(media, "preview ${media.id}", Modifier.fillMaxWidth(0.31f), journey = null)
            Column(Modifier.weight(1f), Arrangement.spacedBy(10.dp)) {
                Text(media.userPreferredName, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    facts(media, more?.year).forEach { (icon, words) ->
                        IconText(icon, words, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                    }
                }
                (media.description ?: more?.story)?.let(::plainText)?.takeIf { it.isNotBlank() && it != "null" }?.let {
                    Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium, maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp, Alignment.End)) {
            Capsule(text(R.string.close), true) { motion.leave() }
            Capsule(text(R.string.theme_versions_open), true, colors.primary, colors.onPrimary) {
                state.preview = null
                target.open()
            }
        }
    }
}
