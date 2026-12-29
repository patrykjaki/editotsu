package ani.dantotsu.settings.data

import java.io.File

/**
 * A finished backup waiting for the save picker. Kept in a private file and not in a field:
 * Android may recreate the screen or end the app while the picker is open.
 */
internal class PendingBackup(cacheDir: File) {
    private val file = File(cacheDir, "pending_backup")

    fun put(payload: ByteArray) = file.writeBytes(payload)

    /** The waiting backup, once; null when there is none. */
    fun take(): ByteArray? = try {
        if (file.isFile) file.readBytes() else null
    } finally {
        clear()
    }

    fun clear() {
        file.delete()
    }
}
