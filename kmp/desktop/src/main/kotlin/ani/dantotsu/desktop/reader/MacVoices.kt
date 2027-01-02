package ani.dantotsu.desktop.reader

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.desktop.*
import ani.dantotsu.settings.saving.PrefManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val VOICE = "desktop_speech_voice"

internal fun voiceNames(lines: List<String>): List<String> {
    val format = Regex("""^(.+?)\s+[a-z]{2,3}[_-][A-Za-z_]+\s+#""")
    return lines.mapNotNull { format.find(it.trim())?.groupValues?.get(1)?.trim() }.distinct()
}

internal fun speechCommand(speed: Float, voice: String) = buildList {
    add("/usr/bin/say")
    if (voice.isNotBlank()) { add("-v"); add(voice) }
    add("-r")
    add(kotlin.math.round(180 * speed).toInt().toString())
}

internal fun selectedVoice() = PrefManager.getCustomVal(VOICE, "")

@Composable
internal fun MacVoices(reading: NovelReading) {
    if (!LocalMac.current || reading.voice !== Voice.system) return
    val voices by produceState(emptyList<String>()) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val job = ProcessBuilder("/usr/bin/say", "-v", "?").redirectErrorStream(true).start()
                val names = job.inputStream.bufferedReader().use { voiceNames(it.readLines()) }
                if (job.waitFor() == 0) names else emptyList()
            }.getOrDefault(emptyList())
        }
    }
    if (voices.isEmpty()) return
    var chosen by remember { mutableStateOf(selectedVoice()) }
    Group {
        Line(text(R.string.reader_tts), Icons.Aloud) {
            VoicePicker(voices, chosen) {
                chosen = it
                PrefManager.setCustomVal(VOICE, it)
                if (reading.speaks) reading.speak()
            }
        }
    }
}

@Composable
internal fun VoicePicker(voices: List<String>, chosen: String, select: (String) -> Unit) {
    Picker(listOf(text(R.string.picker_sort_default)) + voices, voices.indexOf(chosen) + 1, Modifier.widthIn(max = 180.dp)) {
        select(voices.getOrNull(it - 1).orEmpty())
    }
}
