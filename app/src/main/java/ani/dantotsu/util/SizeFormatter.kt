package ani.dantotsu.util

object SizeFormatter {
    /** "0 B" for nothing yet, otherwise the app's one size format. */
    fun formatBytes(bytes: Long): String =
        if (bytes <= 0) "0 B" else ani.dantotsu.settings.data.formatStorageSize(bytes)

    fun formatSpeed(bytesPerSecond: Long): String =
        if (bytesPerSecond <= 0) "0 KB/s" else "${ani.dantotsu.settings.data.formatStorageSize(bytesPerSecond)}/s"

    fun estimateTotalBytesByPercent(downloadedBytes: Long, percent: Int): Long {
        if (downloadedBytes <= 0L || percent <= 0) return -1L
        return downloadedBytes * 100L / percent
    }

    fun estimateTotalBytesByFraction(downloadedBytes: Long, completedParts: Int, totalParts: Int): Long {
        if (downloadedBytes <= 0L || completedParts <= 0 || totalParts <= 0) return -1L
        return downloadedBytes * totalParts.toLong() / completedParts.toLong()
    }

    fun formatDownloadProgress(
        progress: Int,
        downloadedBytes: Long,
        estimatedTotalBytes: Long,
    ): String {
        val hasDownloaded = downloadedBytes > 0L
        val hasEstimatedTotal = estimatedTotalBytes > 0L
        return when {
            hasDownloaded && hasEstimatedTotal ->
                "Downloading: $progress% (${formatBytes(downloadedBytes)} / ${formatBytes(estimatedTotalBytes)} est.)"
            hasEstimatedTotal ->
                "Downloading: $progress% (~${formatBytes(estimatedTotalBytes)} est.)"
            else ->
                "Downloading: $progress%"
        }
    }
}
