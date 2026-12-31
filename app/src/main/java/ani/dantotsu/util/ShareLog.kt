package ani.dantotsu.util

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.FileProvider
import ani.dantotsu.BuildConfig
import ani.dantotsu.snackString

fun Logger.shareLog(context: Context) {
    if (file == null) {
        snackString("No log file found")
        return
    }
    val shareIntent = Intent(Intent.ACTION_SEND)
    shareIntent.type = "text/plain"
    shareIntent.putExtra(
        Intent.EXTRA_STREAM,
        FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.provider",
            file!!
        )
    )
    shareIntent.putExtra(Intent.EXTRA_SUBJECT, "Log file")
    shareIntent.putExtra(Intent.EXTRA_TEXT, "Log file")
    shareIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(shareIntent, "Share log file"))
}
