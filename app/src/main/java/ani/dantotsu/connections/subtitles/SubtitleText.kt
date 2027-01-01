package ani.dantotsu.connections.subtitles

import ani.dantotsu.media.anime.player.WebVttRepair
import java.util.Locale

/** A subtitle file from elsewhere as the player gets it: readable to its end, with its lines at the lower edge. */
class SubtitleText private constructor(val format: String, val text: String) {
    val extension get() = format.lowercase(Locale.ROOT)

    companion object {
        /** [name] helps where the text alone doesn't tell what it is. */
        fun of(content: String, name: String = ""): SubtitleText {
            fun named(vararg endings: String) = endings.any { name.endsWith(it, ignoreCase = true) }
            val format = when {
                named(".vtt") || content.trimStart().startsWith("WEBVTT") -> "VTT"
                named(".ass", ".ssa") || content.contains("[Script Info]") || content.contains("[Events]") -> "ASS"
                named(".ttml") || content.contains("<tt ") || content.contains("<tt>") -> "TTML"
                else -> "SRT"
            }
            return SubtitleText(format, if (format == "ASS") stripAssPositioning(content) else WebVttRepair.repair(content))
        }
    }
}

/** Lines of an ASS file go to the lower edge, wherever the file wanted them. */
internal fun stripAssPositioning(assContent: String): String {
    val lines = assContent.lines().toMutableList()
    var inEvents = false
    var inStyles = false
    val styleFormatMap = mutableMapOf<String, Int>()

    for (i in lines.indices) {
        val line = lines[i]
        val trimmedLine = line.trim()
        if (trimmedLine.equals("[Events]", ignoreCase = true)) {
            inEvents = true
            inStyles = false
            continue
        } else if (trimmedLine.equals("[V4+ Styles]", ignoreCase = true) ||
            trimmedLine.equals("[V4 Styles]", ignoreCase = true)
        ) {
            inStyles = true
            inEvents = false
            continue
        } else if (trimmedLine.startsWith("[") && trimmedLine.endsWith("]")) {
            inEvents = false
            inStyles = false
            continue
        }

        if (inStyles) {
            if (trimmedLine.startsWith("Format:", ignoreCase = true)) {
                val parts = trimmedLine.substringAfter(":").split(",")
                styleFormatMap.clear()
                parts.forEachIndexed { index, name ->
                    styleFormatMap[name.trim().lowercase(Locale.ROOT)] = index
                }
            } else if (trimmedLine.startsWith("Style:", ignoreCase = true) && styleFormatMap.isNotEmpty()) {
                val styleContent = trimmedLine.substringAfter("Style:")
                val parts = styleContent.split(",").toMutableList()
                val alignIdx = styleFormatMap["alignment"]
                if (alignIdx != null && alignIdx < parts.size) {
                    parts[alignIdx] = "2"
                }
                val marginVIdx = styleFormatMap["marginv"]
                if (marginVIdx != null && marginVIdx < parts.size) {
                    parts[marginVIdx] = "0"
                }
                lines[i] = "Style: ${parts.joinToString(",")}"
            }
        }

        if (inEvents && (trimmedLine.startsWith("Dialogue:", ignoreCase = true) ||
                    trimmedLine.startsWith("Comment:", ignoreCase = true))
        ) {
            var modifiedLine = line
            modifiedLine = modifiedLine.replace(Regex("\\\\pos\\([^)]*\\)"), "")
            modifiedLine = modifiedLine.replace(Regex("\\\\move\\([^)]*\\)"), "")
            modifiedLine = modifiedLine.replace(Regex("\\\\an[1-9]"), "")
            modifiedLine = modifiedLine.replace(Regex("\\\\a[1-9]+"), "")
            modifiedLine = modifiedLine.replace(Regex("\\\\org\\([^)]*\\)"), "")
            lines[i] = modifiedLine
        }
    }
    return lines.joinToString("\n")
}
