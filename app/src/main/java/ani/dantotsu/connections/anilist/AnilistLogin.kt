package ani.dantotsu.connections.anilist

import ani.dantotsu.R
import ani.dantotsu.connections.comments.CommentsAPI
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.util.Logger

/** What the link that AniList sends back changes, on every system. */
object AnilistLogin {
    /** Keeps the login of [link] when it was started from this app a short while ago. False when nothing changed. */
    fun finish(link: String?): Boolean {
        val token = AnilistLoginGate.parseToken(link)
        // Consume the pending login even when the link carries no token: one login, one callback.
        val pending = AnilistLoginGate.consume()
        if (token == null) {
            Logger.log("AniList login callback without a token")
            return false
        }
        if (!pending) {
            // Not started from this app, or started too long ago: keep the current login.
            Logger.log("AniList login callback ignored: no login pending")
            toast(R.string.anilist_login_not_started)
            return false
        }
        accept(token)
        return true
    }

    private fun accept(token: String) {
        val old = PrefManager.getVal(PrefName.AnilistToken, null as String?)
        if (old != token) {
            // A different account (or a new token) must not reuse the old identity, caches
            // or comments sign-in.
            if (!old.isNullOrEmpty()) Anilist.removeSavedToken(keepQueuedEdits = Anilist.sameAccount(old, token))
            else CommentsAPI.logout()
        }
        Anilist.token = token
        PrefManager.setVal(PrefName.AnilistToken, token)
    }
}
