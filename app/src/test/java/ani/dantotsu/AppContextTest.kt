package ani.dantotsu

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertSame
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppContextTest {
    /** It was only set by the background check, so the saved episode and chapter lists were never written otherwise. */
    @Test
    fun theContextIsThereAsSoonAsTheAppIs() {
        val (instance, context) = App.instance to App.context
        try {
            val app = App()
            assertSame(app, App.context)
        } finally {
            App.instance = instance
            App.context = context
        }
    }
}
