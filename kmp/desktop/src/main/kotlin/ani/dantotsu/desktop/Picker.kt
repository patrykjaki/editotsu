package ani.dantotsu.desktop

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** One of several, from a menu: the system's own on a Mac. */
@Composable
fun Picker(options: List<String>, chosen: Int, modifier: Modifier = Modifier, choose: (Int) -> Unit) {
    val chrome = LocalChrome.current
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Row(
            Modifier.height(36.dp).clip(CAPSULE).background(colors.onSurface.copy(alpha = 0.08f)).clickable(role = Role.DropdownList) {
                chrome?.menu(options.mapIndexed { index, name -> Triple(name, if (index == chosen) "checkmark" else "") { choose(index) } }) ?: run { open = true }
            }.padding(start = 16.dp, end = 8.dp),
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
        ) {
            Text(options.getOrElse(chosen) { "" }, Modifier.widthIn(max = 260.dp), color = colors.onSurface, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Icon(Icons.Down, contentDescription = null, Modifier.size(22.dp), tint = colors.onSurfaceVariant)
        }
        if (chrome == null) DropdownMenu(open, { open = false }) {
            options.forEachIndexed { index, name ->
                DropdownMenuItem({ Text(name, color = if (index == chosen) colors.primary else colors.onSurface) }, { open = false; choose(index) })
            }
        }
    }
}
