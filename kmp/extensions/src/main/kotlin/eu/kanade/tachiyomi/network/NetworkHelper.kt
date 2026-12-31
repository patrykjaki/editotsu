package eu.kanade.tachiyomi.network

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** What extensions get their connection from; the names are the ones they call. */
class NetworkHelper {
    val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(MemoryCookies())
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(2, TimeUnit.MINUTES)
        .addInterceptor { chain ->
            val request = chain.request()
            val named = if (!request.header("User-Agent").isNullOrEmpty()) request
            else request.newBuilder().header("User-Agent", defaultUserAgentProvider()).build()
            chain.proceed(named)
        }
        .build()

    @Deprecated("The regular client handles Cloudflare by default")
    @Suppress("UNUSED")
    val cloudflareClient: OkHttpClient = client

    companion object {
        fun defaultUserAgentProvider() =
            "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/144.0.0.0 Safari/537.36"
    }
}

/** Kept until the app is closed. */
private class MemoryCookies : CookieJar {
    private val cookies = ConcurrentHashMap<String, Cookie>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) =
        cookies.forEach { this.cookies["${it.domain}|${it.path}|${it.name}"] = it }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return cookies.values.filter { it.expiresAt > now && it.matches(url) }
    }
}
