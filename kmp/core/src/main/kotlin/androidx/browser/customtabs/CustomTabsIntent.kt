package androidx.browser.customtabs

import android.content.Context
import android.net.Uri
import ani.dantotsu.openLinkInBrowser

/** Opens the page in the person's own browser. */
class CustomTabsIntent private constructor() {
    fun launchUrl(context: Context, url: Uri) = openLinkInBrowser(url.toString())

    class Builder {
        fun setShowTitle(show: Boolean) = this
        fun build() = CustomTabsIntent()
    }
}
