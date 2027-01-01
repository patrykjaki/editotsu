package ani.dantotsu.settings.data

import ani.dantotsu.BuildConfig
import ani.dantotsu.R
import ani.dantotsu.settings.saving.internal.BackupSection
import ani.dantotsu.settings.saving.internal.PreferenceKeystore
import ani.dantotsu.settings.saving.internal.PreferencePackager
import ani.dantotsu.settings.saving.internal.RestoreReplaces
import ani.dantotsu.settings.saving.internal.wrapBackupEnvelope

/**
 * A backup as a file. `.ani` is the plain JSON envelope; `.sani` is a 16-byte salt followed by
 * the envelope encrypted with the password (same format as the older Settings > Common export,
 * so those files still restore).
 */
object BackupFile {
    private const val SALT = 16

    /** Backup file contents for [sections]; encrypted when [password] is set. */
    fun create(sections: Set<BackupSection>, password: CharArray?): ByteArray {
        val envelope = wrapBackupEnvelope(
            PreferencePackager.packSections(sections),
            BuildConfig.VERSION_NAME,
            System.currentTimeMillis()
        )
        if (password == null) return envelope.toByteArray(Charsets.UTF_8)
        val salt = PreferenceKeystore.generateSalt()
        return salt + PreferenceKeystore.encryptWithPassword(password, envelope, salt)
    }

    fun isEncrypted(name: String) = name.endsWith(".sani")

    fun isPlain(name: String) = name.endsWith(".ani") || name.endsWith(".json")

    /** Long enough to hold something at all. */
    fun canDecrypt(bytes: ByteArray) = bytes.size > SALT

    /** Throws when the password is wrong. */
    fun decrypt(bytes: ByteArray, password: CharArray): String = PreferenceKeystore.decryptWithPassword(
        password, bytes.copyOfRange(SALT, bytes.size), bytes.copyOfRange(0, SALT)
    )

    /**
     * Passwords up to 16 characters are padded with '0' to 16, as the older export did, so its
     * files decrypt with the same password.
     */
    fun password(text: String): CharArray =
        if (text.length <= 16) CharArray(16) { '0' }.also { text.toCharArray(it) } else text.toCharArray()
}

/** How the list of what a restore replaces names it. */
val RestoreReplaces.label: Int
    get() = when (this) {
        RestoreReplaces.Logins -> R.string.restore_replaces_logins
        RestoreReplaces.AppLock -> R.string.restore_replaces_app_lock
        RestoreReplaces.Proxy -> R.string.restore_replaces_proxy
        RestoreReplaces.ExtensionRepos -> R.string.restore_replaces_repos
        RestoreReplaces.Settings -> R.string.restore_replaces_settings
        RestoreReplaces.History -> R.string.restore_replaces_history
    }
