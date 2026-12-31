package ani.dantotsu.notifications.comment

/** Only the kinds: they are part of what is saved. The work in the background is Android's. */
object CommentNotificationWorker {
    enum class NotificationType(val id: String) {
        COMMENT_REPLY("comments_channel"),
        COMMENT_WARNING("comment_warning_channel"),
        DANTOTSU_UPDATE("app_global"),
        NO_NOTIFICATION("no_notification"),
        UNKNOWN("unknown"),
    }
}
