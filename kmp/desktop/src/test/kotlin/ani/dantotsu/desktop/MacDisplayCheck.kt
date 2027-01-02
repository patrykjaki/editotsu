package ani.dantotsu.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import java.io.File
import ani.dantotsu.desktop.reader.*

internal fun macDisplayCheck(to: File) {
    val voices = voiceNames(listOf("River (English)    en_US    # Example", "Sky  pl_PL # Example", "unknown"))
    check(voices == listOf("River (English)", "Sky"))
    check(speechCommand(1.5f, voices.first()) == listOf("/usr/bin/say", "-v", voices.first(), "-r", "270"))
    check(speechCommand(1f, "") == listOf("/usr/bin/say", "-r", "180"))
    for (dark in listOf(false, true)) {
        var flags by mutableIntStateOf(0)
        val scene = ImageComposeScene(640, 480, Density(1f), coroutineContext = Turns) {
            EditotsuTheme(Look("OCEAN", if (dark) Look.DARK else Look.LIGHT, false), mac = true, display = flags) {
                val colors = MaterialTheme.colorScheme
                if (flags == 7) check(LocalSolid.current && colors.onSurfaceVariant == if (dark) Color.White else Color.Black)
                Surface(Modifier.fillMaxSize()) {
                    Column(Modifier.padding(28.dp), Arrangement.spacedBy(14.dp)) {
                        Text(text(ani.dantotsu.R.string.settings), style = MaterialTheme.typography.headlineSmall)
                        GlassButton({}) { Text(text(ani.dantotsu.R.string.downloads)) }
                        ThemeChoicesForCheck()
                        Group { Line(text(ani.dantotsu.R.string.reader_tts), Icons.Aloud) { VoicePicker(voices, voices.first()) {} } }
                    }
                }
            }
        }
        try {
            repeat(4) { Turns.take(); scene.render(it * 16_000_000L).close() }
            flags = 7
            repeat(15) { Turns.take(); scene.render((it + 4) * 16_000_000L).close() }
            scene.render(500_000_000L).use { to.resolve("contrast-$dark.png").writeBytes(checkNotNull(it.encodeToData()).bytes) }
        } finally { scene.close() }
    }
    println("ok: live contrast and solid controls in dark and light")
}

@Composable
private fun ThemeChoicesForCheck() {
    Group {
        Line(text(ani.dantotsu.R.string.smart_download_anime)) { Toggle(true) {} }
        Divider()
        Line(text(ani.dantotsu.R.string.smart_download_manga)) { Toggle(false) {} }
    }
}
