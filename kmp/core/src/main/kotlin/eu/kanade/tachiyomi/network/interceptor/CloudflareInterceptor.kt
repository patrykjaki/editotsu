package eu.kanade.tachiyomi.network.interceptor

import android.content.Context
import eu.kanade.tachiyomi.network.AndroidCookieJar
import okhttp3.Interceptor
import okhttp3.Response

/** The Android one solves a site's check in a WebView. There is none here yet, so the site's answer goes through as it is. */
@Suppress("UNUSED_PARAMETER")
class CloudflareInterceptor(context: Context, cookieManager: AndroidCookieJar, defaultUserAgentProvider: () -> String) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = chain.proceed(chain.request())
}

class CloudflareBypassException : Exception()
