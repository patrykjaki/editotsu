package ani.dantotsu.notifications

import android.content.Context
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.connections.anilist.api.Notification
import ani.dantotsu.connections.anilist.api.NotificationType
import ani.dantotsu.connections.anilist.fetchUserStatusLenient
import ani.dantotsu.connections.anilist.showFetchedStories
import ani.dantotsu.connections.comments.CommentsAPI
import ani.dantotsu.connections.comments.CommentsOptIn
import ani.dantotsu.currContext
import ani.dantotsu.home.status.StoriesVisibility
import ani.dantotsu.home.status.sortUserStatusList
import ani.dantotsu.home.status.storiesVisibility
import ani.dantotsu.media.Media
import ani.dantotsu.notifications.comment.CommentNotificationWorker
import ani.dantotsu.notifications.comment.CommentStore
import ani.dantotsu.notifications.comment.MediaNameFetch
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.notifications.subscription.SubscriptionStore
import ani.dantotsu.okHttpClient
import ani.dantotsu.parsers.AnimeSources
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.profile.User
import ani.dantotsu.profile.activity.ActivityItemBuilder
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Intervals in minutes, matching the Android app's notification workers. */
object AlertIntervals {
    val subscriptions = listOf(0, 480, 720, 1440)
    val anilist = listOf(0, 30, 60, 120, 240, 360, 720, 1440)
    val comments = listOf(0, 480, 720, 1440)

    fun minutesFor(intervals: List<Int>, pref: PrefName): Int =
        intervals.getOrElse(PrefManager.getVal<Int>(pref)) { 0 }

    fun label(context: Context, minutes: Int): String = when {
        minutes <= 0 -> context.getString(R.string.auto_backup_interval_off)
        minutes == 24 * 60 -> context.getString(R.string.auto_backup_interval_24h)
        minutes % 60 == 0 -> context.resources.getQuantityString(R.plurals.every_hours, minutes / 60, minutes / 60)
        else -> context.resources.getQuantityString(R.plurals.every_minutes, minutes, minutes)
    }

    fun labels(context: Context, intervals: List<Int>): List<String> = intervals.map { label(context, it) }
}

/** Shared classification and local store helpers for desktop notifications and subscriptions. */
object DesktopAlerts {
    private val customTypes = setOf(
        NotificationType.COMMENT_REPLY,
        NotificationType.COMMENT_WARNING,
        NotificationType.DANTOTSU_UPDATE,
        NotificationType.SUBSCRIPTION,
    )

    val anilistFilterableTypes: List<NotificationType> = NotificationType.entries.filter { it !in customTypes }

    val mediaSectionTypes: Set<String> = setOf(
        NotificationType.AIRING.value,
        NotificationType.MEDIA_MERGE.value,
        NotificationType.MEDIA_DELETION.value,
        NotificationType.MEDIA_DATA_CHANGE.value,
        NotificationType.RELATED_MEDIA_ADDITION.value,
    )

    fun isMediaNotification(notification: Notification): Boolean =
        notification.media != null || notification.notificationType == NotificationType.MEDIA_DELETION.value

    fun isUserNotification(notification: Notification): Boolean =
        notification.media == null && notification.notificationType != NotificationType.RELATED_MEDIA_ADDITION.value

    fun filterMuted(list: List<Notification>, mutedTypes: Set<String>): List<Notification> =
        if (mutedTypes.isEmpty()) list else list.filter { it.notificationType !in mutedTypes }

    fun totalUnread(commentsEnabled: Boolean): Int {
        val local = PrefManager.getVal<Int>(PrefName.UnreadSubscriptionNotifications) +
            if (commentsEnabled) PrefManager.getVal<Int>(PrefName.UnreadCommentNotifications) else 0
        val anilist = maxOf(
            Anilist.unreadNotificationCount,
            PrefManager.getVal<Int>(PrefName.UnreadUserNotifications) + PrefManager.getVal<Int>(PrefName.UnreadMediaNotifications),
        )
        return anilist + local
    }

    fun subscriptionEpisodeText(context: Context, number: String, title: String?, isFiller: Boolean): String {
        val subtitle = SubscriptionHelper.episodeTitle(number, title)?.let { ": $it" } ?: ""
        val filler = if (isFiller) " [Filler]" else ""
        return context.getString(R.string.episode) + number + subtitle + filler + " " + context.getString(R.string.just_released)
    }

    fun subscriptionChapterText(context: Context, number: String): String =
        number + " " + context.getString(R.string.just_released)

    fun addSubscriptionAlert(entry: SubscriptionStore): Boolean {
        val current = PrefManager.getNullableVal<List<SubscriptionStore>>(PrefName.SubscriptionNotificationStore, null).orEmpty().toMutableList()
        if (current.any { it.title == entry.title && it.content == entry.content }) return false
        if (current.size >= 100) current.minByOrNull { it.time }?.let(current::remove)
        current.add(entry)
        PrefManager.setVal(PrefName.SubscriptionNotificationStore, current)
        return true
    }

    fun removeSubscriptionAlert(createdAtSeconds: Int, title: String? = null) {
        val current = PrefManager.getNullableVal<List<SubscriptionStore>>(PrefName.SubscriptionNotificationStore, null).orEmpty()
        val updated = current.filterNot { (it.time / 1000L).toInt() == createdAtSeconds && (title == null || it.title == title) }
        PrefManager.setVal(PrefName.SubscriptionNotificationStore, updated)
    }

    fun readSubscriptionAlerts(): List<Notification> =
        PrefManager.getNullableVal<List<SubscriptionStore>>(PrefName.SubscriptionNotificationStore, null)
            .orEmpty()
            .sortedByDescending { it.time }
            .filter { it.image != null }
            .mapIndexed { index, it ->
                Notification(
                    typename = it.type,
                    id = -1_000_000 - ((it.time / 1000L).toInt() xor (it.mediaId * 31) xor index),
                    commentId = it.mediaId,
                    mediaId = it.mediaId,
                    notificationType = it.type,
                    context = it.title + "\n" + it.content,
                    createdAt = (it.time / 1000L).toInt(),
                    image = it.image,
                    banner = it.banner ?: it.image,
                )
            }

    fun addCommentAlert(entry: CommentStore): Boolean {
        val current = PrefManager.getNullableVal<List<CommentStore>>(PrefName.CommentNotificationStore, null).orEmpty().toMutableList()
        if (current.any { it.content == entry.content }) return false
        if (current.size > 30) current.minByOrNull { it.time }?.let(current::remove)
        current.add(entry)
        PrefManager.setVal(PrefName.CommentNotificationStore, current)
        return true
    }

    fun removeCommentAlert(commentId: Int?, createdAtSeconds: Int? = null) {
        val current = PrefManager.getNullableVal<List<CommentStore>>(PrefName.CommentNotificationStore, null).orEmpty()
        val updated = current.filterNot {
            if (commentId != null) it.commentId == commentId
            else createdAtSeconds != null && (it.time / 1000L).toInt() == createdAtSeconds
        }
        PrefManager.setVal(PrefName.CommentNotificationStore, updated)
    }

    fun readCommentAlerts(): List<Notification> =
        PrefManager.getNullableVal<List<CommentStore>>(PrefName.CommentNotificationStore, null)
            .orEmpty()
            .sortedByDescending { it.time }
            .mapIndexed { index, it ->
                Notification(
                    typename = it.type.toString(),
                    id = -2_000_000 - ((it.commentId ?: 0) * 31 xor (it.time / 1000L).toInt() xor index),
                    commentId = it.commentId,
                    notificationType = it.type.toString(),
                    mediaId = it.mediaId,
                    context = it.title + "\n" + it.content,
                    createdAt = (it.time / 1000L).toInt(),
                )
            }

    /** Toggles subscription for [media] on [sourceName], saving baseline [latest] when turned on. */
    fun setSubscribed(media: Media, subscribed: Boolean, sourceName: String, latest: Float) {
        SubscriptionHelper.saveSubscription(media, subscribed)
        if (subscribed) {
            media.selected?.let { PrefManager.setCustomVal("Selected-${media.id}", it) }
            if (sourceName.isNotBlank()) SubscriptionHelper.saveSource(media.id, sourceName)
            SubscriptionHelper.saveLatest(media.id, maxOf(latest, media.userProgress?.toFloat() ?: 0f))
        }
    }

    /** Safe source name lookup that never throws when no extensions are installed. */
    fun sourceNameOf(sub: SubscriptionHelper.Companion.SubscribeMedia): String {
        SubscriptionHelper.subscribedSource(sub.id)?.takeIf { it.isNotBlank() }?.let { return it }
        return if (sub.isAnime) {
            if (AnimeSources.list.isNotEmpty()) SubscriptionHelper.getAnimeParser(sub.id).name else ""
        } else {
            if (MangaSources.list.isNotEmpty()) SubscriptionHelper.getMangaParser(sub.id).name else ""
        }
    }
}

/** Runs background subscription checks while the desktop app is open. */
object DesktopSubscriptionChecker {
    private val running = AtomicBoolean(false)

    suspend fun check(notify: (id: String, title: String, body: String) -> Unit): Int {
        if (!running.compareAndSet(false, true)) return 0
        try {
            return withContext(Dispatchers.IO) {
                val context = currContext() ?: return@withContext 0
                val subscriptions = SubscriptionHelper.getSubscriptions()
                if (subscriptions.isEmpty()) return@withContext 0
                val aired = SubscriptionHelper.airedLimits(subscriptions.values.filter { it.isAnime }.map { it.id })
                var added = 0
                for ((_, media) in subscriptions) {
                    val result: Pair<String, String>? = if (media.isAnime) {
                        if (AnimeSources.list.isEmpty()) null else {
                            val parser = SubscriptionHelper.getAnimeParser(media.id)
                            SubscriptionHelper.getEpisode(parser, media, aired[media.id])?.let { ep ->
                                DesktopAlerts.subscriptionEpisodeText(context, ep.number, ep.title, ep.isFiller) to ep.number
                            }
                        }
                    } else {
                        if (MangaSources.list.isEmpty()) null else {
                            val parser = SubscriptionHelper.getMangaParser(media.id)
                            SubscriptionHelper.getChapter(parser, media)?.let { ch ->
                                DesktopAlerts.subscriptionChapterText(context, ch.number) to ch.number
                            }
                        }
                    }
                    if (result != null) {
                        val (body, number) = result
                        val store = SubscriptionStore(media.name, body, media.id, image = media.image, banner = media.banner)
                        if (DesktopAlerts.addSubscriptionAlert(store)) {
                            added++
                            notify("sub-${media.id}-${number.trim()}", media.name, body)
                        }
                    }
                }
                if (added > 0) {
                    val current = PrefManager.getVal<Int>(PrefName.UnreadSubscriptionNotifications)
                    PrefManager.setVal(PrefName.UnreadSubscriptionNotifications, current + added)
                }
                added
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.log("DesktopSubscriptionChecker: ${e.message}")
            return 0
        } finally {
            running.set(false)
        }
    }
}

/** Checks AniList notifications on the user's chosen interval, honoring muted types. */
object DesktopAnilistAlertChecker {
    suspend fun check(notify: (id: String, title: String, body: String) -> Unit): Int = withContext(Dispatchers.IO) {
        val context = currContext() ?: return@withContext 0
        val userId = Anilist.userid ?: PrefManager.getNullableVal<String>(PrefName.AnilistUserId, null)?.toIntOrNull()
            ?: return@withContext 0
        val page = try {
            Anilist.query.getNotifications(userId, 1, resetNotification = false)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.log("DesktopAnilistAlertChecker: ${e.message}")
            return@withContext 0
        } ?: return@withContext 0
        val list = page.data.page.notifications
        if (list.isEmpty()) return@withContext 0
        val newestId = list.maxOf { it.id }
        val lastSeen = PrefManager.getVal<Int>(PrefName.LastAnilistNotificationId)
        if (lastSeen == 0) {
            PrefManager.setVal(PrefName.LastAnilistNotificationId, newestId)
            return@withContext 0
        }
        val muted = PrefManager.getVal<Set<String>>(PrefName.AnilistFilteredTypes)
        val fresh = list.filter { it.id > lastSeen && it.notificationType !in muted }.sortedBy { it.id }
        PrefManager.setVal(PrefName.LastAnilistNotificationId, newestId)
        if (fresh.isEmpty()) return@withContext 0

        var userCount = 0
        var mediaCount = 0
        fresh.forEach { alert ->
            if (alert.notificationType in DesktopAlerts.mediaSectionTypes) mediaCount++ else userCount++
        }
        if (userCount > 0) PrefManager.setVal(PrefName.UnreadUserNotifications, PrefManager.getVal<Int>(PrefName.UnreadUserNotifications) + userCount)
        if (mediaCount > 0) PrefManager.setVal(PrefName.UnreadMediaNotifications, PrefManager.getVal<Int>(PrefName.UnreadMediaNotifications) + mediaCount)

        if (fresh.size > 3) {
            notify("anilist-summary-$newestId", "Editotsu", "${fresh.size} new notifications")
        } else {
            fresh.forEach { alert ->
                val content = ActivityItemBuilder.buildContent(context, alert)
                notify("anilist-${alert.id}", "Editotsu", content.text)
            }
        }
        fresh.size
    }
}

/** Checks comment replies and warnings when comments are opted in. */
object DesktopCommentChecker {
    private val running = AtomicBoolean(false)

    suspend fun check(notify: (id: String, title: String, body: String) -> Unit): Int {
        if (!CommentsOptIn.isEnabled()) return 0
        if (!running.compareAndSet(false, true)) return 0
        try {
            return withContext(Dispatchers.IO) {
                val context = currContext() ?: return@withContext 0
                CommentsAPI.fetchAuthToken(context, okHttpClient)
                val response = CommentsAPI.getNotifications(okHttpClient) ?: return@withContext 0
                var list = response.notifications
                if (list.isEmpty()) return@withContext 0

                val recentGlobal = PrefManager.getVal<Int>(PrefName.RecentGlobalNotification)
                list = list.filter { !(it.type == 3 || it.type == 420) || it.notificationId > recentGlobal }
                list.filter { it.type == 3 || it.type == 420 }.maxOfOrNull { it.notificationId }?.let {
                    PrefManager.setVal(PrefName.RecentGlobalNotification, it)
                }
                if (list.isEmpty()) return@withContext 0

                val replyIds = list.filter { it.type == 1 || it.type == null }.map { it.mediaId }
                val names = if (replyIds.isNotEmpty()) MediaNameFetch.fetchMediaTitles(replyIds) else emptyMap()
                var added = 0
                for (item in list) {
                    val kind = when (item.type) {
                        1 -> CommentNotificationWorker.NotificationType.COMMENT_REPLY
                        2 -> CommentNotificationWorker.NotificationType.COMMENT_WARNING
                        3 -> CommentNotificationWorker.NotificationType.DANTOTSU_UPDATE
                        420 -> CommentNotificationWorker.NotificationType.NO_NOTIFICATION
                        else -> CommentNotificationWorker.NotificationType.UNKNOWN
                    }
                    val entry = when (kind) {
                        CommentNotificationWorker.NotificationType.COMMENT_REPLY -> {
                            val title = "New comment reply"
                            val mediaName = names[item.mediaId]?.title ?: "Unknown"
                            val body = "${item.username} replied to your comment in $mediaName"
                            CommentStore(title, body, kind, item.mediaId, item.commentId)
                        }
                        CommentNotificationWorker.NotificationType.COMMENT_WARNING -> {
                            val title = "You received a warning"
                            val body = item.content ?: "Be more thoughtful with your comments"
                            CommentStore(title, body, kind, item.mediaId, item.commentId)
                        }
                        CommentNotificationWorker.NotificationType.DANTOTSU_UPDATE -> {
                            val title = "News from the comments server"
                            val body = item.content ?: "Something new is available"
                            CommentStore(title, body, kind, null, null)
                        }
                        else -> null
                    }
                    if (entry != null && DesktopAlerts.addCommentAlert(entry)) {
                        if (kind != CommentNotificationWorker.NotificationType.DANTOTSU_UPDATE) added++
                        notify("comment-${item.notificationId}", entry.title, entry.content)
                    }
                }
                if (added > 0) {
                    val current = PrefManager.getVal<Int>(PrefName.UnreadCommentNotifications)
                    PrefManager.setVal(PrefName.UnreadCommentNotifications, current + added)
                }
                added
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.log("DesktopCommentChecker: ${e.message}")
            return 0
        } finally {
            running.set(false)
        }
    }
}

/** Public bridge to Android's internal Stories helpers and watched-activity storage. */
object StoriesHelper {
    private const val WATCHED_KEY = "activities"

    suspend fun fetchLenient(forceRefresh: Boolean): ArrayList<User> =
        fetchUserStatusLenient { Anilist.query.getUserStatus(forceRefresh) }

    fun shouldReplace(shown: List<User>?, fetched: List<User>): Boolean =
        showFetchedStories(shown, fetched)

    fun visibility(users: Collection<*>?, enabled: Boolean): StoriesVisibility =
        storiesVisibility(users, enabled)

    fun sort(users: List<User>): ArrayList<User> = sortUserStatusList(users)

    fun watchedIds(): Set<Int> =
        PrefManager.getCustomVal<Set<String>>(WATCHED_KEY, emptySet())
            .mapNotNull { it.toIntOrNull() }
            .toSet()

    fun markWatched(activityId: Int): Set<Int> {
        val next = watchedIds() + activityId
        val kept = next.sorted().takeLast(200).map { it.toString() }.toSet()
        PrefManager.setCustomVal(WATCHED_KEY, kept)
        return next
    }

    fun firstUnreadIndex(activities: List<Activity>, watched: Set<Int> = watchedIds()): Int =
        activities.indexOfFirst { it.id !in watched }.takeIf { it >= 0 } ?: 0
}
