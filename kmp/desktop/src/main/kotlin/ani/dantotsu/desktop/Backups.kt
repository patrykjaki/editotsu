package ani.dantotsu.desktop

import ani.dantotsu.BuildConfig
import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.settings.data.BackupCandidate
import ani.dantotsu.settings.data.autoBackupIntervalHours
import ani.dantotsu.settings.data.plaintextBackupAllowlist
import ani.dantotsu.settings.data.selectBackupsToPrune
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.internal.wrapBackupEnvelope
import ani.dantotsu.util.Logger
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Backups that the app makes by itself while it runs, as often as chosen. What is in them and how many stay follows the Android app. */
object Backups {
    private const val AUTO = "editotsu_autobackup_"
    private lateinit var folder: File

    /** In the app's own folder: the system asks nobody for that, and no other place is filled without a word. */
    fun start(data: File) {
        folder = data.resolve("backups")
        thread(name = "backups", isDaemon = true) {
            while (true) {
                runCatching { if (isDue(System.currentTimeMillis())) make() }.onFailure { Logger.log("Automatic backup failed: $it") }
                Thread.sleep(TimeUnit.MINUTES.toMillis(10))
            }
        }
    }

    internal fun isDue(now: Long): Boolean {
        val hours = autoBackupIntervalHours(PrefManager.getVal(PrefName.AutoBackupInterval))
        return hours > 0 && now - PrefManager.getVal<Long>(PrefName.LastAutoBackupTimestamp) >= TimeUnit.HOURS.toMillis(hours)
    }

    internal fun make(into: File = folder) {
        into.mkdirs()
        val now = System.currentTimeMillis()
        write(into.resolve("$AUTO${stamp(now)}.ani"), wrapBackupEnvelope(PrefManager.exportAllPrefs(plaintextBackupAllowlist()), BuildConfig.VERSION_NAME, now).toByteArray())
        PrefManager.setVal(PrefName.LastAutoBackupTimestamp, now)
        val mine = into.listFiles { file -> file.isFile && file.name.startsWith(AUTO) && file.name.endsWith(".ani") }.orEmpty()
        selectBackupsToPrune(mine.map { BackupCandidate(it.name, it.lastModified()) }, PrefManager.getVal(PrefName.AutoBackupMaxCopies)).forEach { into.resolve(it.name).delete() }
    }

    fun stamp(time: Long = System.currentTimeMillis()): String = SimpleDateFormat("yyyy-MM-dd_HH-mm", Locale.getDefault()).format(Date(time))

    /** All of it or nothing: half a backup is worse than none. */
    fun write(file: File, bytes: ByteArray) {
        val half = File(file.path + ".part")
        try {
            half.writeBytes(bytes)
            Files.move(half.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
        } finally {
            half.delete()
        }
    }
}

/** Ends the app and opens it again as it was started. Something else has to wait for its end, as only one of it can be open. */
fun restartApp() {
    val me = ProcessHandle.current()
    if (Windows.here) {
        // Without Editotsu.exe this is Java, and Windows doesn't say what that was started with. Editotsu.bat knows.
        val exe = System.getProperty("editotsu.exe")
        val program = exe ?: System.getProperty("editotsu.folder")?.let { File(it, "Editotsu.bat").canonicalPath } ?: return
        // Hidden is only the black window that a .bat has.
        val start = "Wait-Process -Id ${me.pid()} -ErrorAction SilentlyContinue; Start-Process '${program.replace("'", "''")}'" + if (exe == null) " -WindowStyle Hidden" else ""
        ProcessBuilder("powershell", "-NoProfile", "-WindowStyle", "Hidden", "-Command", start).start()
        kotlin.system.exitProcess(0)
    }
    val program = me.info().command().orElse(null) ?: return
    val words = me.info().arguments().map { it.toList() }.orElse(emptyList())
    ProcessBuilder(listOf("/bin/sh", "-c", "while kill -0 ${me.pid()} 2>/dev/null; do sleep 0.1; done; exec \"$@\"", "sh", program) + words)
        .redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
    kotlin.system.exitProcess(0)
}

fun tell(words: Int, vararg with: Any) = ani.dantotsu.toast(currContext()?.getString(words, *with))
