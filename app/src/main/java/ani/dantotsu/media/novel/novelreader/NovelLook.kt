package ani.dantotsu.media.novel.novelreader

/** The paper a novel is read on, and its ink, for the day and for the night. */
data class NovelReaderTheme(
    val name: String,
    val lightFg: Int,
    val lightBg: Int,
    val darkFg: Int,
    val darkBg: Int
) {
    constructor(name: String, light: Long, dark: Long) : this(name, BLACK, light.toInt(), WHITE, dark.toInt())

    /** The colour of the paper and of the ink. */
    fun colours(dark: Boolean, black: Boolean): Pair<Int, Int> =
        if (black) BLACK to WHITE else if (dark) darkBg to darkFg else lightBg to lightFg

    companion object {
        private const val BLACK = 0xFF000000.toInt()
        private const val WHITE = 0xFFFFFFFF.toInt()
    }
}

object NovelLook {
    val themes = listOf(
        NovelReaderTheme("Default", 0xFFFFFFFF, 0xFF121212),
        NovelReaderTheme("Forest", 0xFFE7F6E7, 0xFF084D08),
        NovelReaderTheme("Ocean", 0xFFE4F0F9, 0xFF0A2E3E),
        NovelReaderTheme("Sunset", 0xFFFDEDE6, 0xFF441517),
        NovelReaderTheme("Desert", 0xFFFDF5E6, 0xFF523B19),
        NovelReaderTheme("Galaxy", 0xFFF2F2F2, 0xFF000000),
    )

    fun theme(name: String): NovelReaderTheme = themes.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: themes.first()

    val fonts = listOf("Default", "Sans-Serif", "Serif", "Monospace", "Poppins", "OpenDyslexic", "Cursive", "AccessibleDfA", "IA Writer Duospace")

    /** In percent. */
    const val LEAST_SIZE = 50
    const val LARGEST_SIZE = 300

    /** How much wider or narrower than usual the edges beside the text are. */
    fun marginFactor(margin: Float): Double = when {
        margin in 0.001f..0.4f -> (margin / 0.06).coerceIn(0.2, 4.0)
        margin > 0.4f -> margin.toDouble().coerceIn(0.2, 4.0)
        else -> 1.0
    }
}
