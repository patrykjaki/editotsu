package ani.dantotsu.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.extensions.Extensions
import java.awt.FileDialog
import java.awt.Frame
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SURE_MS = 4_000L

/** What gives episodes and chapters. Each is a file that the person chose themself. */
@Composable
fun ExtensionsPart() {
    val scope = rememberCoroutineScope()
    val anime by Extensions.anime.collectAsState()
    val manga by Extensions.manga.collectAsState()
    var working by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val colors = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Capsule("Add from file", !working, colors.primary, colors.onPrimary, Icons.Add) {
            val files = FileDialog(null as Frame?, "", FileDialog.LOAD).apply {
                isMultipleMode = true
                setFilenameFilter { _, name -> name.endsWith(".apk", ignoreCase = true) }
                isVisible = true
            }.files
            if (files.isEmpty()) return@Capsule
            working = true
            problem = null
            scope.launch {
                val failed = withContext(Dispatchers.IO) {
                    files.mapNotNull { file ->
                        try {
                            Extensions.add(file)
                            null
                        } catch (e: Exception) {
                            "${file.name}: ${e.message}"
                        } catch (e: LinkageError) {
                            "${file.name}: $e"
                        }
                    }
                }
                problem = failed.joinToString("\n").ifEmpty { null }
                working = false
            }
        }
        if (working) Working()
    }
    problem?.let { Text(text(R.string.installation_failed, it), color = colors.error) }
    if (anime.isEmpty() && manga.isEmpty()) Text(text(R.string.no_extensions_yet), color = colors.onSurfaceVariant)
    Installed(text(R.string.anime), anime.map { Triple(it.name, it.versionName, it.pkgName) }) { scope.launch(block = it) }
    Installed(text(R.string.manga), manga.map { Triple(it.name, it.versionName, it.pkgName) }) { scope.launch(block = it) }
    Text("Extensions can do everything the app can. Only add files from people you trust.", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun Installed(heading: String, all: List<Triple<String, String, String>>, launch: (suspend CoroutineScope.() -> Unit) -> Unit) {
    if (all.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    Text(heading, style = MaterialTheme.typography.titleMedium)
    Group {
        all.forEachIndexed { index, (name, version, packageName) ->
            if (index > 0) Divider()
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                Icon(Icons.Extension, contentDescription = null, Modifier.size(22.dp), tint = colors.primary)
                Column(Modifier.weight(1f)) {
                    Text(name, style = MaterialTheme.typography.titleSmall)
                    Text(version, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                }
                // Pressed twice, as the file may be gone by now.
                var asked by remember(packageName) { mutableStateOf(false) }
                LaunchedEffect(asked) { if (asked) { delay(SURE_MS); asked = false } }
                if (asked) Capsule("Sure?", true, colors.error, colors.onError) { launch { withContext(Dispatchers.IO) { Extensions.remove(packageName) } } }
                else Capsule(text(R.string.extensions_row_uninstall), true, front = colors.error) { asked = true }
            }
        }
    }
}
