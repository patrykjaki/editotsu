package ani.dantotsu.settings.data

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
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
import java.io.File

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
    fun hasMigratableBeta(context: Context): Boolean = ping(context) != null

    private fun ping(context: Context): Bundle? {
        if (context.packageName == BetaMigrationProvider.BETA_PACKAGE) return null
        val sigOk = runCatching {
            context.packageManager.checkSignatures(
                context.packageName,
                BetaMigrationProvider.BETA_PACKAGE,
            ) == PackageManager.SIGNATURE_MATCH
        }.getOrDefault(false)
        if (!sigOk) return null
        return runCatching {
            context.contentResolver.call(betaUri(), BetaMigrationProvider.METHOD_PING, null, null)
        }.getOrNull()
    }

    private fun betaUri(path: String = ""): Uri =
        Uri.parse("content://${BetaMigrationProvider.authorityFor(BetaMigrationProvider.BETA_PACKAGE)}/$path")

    /** What the beta handed over; [staging] holds its extension files, null when it could not send them. */
    private class Export(val settings: ByteArray, val staging: File?)

    private fun readExport(context: Context): Export? {
        val reply = ping(context) ?: return null
        val settings = runCatching {
            context.contentResolver.openInputStream(betaUri(BetaMigrationProvider.PATH_EXPORT))
                ?.use { it.readBytes() }
        }.onFailure {
            Logger.log("Beta migration export failed: ${it.message}")
        }.getOrNull()?.takeIf { it.isNotEmpty() } ?: return null
        val staging = if (!reply.getBoolean(BetaMigrationProvider.EXTRA_HAS_FILES)) null else runCatching {
            File(context.cacheDir, "beta_move").also { dir ->
                context.contentResolver.openInputStream(betaUri(BetaMigrationProvider.PATH_FILES))!!
                    .use { BetaMigrationFiles.stage(it, dir) }
            }
        }.onFailure {
            Logger.log("Beta migration files failed: ${it.message}")
        }.getOrNull()
        return Export(settings, staging)
    }

    /** Puts the staged extensions and plugins in place; false when some may be missing. */
    private fun installFiles(context: Context, staging: File?): Boolean {
        if (staging == null) return false
        return runCatching {
            PrefManager.setVal(
                PrefName.CloudstreamInstalledPlugins,
                BetaMigrationFiles.install(
                    staging,
                    context.filesDir,
                    PrefManager.getVal(PrefName.CloudstreamInstalledPlugins),
                ),
            )
        }.onFailure {
            Logger.log("Beta migration files not installed: ${it.message}")
        }.isSuccess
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
        activity.lifecycleScope.launch {
            val export = withContext(Dispatchers.IO) { readExport(appContext) }
            if (activity.isFinishing || activity.isDestroyed) return@launch
            if (export == null) {
                toast(R.string.beta_migration_failed)
                onFinished?.invoke(false)
                return@launch
            }
            BackupRestore.restore(
                activity = activity,
                bytes = export.settings,
                name = "beta_migration.ani",
                confirm = true,
                fromBeta = true,
                arrivingPackages = export.staging?.let(BetaMigrationFiles::stagedPackages).orEmpty(),
                onBeforeRestart = {
                    PrefManager.setVal(
                        PrefName.BetaMigrationFilesCopied, installFiles(appContext, export.staging)
                    )
                    PrefManager.setVal(PrefName.OnboardingDone, true)
                    PrefManager.setVal(PrefName.BetaMigrationPostStepsPending, true)
                },
            )
            onFinished?.invoke(true)
        }
    }
}
