package ani.dantotsu.util

import org.junit.After
import org.junit.Assert.assertSame
import org.junit.Test

class FinalExceptionHandlerTest {
    private val before = Thread.getDefaultUncaughtExceptionHandler()

    @After
    fun restore() = Thread.setDefaultUncaughtExceptionHandler(before)

    @Test
    fun `comes back after a web view took its place`() {
        val ours = FinalExceptionHandler().also { it.install() }
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        ours.install()
        assertSame(ours, Thread.getDefaultUncaughtExceptionHandler())
    }
}
