package ani.dantotsu.themes

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Text without its own colour uses the theme's default text colours. Material hardcodes those to
 * baseline lilac greys, so the base theme has to point them at the active palette.
 */
class DefaultTextColorTest {

    private fun res(path: String): String =
        listOf(File("src/main/res/$path"), File("app/src/main/res/$path")).first { it.exists() }.readText()

    @Test
    fun defaultTextFollowsThePalette() {
        val base = res("values/themes.xml").substringAfter("name=\"Theme.Base\"").substringBefore("</style>")
        for ((attr, color, role) in listOf(
            Triple("textColorPrimary", "text_default_primary", "colorOnSurface"),
            Triple("textColorSecondary", "text_default_secondary", "colorOnSurfaceVariant"),
            // the one a plain TextView reads
            Triple("textColorTertiary", "text_default_secondary", "colorOnSurfaceVariant"),
        )) {
            assertTrue(attr, base.contains("<item name=\"android:$attr\">@color/$color</item>"))
            assertTrue(color, res("color/$color.xml").contains("android:color=\"?attr/$role\" />"))
        }
    }
}
