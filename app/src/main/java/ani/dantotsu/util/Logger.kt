package ani.dantotsu.util

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import ani.dantotsu.App
import ani.dantotsu.BuildConfig
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger.getDeviceAndAppInfo
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.Date
import java.util.concurrent.Executors

object Logger {
    var file: File? = null
    private val loggerExecutor by lazy {
        Executors.newSingleThreadExecutor { r ->
            Thread(r, "LoggerExecutor").apply { isDaemon = true }
        }
    }

    fun init(context: Context) {
        try {
            if (!PrefManager.getVal<Boolean>(PrefName.LogToFile) || file != null) return
            file = File(context.getExternalFilesDir(null), "log.txt")
            if (file?.exists() == true) {
                if (file!!.length() > 1024 * 1024 * 5) { // 5 MB
                    file?.delete()
                    file?.createNewFile()
                }
            } else {
                file?.createNewFile()
            }
            file?.appendText("log started\n")
            file?.appendText(getDeviceAndAppInfo())

        } catch (e: Exception) {
            runCatching { Injekt.get<CrashlyticsInterface>().logException(e) }
            file = null
        }
    }

    internal var testLogSink: ((String) -> Unit)? = null

    fun log(message: String) {
        testLogSink?.invoke(message)
        val targetFile = file ?: run {
            try { Log.d("Internal Logger", message) } catch (e: Throwable) {}
            return
        }
        val trace = Thread.currentThread().stackTrace.getOrNull(3)
        loggerExecutor.execute {
            runCatching {
                // 0.5 composition keeps the established multi-line field-log
                // format (log consumers parse it); lane improvements retained.
                val className = trace?.className ?: "Unknown"
                val methodName = trace?.methodName ?: "Unknown"
                val lineNumber = trace?.lineNumber ?: 0
                targetFile.appendText("date/time: ${Date()} | $className.$methodName($lineNumber)\n")
                targetFile.appendText("message: $message\n-\n")
            }
        }
    }

    fun log(level: Int, message: String, tag: String = "Internal Logger") {
        val trace = Thread.currentThread().stackTrace.getOrNull(3)
        loggerExecutor.execute {
            runCatching {
                if (file == null) Log.println(level, tag, message)
                else {
                    val className = trace?.className ?: "Unknown"
                    val methodName = trace?.methodName ?: "Unknown"
                    val lineNumber = trace?.lineNumber ?: 0
                    file?.appendText("date/time: ${Date()} | $className.$methodName($lineNumber)\n")
                    file?.appendText("message: $message\n-\n")
                }
            }
        }
    }

    fun log(e: Exception) {
        loggerExecutor.execute {
            runCatching {
                if (file == null) e.printStackTrace() else {
                    file?.appendText("---------------------------Exception---------------------------\n")
                    file?.appendText("date/time: ${Date()} |  ${e.message}\n")
                    file?.appendText("trace: ${e.stackTraceToString()}\n")
                }
            }
        }
    }

    fun log(e: Throwable) {
        loggerExecutor.execute {
            runCatching {
                if (file == null) e.printStackTrace() else {
                    file?.appendText("---------------------------Exception---------------------------\n")
                    file?.appendText("date/time: ${Date()} |  ${e.message}\n")
                    file?.appendText("trace: ${e.stackTraceToString()}\n")
                }
            }
        }
    }

    fun uncaughtException(t: Thread, e: Throwable) {
        loggerExecutor.execute {
            runCatching {
                if (file == null) e.printStackTrace() else {
                    file?.appendText("---------------------------Uncaught Exception---------------------------\n")
                    file?.appendText("thread: ${t.name}\n")
                    file?.appendText("date/time: ${Date()} |  ${e.message}\n")
                    file?.appendText("trace: ${e.stackTraceToString()}\n")
                }
            }
        }
    }

    fun clearLog() {
        file?.delete()
        file = null
    }

    fun getDeviceAndAppInfo(): String {
        return buildString {
            append("Date/time: ${Date()}\n")
            append("Device: ${Build.MODEL}\n")
            append("OS version: ${Build.VERSION.RELEASE}\n")
            append("App version: ${BuildConfig.VERSION_NAME}\n")
            append("App version code: ${BuildConfig.VERSION_CODE}\n")
            append("SDK version: ${Build.VERSION.SDK_INT}\n")
            append("Manufacturer: ${Build.MANUFACTURER}\n")
            append("Brand: ${Build.BRAND}\n")
            append("Product: ${Build.PRODUCT}\n")
            append("Device: ${Build.DEVICE}\n")
            append("Hardware: ${Build.HARDWARE}\n")
            append("Host: ${Build.HOST}\n")
            append("ID: ${Build.ID}\n")
            append("Type: ${Build.TYPE}\n")
            append("User: ${Build.USER}\n")
            append("Tags: ${Build.TAGS}\n")
            append("Time: ${Build.TIME}\n")
            append("Radio: ${Build.getRadioVersion()}\n")
            append("Bootloader: ${Build.BOOTLOADER}\n")
            append("Board: ${Build.BOARD}\n")
            append("Fingerprint: ${Build.FINGERPRINT}\n")
            append("Supported ABIs: ${Build.SUPPORTED_ABIS.joinToString()}\n")
            append("Supported 32 bit ABIs: ${Build.SUPPORTED_32_BIT_ABIS.joinToString()}\n")
            append("Supported 64 bit ABIs: ${Build.SUPPORTED_64_BIT_ABIS.joinToString()}\n")
            append("Is emulator: ${Build.FINGERPRINT.contains("generic")}\n")
            append("--------------------------------\n")
        }
    }

    /**
     * Reads recent logcat output for the current process.
     * Capped at [maxLines] to avoid blowing past the Intent size limit.
     */
    fun readLogcat(maxLines: Int = 500): String {
        return try {
            val pid = android.os.Process.myPid()
            // -d  → dump and exit (non-blocking)
            // --pid → only lines from our process (API 24+, falls back gracefully on older)
            val process = Runtime.getRuntime().exec(
                arrayOf("logcat", "-d", "--pid=$pid", "-v", "time")
            )
            val reader = BufferedReader(InputStreamReader(process.inputStream))
            val lines = reader.readLines()
            reader.close()
            process.destroy()
            // Keep the tail so we get the lines closest to the crash
            lines.takeLast(maxLines).joinToString("\n")
        } catch (e: Exception) {
            "Failed to read logcat: ${e.message}"
        }
    }
}
