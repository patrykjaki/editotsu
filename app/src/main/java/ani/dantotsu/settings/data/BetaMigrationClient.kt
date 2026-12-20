package ani.dantotsu.settings.data

import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.util.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Client helper for Editotsu stable (`ani.editotsu`) to detect and import data from a
 * same-signature `ani.editotsu.beta` install via [BetaMigrationProvider].
 */
object BetaMigrationClient {

    /** True when Editotsu beta (`ani.editotsu.beta`) is installed alongside this app. */
    fun isBetaInstalled(context: Context): Boolean {
        if (context.packageName == BetaMigrationProvider.BETA_PACKAGE) return false
        return runCatching {
            context.packageManager.getPackageInfo(BetaMigrationProvider.BETA_PACKAGE, 0)
            true
        }.getOrDefault(false)
    }

    /** True when a beta install signed with the same certificate is present and reachable. */
    fun hasMigratableBeta(context: Context): Boolean {
        if (context.packageName == BetaMigrationProvider.BETA_PACKAGE) return false
        val sigOk = runCatching {
            context.packageManager.checkSignatures(
                context.packageName,
                BetaMigrationProvider.BETA_PACKAGE,
            ) == PackageManager.SIGNATURE_MATCH
        }.getOrDefault(false)
        if (!sigOk) return false
        val uri = Uri.parse("content://${BetaMigrationProvider.authorityFor(BetaMigrationProvider.BETA_PACKAGE)}")
        return runCatching {
            context.contentResolver.call(uri, BetaMigrationProvider.METHOD_PING, null, null) != null
        }.getOrDefault(false)
    }

    /** Streams the signed beta migration envelope via ContentProvider pipe and opens the restore confirmation flow. */
    fun importFromBeta(activity: Activity): Boolean {
        if (!hasMigratableBeta(activity)) return false
        val uri = Uri.parse("content://${BetaMigrationProvider.authorityFor(BetaMigrationProvider.BETA_PACKAGE)}/export")
        val bytes = runCatching {
            activity.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.onFailure {
            Logger.log("Beta migration export failed: ${it.message}")
        }.getOrNull() ?: return false
        if (bytes.isEmpty()) return false
        BackupRestore.restore(
            activity = activity,
            bytes = bytes,
            name = "beta_migration.ani",
            confirm = true,
        )
        return true
    }

    /**
     * Reads the signed beta migration envelope off the main thread and opens the restore
     * confirmation flow. Marks onboarding done and post-migration steps pending right before
     * restarting after apply.
     */
    fun importFromBetaAsync(
        activity: FragmentActivity,
        onFinished: ((Boolean) -> Unit)? = null,
    ) {
        val appContext = activity.applicationContext
        val uri = Uri.parse("content://${BetaMigrationProvider.authorityFor(BetaMigrationProvider.BETA_PACKAGE)}/export")
        activity.lifecycleScope.launch {
            val bytes = withContext(Dispatchers.IO) {
                if (!hasMigratableBeta(appContext)) return@withContext null
                runCatching {
                    appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.onFailure {
                    Logger.log("Beta migration export failed: ${it.message}")
                }.getOrNull()
            }
            if (activity.isFinishing || activity.isDestroyed) return@launch
            if (bytes == null || bytes.isEmpty()) {
                toast(R.string.beta_migration_failed)
                onFinished?.invoke(false)
                return@launch
            }
            BackupRestore.restore(
                activity = activity,
                bytes = bytes,
                name = "beta_migration.ani",
                confirm = true,
                onBeforeRestart = {
                    PrefManager.setVal(PrefName.OnboardingDone, true)
                    PrefManager.setVal(PrefName.BetaMigrationPostStepsPending, true)
                },
            )
            onFinished?.invoke(true)
        }
    }
}
