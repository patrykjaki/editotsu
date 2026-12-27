package ani.dantotsu.others.webview

import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Client for every web page in the app. Android may end the process that draws a page, for example when
 * memory is low, and ends the whole app with it unless the page is given up here.
 */
open class PageClient : WebViewClient() {
    override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
        (view.parent as? ViewGroup)?.removeView(view)
        view.destroy()
        return true
    }
}
