package ani.dantotsu.guards

import ani.dantotsu.connections.discord.ProductionCleanupBackend
import eu.kanade.tachiyomi.network.AndroidCookieJar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.Config
import java.io.File

/**
 * Loading the browser engine takes long and blocks the main thread. Nothing that runs while the
 * app starts may load it, or the splash screen stands still, worst of all on the very first start.
 */
@RunWith(RobolectricTestRunner::class)
// Only these two startup components are under test. The real application launches extension
// scans that may outlive Robolectric's ActivityThread when the sandbox is torn down.
@Config(application = android.app.Application::class, shadows = [AppStartGuardTest.EngineIsOffLimits::class])
class AppStartGuardTest {

    @Implements(className = "android.webkit.WebViewFactory", isInAndroidSdk = false)
    class EngineIsOffLimits {
        companion object {
            @JvmStatic
            @Implementation
            fun getProvider(): Any = throw AssertionError("the browser engine was loaded")
        }
    }

    @Test
    fun `cookie jar does not load the engine when it is created`() {
        val jar = AndroidCookieJar()
        val manager = AndroidCookieJar::class.java.getDeclaredField("manager\$delegate")
            .apply { isAccessible = true }.get(jar) as Lazy<*>
        assertFalse(manager.isInitialized())
    }

    @Test
    fun `cleanup on a new install does not load the engine`() {
        val context = RuntimeEnvironment.getApplication()
        assertFalse(File(context.applicationInfo.dataDir, "app_webview").exists())
        var result: Boolean? = null
        ProductionCleanupBackend(context).deleteWebViewOrigin("https://example.com") { result = it }
        assertEquals(true, result)
    }
}
