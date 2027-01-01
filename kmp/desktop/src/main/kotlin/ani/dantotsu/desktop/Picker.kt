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

/** A menu with one of several: the system's own on a Mac. [button] gets what opens it. */
@Composable
fun Choices(options: List<String>, chosen: Int, choose: (Int) -> Unit, modifier: Modifier = Modifier, button: @Composable (open: () -> Unit) -> Unit) {
    val chrome = LocalChrome.current
    val colors = MaterialTheme.colorScheme
    var open by remember { mutableStateOf(false) }
    Box(modifier, propagateMinConstraints = true) {
        button { chrome?.menu(options.mapIndexed { index, name -> Triple(name, if (index == chosen) "checkmark" else "") { choose(index) } }) ?: run { open = true } }
        if (LocalFluent.current) FluentMenu(open, { open = false }, options, chosen, choose)
        else if (chrome == null) DropdownMenu(open, { open = false }) {
            options.forEachIndexed { index, name ->
                DropdownMenuItem({ Text(name, color = if (index == chosen) colors.primary else colors.onSurface) }, { open = false; choose(index) })
            }
        }
    }
}

/** The chosen one, which opens the others. */
@Composable
fun Picker(options: List<String>, chosen: Int, modifier: Modifier = Modifier, name: String? = null, choose: (Int) -> Unit) = Choices(options, chosen, choose, modifier) { open ->
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.height(36.dp).clip(controlShape).background(colors.onSurface.copy(alpha = 0.08f)).clickable(role = Role.DropdownList, onClick = open).padding(start = 16.dp, end = 8.dp),
        // A wide one has its arrow at the end.
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) {
        Text(name?.takeIf { chosen == 0 } ?: options.getOrElse(chosen) { "" }, Modifier.widthIn(max = 260.dp).weight(1f, fill = false).padding(end = 4.dp), color = colors.onSurface, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Down, contentDescription = null, Modifier.size(22.dp), tint = colors.onSurfaceVariant)
    }
}
