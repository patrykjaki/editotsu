package com.lagradost.cloudstream3.network

import android.webkit.CookieManager
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import okhttp3.Headers
import okhttp3.Interceptor
import okhttp3.Response

/** Plugins add it to their requests. The app's own client already passes Cloudflare's checks for them. */
class CloudflareKiller : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = chain.proceed(chain.request())

    /** What a player needs to open [url] as the same visitor. */
    fun getCookieHeaders(url: String): Headers = Headers.Builder().apply {
        add("user-agent", PrefManager.getVal<String>(PrefName.DefaultUserAgent))
        CookieManager.getInstance().getCookie(url)?.let { add("cookie", it) }
    }.build()
}
