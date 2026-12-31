package ani.dantotsu.connections.anilist

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.returnFromLogin
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.tryWithSuspend
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Login : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleAuthIntent()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthIntent()
    }

    private fun handleAuthIntent() {
        ThemeManager(this).applyTheme()
        AnilistCallback.handle(this, intent?.data?.toString())
    }
}

/** Finishes an AniList login from its redirect, then returns to the screen that started it. */
internal object AnilistCallback {
    fun handle(activity: AppCompatActivity, link: String?) {
        if (!AnilistLogin.finish(link)) return returnFromLogin(activity)
        // The screen we return to shows the account: load it first.
        activity.lifecycleScope.launch(Dispatchers.IO) {
            tryWithSuspend { Anilist.query.getUserData() }
            withContext(Dispatchers.Main) { returnFromLogin(activity) }
        }
    }
}
