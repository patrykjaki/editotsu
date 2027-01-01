package ani.dantotsu.media.manga

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** When a chapter came out: "2 hours ago", later the day. Empty when its source doesn't know. */
fun chapterDate(timestamp: Long?): String {
    timestamp ?: return "" // Return empty string if timestamp is null

    val targetDate = Date(timestamp)

    if (targetDate < Date(946684800000L)) { // January 1, 2000 (who want dates before that?)
        return ""
    }

    val currentDate = Date()
    val difference = currentDate.time - targetDate.time

    return when (val daysDifference = difference / (1000 * 60 * 60 * 24)) {
        0L -> {
            val hoursDifference = difference / (1000 * 60 * 60)
            val minutesDifference = (difference / (1000 * 60)) % 60

            when {
                hoursDifference > 0 -> "$hoursDifference hour${if (hoursDifference > 1) "s" else ""} ago"
                minutesDifference > 0 -> "$minutesDifference minute${if (minutesDifference > 1) "s" else ""} ago"
                else -> "Just now"
            }
        }

        1L -> "1 day ago"
        in 2..6 -> "$daysDifference days ago"
        else -> SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(targetDate)
    }
}
