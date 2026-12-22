package ani.dantotsu.screenshots

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import androidx.appcompat.content.res.AppCompatResources
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * A button centres its icon's box together with its label, so an icon with empty space on one side
 * pushes both off centre. Icons beside a label must fill their box evenly.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ButtonIconBalanceTest {
    private val context = RuntimeEnvironment.getApplication()

    /** Empty space left of the drawing minus the space right of it, in units of a 24dp icon. */
    private fun lean(name: String): Float {
        val id = context.resources.getIdentifier(name, "drawable", context.packageName)
        val size = 240
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        AppCompatResources.getDrawable(context, id)!!.mutate().apply {
            setTint(Color.BLACK)
            setBounds(0, 0, size, size)
            draw(Canvas(bitmap))
        }
        val inked = (0 until size).filter { x -> (0 until size).any { y -> Color.alpha(bitmap.getPixel(x, y)) > 40 } }
        return (inked.first() - (size - 1 - inked.last())) * 24f / size
    }

    @Test
    fun `icons beside a button label are balanced`() {
        val button = Regex("<com\\.google\\.android\\.material\\.button\\.MaterialButton\\b.*?/>", RegexOption.DOT_MATCHES_ALL)
        val icon = Regex("app:icon=\"@drawable/(\\w+)\"")
        val leaning = File("src/main/res/layout").listFiles()!!.flatMap { file ->
            button.findAll(file.readText()).map { it.value }
                .filter { "android:text=" in it }
                .mapNotNull { icon.find(it)?.groupValues?.get(1) }
                .map { file.name to it }
        }.distinct().map { (file, name) -> "$file $name" to lean(name) }.filter { abs(it.second) > 1.5f }
        assertEquals(emptyList<Pair<String, Float>>(), leaning)
    }
}
