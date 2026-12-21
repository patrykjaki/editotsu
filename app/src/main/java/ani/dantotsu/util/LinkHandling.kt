package ani.dantotsu.util

import android.content.Context
import android.content.Intent
import android.content.pm.verify.domain.DomainVerificationManager
import android.content.pm.verify.domain.DomainVerificationUserState
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import ani.dantotsu.tryWith

/** AniList and MAL web links opening in the app, which Android 12+ leaves for the user to turn on. */
@RequiresApi(Build.VERSION_CODES.S)
object LinkHandling {

    /** True when Android already opens every site the app declares in the app. */
    fun isOn(context: Context): Boolean = runCatching {
        val state = context.getSystemService(DomainVerificationManager::class.java)
            ?.getDomainVerificationUserState(context.packageName) ?: return false
        state.isLinkHandlingAllowed && state.hostToStateMap.isNotEmpty() &&
            state.hostToStateMap.values.none { it == DomainVerificationUserState.DOMAIN_STATE_NONE }
    }.getOrDefault(false)

    fun openSettings(context: Context) {
        tryWith(true) {
            context.startActivity(
                Intent(Settings.ACTION_APP_OPEN_BY_DEFAULT_SETTINGS, Uri.parse("package:${context.packageName}"))
            )
        }
    }
}
