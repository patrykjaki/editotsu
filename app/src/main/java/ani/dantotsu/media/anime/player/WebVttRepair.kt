package ani.dantotsu.media.anime.player

/**
 * Makes WebVTT files from streaming sources readable to the end. An empty line ends a subtitle in
 * this format, but some files have text with empty lines in it (a letter shown on screen). FFmpeg,
 * and with it the player and the downloads, stops reading at the text behind such a line, so every
 * later subtitle was missing.
 */
object WebVttRepair {
    private const val TIME = """(?:\d+:)?\d{1,2}:\d{2}[.,]\d{1,3}"""
    private val TIMING = Regex("""^\s*$TIME\s*-->\s*$TIME.*$""")
    private val COMMA = Regex("""(:\d{2}),(\d{1,3})""")
    private val TAG = Regex("""<[^>]*>""")

    /** A shape drawn in the original ASS file ("m 0 0 l 0 102 ..."), left over as text. */
    private const val NUMBER = """\s+-?\d+(?:\.\d+)?"""
    private val DRAWING = Regex("""^m(?:$NUMBER){2}(?:\s+[mnlbspc](?:$NUMBER)*)+$""")

    /** [text] itself when it isn't WebVTT or has nothing to repair. */
    fun repair(text: String): String {
        if (!isWebVtt(text)) return text
        val blocks = mutableListOf<MutableList<String>>()
        var inBlock = false
        for (line in text.removePrefix("\uFEFF").lineSequence()) {
            val content = line.trimEnd('\r')
            if (content.isEmpty()) {
                inBlock = false
            } else {
                if (!inBlock) blocks += mutableListOf<String>()
                blocks.last() += content
                inBlock = true
            }
        }

        var changed = false
        val kept = mutableListOf(blocks.first())
        var cue: MutableList<String>? = null
        for (block in blocks.drop(1)) {
            val timing = block.take(2).indexOfFirst(TIMING::matches)
            when {
                timing >= 0 -> {
                    val dotted = block[timing].replace(COMMA, "$1.$2")
                    if (dotted != block[timing]) {
                        block[timing] = dotted
                        changed = true
                    }
                    cue = block
                    kept += block
                }
                isComment(block.first()) -> kept += block
                else -> {
                    cue?.addAll(block)
                    changed = true
                }
            }
        }
        if (kept.removeAll(::isDrawing)) changed = true
        return if (changed) kept.joinToString("\n\n", postfix = "\n") { it.joinToString("\n") } else text
    }

    /** The same for a file's [bytes]; other formats and encodings stay as they are. */
    fun repair(bytes: ByteArray): ByteArray {
        val text = bytes.decodeToString()
        val repaired = repair(text)
        return if (repaired === text) bytes else repaired.encodeToByteArray()
    }

    private fun isWebVtt(text: String) = text.removePrefix("\uFEFF").startsWith("WEBVTT")

    private fun isComment(line: String) = line.substringBefore(' ').trimEnd() in setOf("NOTE", "STYLE", "REGION")

    private fun isDrawing(block: List<String>): Boolean {
        val timing = block.take(2).indexOfFirst(TIMING::matches)
        return timing >= 0 && DRAWING.matches(block.drop(timing + 1).joinToString(" ").replace(TAG, "").trim())
    }
}
