package ani.dantotsu.desktop.reader

import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** Reads aloud. */
fun interface Voice {
    /** Returns once [words] were said, or stops at once when it is cancelled. [speed] is 1 as people speak. */
    suspend fun say(words: String, speed: Float)

    /** The names of those one can choose from. Asking takes a moment. */
    fun voices(): List<String> = emptyList()

    companion object {
        /** The voice that the system has, or null without one. */
        val system: Voice? by lazy {
            val name = System.getProperty("os.name").lowercase()
            fun there(program: String) = System.getenv("PATH").orEmpty().split(File.pathSeparator).any { File(it, program).canExecute() }
            when {
                "mac" in name -> Program(::macVoices) { speechCommand(it, selectedVoice()) }
                "win" in name -> WindowsVoice()
                there("spd-say") -> Program { listOf("spd-say", "--wait", "--pipe-mode", "--rate", (log2(it) * 50).roundToInt().coerceIn(-100, 100).toString()) }
                there("espeak-ng") -> Program { listOf("espeak-ng", "--stdin", "-s", (WORDS_A_MINUTE * it).roundToInt().toString()) }
                else -> null
            }
        }
        private const val WORDS_A_MINUTE = 180
    }

    /** A program that reads what it says from its input, so that no text of a book is ever part of a command. */
    private class Program(private val names: () -> List<String> = ::emptyList, private val command: (Float) -> List<String>) : Voice {
        override fun voices() = names()

        override suspend fun say(words: String, speed: Float) {
            runInterruptible(Dispatchers.IO) {
                val runs = ProcessBuilder(command(speed)).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
                try {
                    runs.outputStream.use { it.write(words.toByteArray()) }
                    runs.waitFor(LONGEST_MINUTES, TimeUnit.MINUTES)
                } finally {
                    runs.destroy()
                }
            }
        }
    }
}

/** Nobody reads a sentence this long: then the voice hangs. */
private const val LONGEST_MINUTES = 5L
