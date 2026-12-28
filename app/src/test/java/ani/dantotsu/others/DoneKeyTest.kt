package ani.dantotsu.others

import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import ani.dantotsu.onDone
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class DoneKeyTest {
    private var runs = 0
    private val field = EditText(ApplicationProvider.getApplicationContext()).apply {
        isSingleLine = true
        imeOptions = EditorInfo.IME_ACTION_DONE
        onDone { runs++ }
    }

    @Test
    fun `the keyboard's done key runs it once`() {
        field.onEditorAction(EditorInfo.IME_ACTION_DONE)
        assertEquals(1, runs)
    }

    @Test
    fun `a hardware Enter runs it once, not on press and release`() {
        field.onKeyDown(KeyEvent.KEYCODE_ENTER, KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        field.onKeyUp(KeyEvent.KEYCODE_ENTER, KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
        assertEquals(1, runs)
    }

    @Test
    fun `other keys don't`() {
        field.onEditorAction(EditorInfo.IME_ACTION_NEXT)
        assertEquals(0, runs)
    }
}
