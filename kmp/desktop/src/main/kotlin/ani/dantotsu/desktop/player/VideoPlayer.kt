package ani.dantotsu.desktop.player

/** What plays the video: mpv in the page, or a program of its own beside Editotsu. Both are spoken to in mpv's words. */
interface VideoPlayer : AutoCloseable {
    /** With mpv's options for this one file. False when it was refused. */
    fun load(address: String, options: String): Boolean
    fun command(vararg words: String): Boolean
    operator fun set(name: String, value: String)
    operator fun get(name: String): String?
}
