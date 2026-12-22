package ani.dantotsu.download

import android.Manifest
import android.app.Service
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.ActivityCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import ani.dantotsu.R
import eu.kanade.tachiyomi.data.notification.Notifications

/** Puts a download service in the foreground and returns its notification, to update as it goes. */
fun Service.startDownloadForeground(id: Int, title: String, max: Int = 0): NotificationCompat.Builder {
    val builder = NotificationCompat.Builder(this, Notifications.CHANNEL_DOWNLOADER_PROGRESS).apply {
        setContentTitle(title)
        setSmallIcon(R.drawable.ic_download_24)
        priority = NotificationCompat.PRIORITY_DEFAULT
        setOnlyAlertOnce(true)
        setProgress(max, 0, false)
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        startForeground(id, builder.build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
    } else {
        startForeground(id, builder.build())
    }
    return builder
}

/** How many downloads are left, on the notification from [startDownloadForeground]. */
fun Service.showPendingDownloads(id: Int, builder: NotificationCompat.Builder, pending: Int) {
    builder.setContentText(if (pending > 0) "Pending downloads: $pending" else "All downloads completed")
    val allowed = ActivityCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
    if (allowed == PackageManager.PERMISSION_GRANTED) NotificationManagerCompat.from(this).notify(id, builder.build())
}
