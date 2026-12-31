package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass

val SIDEBAR_WIDTH = 220.dp
private val WINDOW_BUTTONS = 44.dp

/**
 * Apple's rules for Liquid Glass: only for what navigates, floating over the page, and the page's pictures go on
 * beneath it. Covers and text never get it.
 */
@Composable
private fun Modifier.glass(behind: HazeState, shape: RoundedCornerShape): Modifier {
    val tint = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f)
    return clip(shape).hazeGlass(HazeInput.Backdrop(behind), GlassStyle.regular.then { shape(shape); tint(tint) })
}

@Composable
fun Sidebar(state: AppState, behind: HazeState) = Column(
    Modifier.padding(8.dp).width(SIDEBAR_WIDTH - 16.dp).fillMaxHeight()
        .glass(behind, RoundedCornerShape(18.dp))
        .padding(start = 10.dp, end = 10.dp, top = WINDOW_BUTTONS)
        .selectableGroup(),
    verticalArrangement = Arrangement.spacedBy(2.dp),
) {
    Tab.entries.forEach { tab ->
        val chosen = state.tab == tab
        val colors = MaterialTheme.colorScheme
        Row(
            Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(10.dp))
                .background(if (chosen) colors.onSurface.copy(alpha = 0.12f) else colors.onSurface.copy(alpha = 0f))
                .selectable(chosen, role = Role.Tab) { state.select(tab) }
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(tab.icon, contentDescription = null, Modifier.size(20.dp), tint = colors.primary)
            Text(tab.label, color = colors.onSurface, style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
fun BackButton(state: AppState, behind: HazeState) = Box(
    Modifier.padding(start = PAGE_START, top = 12.dp).size(36.dp).glass(behind, CircleShape)
        .clickable(role = Role.Button) { state.back() },
    Alignment.Center,
) { Icon(Icons.Back, contentDescription = "Back", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurface) }
