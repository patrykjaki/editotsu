package ani.dantotsu.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistMutations.PostResult
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.connections.anilist.api.FollowData
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.forum.ForumAuthPolicy
import ani.dantotsu.shared.plainText

/** All social writes go through this interface so checks can substitute a fake without touching a real account. */
interface SocialWriter {
    val viewerId: Int? get() = Anilist.userid
    val canWrite: Boolean get() = ForumAuthPolicy.canMutate(Anilist.token)

    fun canOwn(ownerId: Int?): Boolean = canWrite && ownerId != null && ownerId == viewerId

    fun canDeleteActivity(activity: Activity): Boolean {
        val me = viewerId
        return canWrite && me != null && me in listOf(
            activity.userId,
            activity.messengerId,
            activity.messenger?.id,
            activity.recipientId,
            activity.recipient?.id,
        )
    }

    suspend fun saveThread(
        title: String,
        body: String,
        categories: List<Int>,
        mediaCategories: List<Int>? = null,
        edit: Int? = null,
    ): PostResult

    suspend fun deleteThread(threadId: Int): Boolean

    suspend fun saveThreadComment(
        threadId: Int,
        comment: String,
        parentCommentId: Int? = null,
        edit: Int? = null,
    ): PostResult

    suspend fun deleteThreadComment(commentId: Int): Boolean

    suspend fun toggleThreadSubscription(threadId: Int, subscribe: Boolean): Boolean

    suspend fun saveReview(
        mediaId: Int,
        summary: String,
        body: String,
        score: Int,
        isPrivate: Boolean = false,
        edit: Int? = null,
    ): PostResult

    suspend fun deleteReview(reviewId: Int): Boolean

    suspend fun rateReview(reviewId: Int, rating: String): Query.Review?

    suspend fun postActivity(text: String, edit: Int? = null): PostResult

    suspend fun deleteActivity(activityId: Int): Boolean

    suspend fun postReply(activityId: Int, text: String, edit: Int? = null): PostResult

    suspend fun deleteActivityReply(replyId: Int): Boolean

    suspend fun postMessage(
        userId: Int,
        text: String,
        edit: Int? = null,
        isPrivate: Boolean = false,
    ): PostResult

    suspend fun toggleActivityPin(activityId: Int, pinned: Boolean): Boolean

    suspend fun toggleActivitySubscription(activityId: Int, subscribe: Boolean): Boolean

    suspend fun toggleLike(id: Int, type: String): Boolean

    suspend fun toggleBlock(userId: Int): Boolean

    suspend fun toggleFollow(userId: Int): FollowData?

    suspend fun cancelFollowRequest(userId: Int): Boolean
}

object AnilistSocialWriter : SocialWriter {
    override val viewerId: Int? get() = Anilist.userid
    override val canWrite: Boolean get() = ForumAuthPolicy.canMutate(Anilist.token)

    override fun canOwn(ownerId: Int?): Boolean =
        ForumAuthPolicy.deleteVisibleFor(ownerId, Anilist.userid, Anilist.token)

    override suspend fun saveThread(
        title: String,
        body: String,
        categories: List<Int>,
        mediaCategories: List<Int>?,
        edit: Int?,
    ): PostResult = Anilist.mutation.saveThread(title, body, categories, mediaCategories, edit)

    override suspend fun deleteThread(threadId: Int): Boolean =
        Anilist.mutation.deleteThread(threadId)

    override suspend fun saveThreadComment(
        threadId: Int,
        comment: String,
        parentCommentId: Int?,
        edit: Int?,
    ): PostResult = Anilist.mutation.saveThreadComment(threadId, comment, parentCommentId, edit)

    override suspend fun deleteThreadComment(commentId: Int): Boolean =
        Anilist.mutation.deleteThreadComment(commentId)

    override suspend fun toggleThreadSubscription(threadId: Int, subscribe: Boolean): Boolean =
        Anilist.mutation.toggleThreadSubscription(threadId, subscribe)

    override suspend fun saveReview(
        mediaId: Int,
        summary: String,
        body: String,
        score: Int,
        isPrivate: Boolean,
        edit: Int?,
    ): PostResult = Anilist.mutation.postReview(summary, body, mediaId, score, edit, isPrivate)

    override suspend fun deleteReview(reviewId: Int): Boolean =
        Anilist.mutation.deleteReview(reviewId)

    override suspend fun rateReview(reviewId: Int, rating: String): Query.Review? =
        Anilist.mutation.rateReview(reviewId, rating)?.data?.rateReview

    override suspend fun postActivity(text: String, edit: Int?): PostResult =
        Anilist.mutation.postActivity(text, edit)

    override suspend fun deleteActivity(activityId: Int): Boolean =
        Anilist.mutation.deleteActivity(activityId)

    override suspend fun postReply(activityId: Int, text: String, edit: Int?): PostResult =
        Anilist.mutation.postReply(activityId, text, edit)

    override suspend fun deleteActivityReply(replyId: Int): Boolean =
        Anilist.mutation.deleteActivityReply(replyId)

    override suspend fun postMessage(
        userId: Int,
        text: String,
        edit: Int?,
        isPrivate: Boolean,
    ): PostResult = Anilist.mutation.postMessage(userId, text, edit, isPrivate)

    override suspend fun toggleActivityPin(activityId: Int, pinned: Boolean): Boolean =
        Anilist.mutation.toggleActivityPin(activityId, pinned)

    override suspend fun toggleActivitySubscription(activityId: Int, subscribe: Boolean): Boolean =
        Anilist.mutation.toggleActivitySubscription(activityId, subscribe)

    override suspend fun toggleLike(id: Int, type: String): Boolean =
        Anilist.mutation.toggleLike(id, type) != null

    override suspend fun toggleBlock(userId: Int): Boolean =
        Anilist.mutation.toggleBlock(userId)

    override suspend fun toggleFollow(userId: Int): FollowData? =
        Anilist.mutation.toggleFollow(userId)?.data?.toggleFollow

    override suspend fun cancelFollowRequest(userId: Int): Boolean =
        Anilist.mutation.cancelFollowRequest(userId)
}

internal val LocalSocialWriter = compositionLocalOf<SocialWriter?> { null }

@Composable
internal fun socialWriter(state: AppState? = LocalApp.current): SocialWriter =
    LocalSocialWriter.current ?: state?.social ?: AnilistSocialWriter

/** Feed filter kinds matching Android's ActivityFilterType. */
internal enum class FeedKind(val label: Int, val empty: Int) {
    ALL(R.string.all, R.string.nothing_here),
    TEXT(R.string.text, R.string.no_text_activities),
    ANIME_PROGRESS(R.string.anime_progress, R.string.no_anime_progress),
    MANGA_PROGRESS(R.string.manga_progress, R.string.no_manga_progress),
    ALL_PROGRESS(R.string.all_progress, R.string.no_all_progress),
    MESSAGES(R.string.messages, R.string.no_messages),
    PINNED(R.string.pinned, R.string.no_pinned_activities),
    SUBSCRIBED(R.string.subscribed_activities, R.string.no_subscribed_activities);

    fun matches(activity: Activity): Boolean = when (this) {
        ALL -> true
        TEXT -> activity.typename == "TextActivity" || activity.type == "TEXT"
        ANIME_PROGRESS -> activity.type == "ANIME_LIST"
        MANGA_PROGRESS -> activity.type == "MANGA_LIST"
        ALL_PROGRESS -> activity.type == "ANIME_LIST" || activity.type == "MANGA_LIST" || activity.typename == "ListActivity"
        MESSAGES -> activity.typename == "MessageActivity" || activity.type == "MESSAGE"
        PINNED -> activity.isPinned == true
        SUBSCRIBED -> activity.isSubscribed == true
    }
}

/** Validation rules matching Android's ActivityMarkdownCreator for forum threads. */
internal fun validateThread(title: String, body: String): String? = when {
    title.trim().length < 6 -> text(R.string.thread_title_length_error)
    body.trim().isEmpty() -> text(R.string.cannot_be_empty)
    else -> null
}

/** Validation rules matching Android's ActivityMarkdownCreator for reviews. */
internal fun validateReview(summary: String, scoreText: String, body: String): String? {
    val cleanBody = body.trim()
    val cleanSummary = summary.trim()
    val score = scoreText.trim().toIntOrNull()
    return when {
        cleanBody.isEmpty() -> text(R.string.cannot_be_empty)
        cleanBody.length < 2200 -> text(R.string.review_body_min_length_error, cleanBody.length)
        cleanSummary.length !in 20..120 -> text(R.string.review_summary_length_error)
        score == null || score !in 0..100 -> text(R.string.desktop_review_score_error)
        else -> null
    }
}

/** Keeps plain markdown intact while converting AniList server HTML back to editable text with spoiler tags. */
internal fun editableMarkdown(raw: String): String =
    if ('<' in raw) plainText(reviewText(raw)) else raw
