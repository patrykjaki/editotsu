package ani.dantotsu.media.novel.novelreader

import android.view.KeyEvent
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import ani.dantotsu.others.webview.PageClient

/**
 * Android may end the process that draws book pages, and ends the whole app with it unless every
 * page's client says it copes. Readium's clients don't, so this one stands in front of them and
 * passes on what they handle.
 */
internal class PageProcessClient(
    private val readium: WebViewClient,
    private val onGone: (WebView) -> Unit,
) : PageClient() {
    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
        readium.shouldOverrideUrlLoading(view, request)

    override fun shouldOverrideKeyEvent(view: WebView, event: KeyEvent): Boolean =
        readium.shouldOverrideKeyEvent(view, event)

    override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
        readium.shouldInterceptRequest(view, request)

    override fun onPageFinished(view: WebView, url: String?) = readium.onPageFinished(view, url)

    /** The navigator is replaced as a whole and takes its lost pages with it. */
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        onGone(view)
        return true
    }
}

/** A page that ends its process every time it is drawn must not be reopened forever. */
internal class ReopenLimit(private val times: Int = 3, private val withinMs: Long = 60_000) {
    private val reopened = ArrayDeque<Long>()

    fun allows(nowMs: Long): Boolean {
        while (reopened.isNotEmpty() && nowMs - reopened.first() > withinMs) reopened.removeFirst()
        if (reopened.size >= times) return false
        reopened.addLast(nowMs)
        return true
    }
}
