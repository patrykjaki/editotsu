package ani.dantotsu.util

import android.content.Intent
import android.util.Log
import ani.dantotsu.App
import ani.dantotsu.connections.crashlytics.CrashlyticsInterface
import ani.dantotsu.others.CrashActivity
import ani.dantotsu.util.Logger.getDeviceAndAppInfo
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import kotlin.system.exitProcess

class FinalExceptionHandler : Thread.UncaughtExceptionHandler {
    private val defaultUEH = Thread.getDefaultUncaughtExceptionHandler()
    // Both strings go into one Intent (UTF-16 in the Binder parcel, about 1 MB max per
    // transaction); 48K chars each keeps the pair near 200 KB.
    private val MAX_STACK_TRACE_SIZE = 48_000

    override fun uncaughtException(t: Thread, e: Throwable) {
        val stackTraceString = Log.getStackTraceString(e)
        Injekt.get<CrashlyticsInterface>().logException(e)

        if (App.instance?.applicationContext != null) {
            App.instance?.applicationContext?.let { ctx ->
                val lastLoadedActivity = App.instance?.mFTActivityLifecycleCallbacks?.lastActivity

                // --- crash report (same as before) ---
                val report = StringBuilder()
                report.append(getDeviceAndAppInfo())
                report.append("Thread: ${t.name}\n")
                report.append("Activity: ${lastLoadedActivity}\n")
                report.append("Exception: ${e.message}\n")
                report.append("Stack trace:\n")
                report.append(stackTraceString)
                val reportString = report.toString()
                Logger.uncaughtException(t, Error(reportString))

                // --- logcat snapshot taken at crash time ---
                val logcatString = Logger.readLogcat()

                val intent = Intent(ctx, CrashActivity::class.java)

                val trimmedReport = if (reportString.length > MAX_STACK_TRACE_SIZE)
                    reportString.substring(0, MAX_STACK_TRACE_SIZE)
                else reportString

                // Logcat gets its own size budget so it never crowds out the stack trace
                val trimmedLogcat = if (logcatString.length > MAX_STACK_TRACE_SIZE)
                    logcatString.substring(logcatString.length - MAX_STACK_TRACE_SIZE)
                else logcatString

                intent.putExtra("stackTrace", trimmedReport)
                intent.putExtra("logcat", trimmedLogcat)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                ctx.startActivity(intent)
            }
        } else {
            Logger.log("App context is null")
            Logger.uncaughtException(t, e)
        }

        defaultUEH?.uncaughtException(t, e)
        android.os.Process.killProcess(android.os.Process.myPid())
        exitProcess(10)
    }
}
