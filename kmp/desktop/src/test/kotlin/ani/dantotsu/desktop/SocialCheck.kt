package ani.dantotsu.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AnilistMutations.PostResult
import ani.dantotsu.connections.anilist.api.Activity
import ani.dantotsu.connections.anilist.api.ActivityReply
import ani.dantotsu.connections.anilist.api.FollowData
import ani.dantotsu.connections.anilist.api.ForumThread
import ani.dantotsu.connections.anilist.api.Media as ApiMedia
import ani.dantotsu.connections.anilist.api.MediaTitle
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.connections.anilist.api.ThreadCategory
import ani.dantotsu.connections.anilist.api.ThreadComment
import ani.dantotsu.connections.anilist.api.ThreadUser
import ani.dantotsu.connections.anilist.api.User
import ani.dantotsu.connections.anilist.api.flattenThreadCommentTree
import ani.dantotsu.forum.ForumAuthPolicy
import ani.dantotsu.forum.threadSubtreeEnd
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

private class FakeSocialWriter(
    override val viewerId: Int? = 3,
    override val canWrite: Boolean = true,
) : SocialWriter {
    var shouldFail = false
    val calls = mutableListOf<String>()
    private val reviewRatings = mutableMapOf<Int, Triple<Int, Int, String>>()
    private val followingMap = mutableMapOf<Int, Boolean>()

    private fun postOutcome(label: String): PostResult {
        calls += label
        return if (shouldFail) PostResult(false, "Offline") else PostResult(true, "Success")
    }

    private fun boolOutcome(label: String): Boolean {
        calls += label
        return !shouldFail
    }

    override suspend fun saveThread(
        title: String,
        body: String,
        categories: List<Int>,
        mediaCategories: List<Int>?,
        edit: Int?,
    ) = postOutcome("saveThread:${edit ?: "new"}:$title:${categories.joinToString(",")}")

    override suspend fun deleteThread(threadId: Int) = boolOutcome("deleteThread:$threadId")

    override suspend fun saveThreadComment(
        threadId: Int,
        comment: String,
        parentCommentId: Int?,
        edit: Int?,
    ) = postOutcome("saveThreadComment:$threadId:${parentCommentId ?: 0}:${edit ?: "new"}")

    override suspend fun deleteThreadComment(commentId: Int) = boolOutcome("deleteThreadComment:$commentId")

    override suspend fun toggleThreadSubscription(threadId: Int, subscribe: Boolean) =
        boolOutcome("toggleThreadSub:$threadId:$subscribe")

    override suspend fun saveReview(
        mediaId: Int,
        summary: String,
        body: String,
        score: Int,
        isPrivate: Boolean,
        edit: Int?,
    ) = postOutcome("saveReview:$mediaId:$score:$isPrivate:${edit ?: "new"}")

    override suspend fun deleteReview(reviewId: Int) = boolOutcome("deleteReview:$reviewId")

    override suspend fun rateReview(reviewId: Int, rating: String): Query.Review? {
        calls += "rateReview:$reviewId:$rating"
        if (shouldFail) return null
        val prev = reviewRatings[reviewId] ?: Triple(18, 21, "NO_VOTE")
        val up = prev.first + (if (rating == "UP_VOTE") 1 else 0) - (if (prev.third == "UP_VOTE") 1 else 0)
        val total = prev.second + (if (rating != "NO_VOTE" && prev.third == "NO_VOTE") 1 else 0) -
            (if (rating == "NO_VOTE" && prev.third != "NO_VOTE") 1 else 0)
        reviewRatings[reviewId] = Triple(up, total, rating)
        return Query.Review(reviewId, 41, "ANIME", "", "", up, total, rating, 85, false, "", 0, null, null)
    }

    override suspend fun postActivity(text: String, edit: Int?) =
        postOutcome("postActivity:${edit ?: "new"}")

    override suspend fun deleteActivity(activityId: Int) = boolOutcome("deleteActivity:$activityId")

    override suspend fun postReply(activityId: Int, text: String, edit: Int?) =
        postOutcome("postReply:$activityId:${edit ?: "new"}")

    override suspend fun deleteActivityReply(replyId: Int) = boolOutcome("deleteActivityReply:$replyId")

    override suspend fun postMessage(userId: Int, text: String, edit: Int?, isPrivate: Boolean) =
        postOutcome("postMessage:$userId:$isPrivate:${edit ?: "new"}")

    override suspend fun toggleActivityPin(activityId: Int, pinned: Boolean) =
        boolOutcome("togglePin:$activityId:$pinned")

    override suspend fun toggleActivitySubscription(activityId: Int, subscribe: Boolean) =
        boolOutcome("toggleActivitySub:$activityId:$subscribe")

    override suspend fun toggleLike(id: Int, type: String) = boolOutcome("toggleLike:$type:$id")

    override suspend fun toggleBlock(userId: Int) = boolOutcome("toggleBlock:$userId")

    override suspend fun toggleFollow(userId: Int): FollowData? {
        calls += "toggleFollow:$userId"
        if (shouldFail) return null
        val next = !(followingMap[userId] ?: false)
        followingMap[userId] = next
        return FollowData(userId, next, false)
    }

    override suspend fun cancelFollowRequest(userId: Int) = boolOutcome("cancelFollow:$userId")
}

private fun apiMedia(id: Int, title: String) = ApiMedia(
    id = id, idMal = null, title = MediaTitle(title, title, null, title),
    type = null, format = null, status = null, description = null,
    startDate = null, endDate = null, season = null, seasonYear = null, seasonInt = null,
    episodes = null, duration = null, chapters = null, volumes = null,
    countryOfOrigin = null, isLicensed = null, source = null, hashtag = null,
    trailer = null, updatedAt = null, coverImage = null, bannerImage = null,
    genres = null, synonyms = null, averageScore = null, meanScore = null,
    popularity = null, isLocked = null, trending = null, favourites = null,
    tags = null, relations = null, characters = null, staff = null,
    studios = null, producers = null, isFavourite = null, isFavouriteBlocked = null,
    isAdult = false, nextAiringEpisode = null, externalLinks = null,
    streamingEpisodes = null, rankings = null, mediaListEntry = null,
    reviews = null, recommendations = null, stats = null, siteUrl = null,
    autoCreateForumThread = null, isRecommendationBlocked = null,
    isReviewBlocked = null, modNotes = null,
)

internal fun socialCheck(to: File, state: AppState) {
    val now = (System.currentTimeMillis() / 1000).toInt()
    val fake = FakeSocialWriter(viewerId = 3, canWrite = true)
    val signedOut = FakeSocialWriter(viewerId = null, canWrite = false)
    val prevSocial = state.social
    state.social = fake

    try {
        // Auth and ownership contracts (reusing Android ForumAuthPolicy).
        check(!ForumAuthPolicy.canMutate(null))
        check(!ForumAuthPolicy.deleteVisibleFor(3, 3, null))
        check(!ForumAuthPolicy.deleteVisibleFor(3, 4, "token"))
        check(ForumAuthPolicy.deleteVisibleFor(3, 3, "token"))
        check(fake.canOwn(3) && !fake.canOwn(4))
        check(!signedOut.canWrite && !signedOut.canOwn(3))

        // Thread and review validation rules match Android.
        check(validateThread("Short", "Valid body") != null)
        check(validateThread("Valid title", "   ") != null)
        check(validateThread("Valid title", "Valid body") == null)
        val longBody = "A quiet story about two friends rebuilding a boat by the harbour. ".repeat(40)
        check(longBody.length >= 2200)
        check(validateReview("Too short", "85", longBody) != null)
        check(validateReview("A valid review summary that has enough length.", "101", longBody) != null)
        check(validateReview("A valid review summary that has enough length.", "85", "Too short") != null)
        check(validateReview("A valid review summary that has enough length.", "85", longBody) == null)

        // Editable markdown conversion preserves spoilers and strips server HTML.
        val converted = editableMarkdown("""<p>Hello <span class="markdown_spoiler">secret</span></p>""")
        check("~!secret!~" in converted && "<p>" !in converted)
        check(editableMarkdown("**bold** text") == "**bold** text")

        // Fake writer checks: every write path works and failure keeps the draft text intact.
        runBlocking {
            val threadDraft = PostDraft("Discussion about episode six.")
            fake.shouldFail = true
            check(!threadDraft.send({ validateThread("Episode 6 notes", it) }) {
                fake.saveThread("Episode 6 notes", it, listOf(1))
            })
            check(threadDraft.value.text == "Discussion about episode six." && threadDraft.problem != null)

            fake.shouldFail = false
            check(threadDraft.send({ validateThread("Episode 6 notes", it) }) {
                fake.saveThread("Episode 6 notes", it, listOf(1))
            })
            check(threadDraft.value.text.isEmpty() && threadDraft.problem == null)
            check("saveThread:new:Episode 6 notes:1" in fake.calls)

            val reviewDraft = PostDraft(longBody)
            fake.shouldFail = true
            check(!reviewDraft.send({ validateReview("A valid review summary that has enough length.", "88", it) }) {
                fake.saveReview(41, "A valid review summary that has enough length.", it, 88, isPrivate = true)
            })
            check(reviewDraft.value.text == longBody && reviewDraft.problem != null)

            fake.shouldFail = false
            check(reviewDraft.send({ validateReview("A valid review summary that has enough length.", "88", it) }) {
                fake.saveReview(41, "A valid review summary that has enough length.", it, 88, isPrivate = true)
            })
            check("saveReview:41:88:true:new" in fake.calls)

            val voted = fake.rateReview(1, "UP_VOTE")
            check(voted != null && voted.userRating == "UP_VOTE" && voted.rating == 19)
            val unvoted = fake.rateReview(1, "NO_VOTE")
            check(unvoted != null && unvoted.userRating == "NO_VOTE" && unvoted.rating == 18)

            check(fake.toggleThreadSubscription(7, true))
            check(fake.toggleLike(7, "THREAD"))
            check(fake.saveThreadComment(7, "First reply").ok)
            check(fake.saveThreadComment(7, "Edited reply", edit = 10).ok)
            check(fake.deleteThreadComment(10))
            check(fake.deleteThread(7))
            check(fake.deleteReview(1))

            val wallDraft = PostDraft("Thanks for the recommendation!")
            fake.shouldFail = true
            check(!wallDraft.send { fake.postMessage(9, it, isPrivate = true) })
            check(wallDraft.value.text == "Thanks for the recommendation!")
            fake.shouldFail = false
            check(wallDraft.send { fake.postMessage(9, it, isPrivate = true) })
            check("postMessage:9:true:new" in fake.calls)

            check(fake.toggleBlock(9))
            check(fake.toggleFollow(9)?.isFollowing == true)
            check(fake.postActivity("Edited status", edit = 101).ok)
            check(fake.deleteActivity(101))
            check(fake.postReply(101, "Edited reply", edit = 201).ok)
            check(fake.deleteActivityReply(201))
            check(fake.toggleActivityPin(101, true))
            check(fake.toggleActivitySubscription(101, true))
        }

        // Feed filtering & ownership fixtures.
        val meUser = User(id = 3, name = "Reader", isFollowing = false, isFollower = false)
        val otherUser = User(id = 9, name = "Mina", isFollowing = true, isFollower = true)
        val thirdUser = User(id = 12, name = "Ren", isFollowing = false, isFollower = true)

        val textPost = Activity(
            typename = "TextActivity", id = 101, recipientId = null, messengerId = null, userId = 3,
            type = "TEXT", replyCount = 2, status = null, progress = null,
            text = "Finished rewatching the harbour arc tonight.", message = null, siteUrl = null,
            isLocked = false, isSubscribed = true, likeCount = 5, isLiked = true, isPinned = true,
            isPrivate = false, createdAt = now - 1800, user = meUser, recipient = null, messenger = null,
            media = null, replies = null, likes = null,
        )
        val animePost = Activity(
            typename = "ListActivity", id = 102, recipientId = null, messengerId = null, userId = 9,
            type = "ANIME_LIST", replyCount = 0, status = "watched episode", progress = "6",
            text = null, message = null, siteUrl = null, isLocked = false, isSubscribed = false,
            likeCount = 2, isLiked = false, isPinned = false, isPrivate = false,
            createdAt = now - 3600, user = otherUser, recipient = null, messenger = null,
            media = apiMedia(41, "Flowers After Rain"),
            replies = null, likes = null,
        )
        val mangaPost = animePost.copy(
            id = 103, type = "MANGA_LIST", status = "read chapter", progress = "14",
            media = apiMedia(42, "Winter Harbor"),
        )
        val wallMessage = Activity(
            typename = "MessageActivity", id = 104, recipientId = 3, messengerId = 9, userId = null,
            type = "MESSAGE", replyCount = 1, status = null, progress = null,
            text = null, message = "Saved you a seat for Friday's watch.", siteUrl = null,
            isLocked = false, isSubscribed = false, likeCount = 1, isLiked = false, isPinned = false,
            isPrivate = true, createdAt = now - 5400, user = null, recipient = meUser, messenger = otherUser,
            media = null, replies = null, likes = null,
        )
        val allPosts = listOf(textPost, animePost, mangaPost, wallMessage)

        check(allPosts.filter(FeedKind.ALL::matches).size == 4)
        check(allPosts.filter(FeedKind.TEXT::matches).map { it.id } == listOf(101))
        check(allPosts.filter(FeedKind.ANIME_PROGRESS::matches).map { it.id } == listOf(102))
        check(allPosts.filter(FeedKind.MANGA_PROGRESS::matches).map { it.id } == listOf(103))
        check(allPosts.filter(FeedKind.ALL_PROGRESS::matches).map { it.id } == listOf(102, 103))
        check(allPosts.filter(FeedKind.MESSAGES::matches).map { it.id } == listOf(104))
        check(allPosts.filter(FeedKind.PINNED::matches).map { it.id } == listOf(101))
        check(allPosts.filter(FeedKind.SUBSCRIBED::matches).map { it.id } == listOf(101))

        // Own post & recipient wall message can be deleted; someone else's list post cannot.
        check(fake.canDeleteActivity(textPost))
        check(fake.canDeleteActivity(wallMessage))
        check(!fake.canDeleteActivity(animePost))

        // Subtree deletion removes parent and nested descendants together.
        val rootComment = ThreadComment(
            id = 1, userId = 3, threadId = 7, comment = "Check the ferry timetable in episode three.",
            likeCount = 3, isLiked = true, createdAt = now - 900, user = ThreadUser(3, "Reader"),
            childComments = Json.parseToJsonElement(
                """[{"id":2,"userId":9,"comment":"Good catch!","user":{"id":9,"name":"Mina"},"childComments":[{"id":3,"userId":12,"comment":"Same clock on the pier.","user":{"id":12,"name":"Ren"}}]}]""",
            ),
        )
        val siblingComment = ThreadComment(
            id = 4, userId = 9, threadId = 7, comment = "The soundtrack cue returns in episode ten.",
            likeCount = 1, isLiked = false, createdAt = now - 400, user = ThreadUser(9, "Mina"),
        )
        val flat = flattenThreadCommentTree(listOf(rootComment, siblingComment))
        check(flat.map { it.comment.id } == listOf(1, 2, 3, 4))
        check(threadSubtreeEnd(flat.map { it.depth }, 0) == 3)
        check(threadSubtreeEnd(flat.map { it.depth }, 1) == 3)

        // Prepare UI fixtures for dark, light and narrow screenshots.
        val ownThread = ForumThread(
            id = 7, title = "Which background detail did you notice on a rewatch?",
            body = "I just spotted the same blue bicycle at three different stops. What else did you catch?",
            userId = 3, replyCount = 4, viewCount = 58, isSubscribed = true, isLiked = true, likeCount = 4,
            createdAt = now - 3600, user = ThreadUser(3, "Reader"),
            categories = listOf(ThreadCategory(1, "Anime")),
        )
        val threads = DiscussionPages<ForumThread>(emptyList(), ForumThread::id)
        val threadReplies = DiscussionPages<ThreadComment>(emptyList(), ThreadComment::id)
        val ownReview = Query.Review(
            id = 1, mediaId = 41, mediaType = "ANIME",
            summary = "The harbour feels like a character in its own right.",
            body = "A quiet story about two friends rebuilding a boat. Watch the light in the windows as the seasons change. ~!The final race is cancelled.!~",
            rating = 18, ratingAmount = 21, userRating = "UP_VOTE", score = 86, private = false,
            siteUrl = "", createdAt = now - 7200, updatedAt = null, user = meUser,
        )
        val otherReview = ownReview.copy(
            id = 2, user = otherUser, userRating = "NO_VOTE", score = 74,
            summary = "A beautifully drawn summer, with a slow middle.",
            rating = 9, ratingAmount = 12,
        )
        val reviewPages = DiscussionPages<Query.Review>(emptyList(), Query.Review::id)
        val followPages = DiscussionPages<User>(emptyList(), User::id)
        runBlocking {
            threads.load {
                Batch(listOf(ownThread, ownThread.copy(id = 8, userId = 9, user = ThreadUser(9, "Mina"), title = "Episode 6 discussion", replyCount = 25)), false)
            }
            threadReplies.load { Batch(listOf(rootComment, siblingComment), false) }
            reviewPages.load { Batch(listOf(ownReview, otherReview), false) }
            followPages.load { Batch(listOf(otherUser, thirdUser, User(id = 15, name = "Aoi", isFollowing = true, isFollower = false)), false) }
        }
        val reviewBoard = ReviewBoard(41, reviewPages)

        val profileUser = Query.UserProfile(
            id = 9, name = "Mina", about = "Watching slice-of-life shows and taking notes on backgrounds.",
            avatar = null, bannerImage = null, isFollowing = true, isFollowRequested = false,
            isFollower = true, isBlocked = false, favourites = null,
            statistics = Query.NNUserStatisticTypes(
                anime = Query.NNUserStatistics(142, 78.5f, 11.2f, 54000, 1840, 0, 0),
                manga = Query.NNUserStatistics(48, 81.0f, 9.4f, 0, 0, 2150, 190),
            ),
            siteUrl = "https://anilist.co/user/Mina",
        )
        state.profiles[9] = Load.Done(Profile(profileUser, followers = 128, following = 64, anime = emptyList(), manga = emptyList()))

        val postReplies = listOf(
            ActivityReply(201, 3, "I noticed the lighthouse lamp changes colour too.", 2, true, now - 1200, meUser, null),
            ActivityReply(202, 9, "That's my favourite scene in the show!", 4, false, now - 600, otherUser, null),
        )
        state.replies[101] = Load.Done(textPost to postReplies)
        val feedListing = Listing(CoroutineScope(SupervisorJob() + Turns), { it.id }) { Batch(allPosts, false) }
        state.setPostsOf(9, feedListing)
        state.stats[9] = Load.Failed("fixture")

        fun draw(name: String, width: Int, height: Int, content: @Composable () -> Unit) {
            val scene = ImageComposeScene(width, height, Density(1f), coroutineContext = Turns) {
                EditotsuTheme(state.look, mac = true) {
                    CompositionLocalProvider(
                        LocalPageStart provides 20.dp,
                        LocalApp provides state,
                        LocalSocialWriter provides fake,
                    ) {
                        Surface(Modifier.fillMaxSize()) { content() }
                    }
                }
            }
            try {
                repeat(20) { Turns.take(); scene.render(it * 32_000_000L).close() }
                scene.render(700_000_000L).use { to.resolve("$name.png").writeBytes(checkNotNull(it.encodeToData()).bytes) }
            } finally {
                scene.close()
            }
        }

        val variants = listOf(
            Triple("dark", Look("OCEAN", Look.DARK, black = false), 1040),
            Triple("light", Look("OCEAN", Look.LIGHT, black = false), 1040),
            Triple("narrow", Look("OCEAN", Look.DARK, black = false), 430),
        )

        for ((tag, modeLook, width) in variants) {
            state.change(modeLook)

            // Forum + Thread interactions
            draw("social-thread-$tag", width, 760) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(14.dp)) {
                    ThreadBody(ownThread, threadReplies, {}, writer = fake)
                }
            }

            // Reviews with vote, edit, delete, and composer
            draw("social-reviews-$tag", width, 720) {
                LazyColumn(Modifier.fillMaxSize()) {
                    item { Text(text(R.string.reviews), Modifier.padding(20.dp), style = MaterialTheme.typography.titleLarge) }
                    reviews(reviewBoard, state, fake)
                }
            }

            // Profile with clickable followers/following, wall message, block, copy ID
            draw("social-profile-$tag", width, 720) {
                ProfilePage(state, Opened.Profile(9, "Mina"))
            }

            // Followers list (list in dark/light, grid in narrow)
            draw("social-follows-$tag", width, 540) {
                Column(Modifier.fillMaxSize().padding(20.dp), Arrangement.spacedBy(12.dp)) {
                    FollowListContent(
                        following = false,
                        pages = followPages,
                        grid = tag == "narrow",
                        onToggleGrid = {},
                        writer = fake,
                        onOpenUser = { _, _ -> },
                        close = {},
                    )
                }
            }

            // Feed with kind filters and own post/reply controls
            draw("social-feed-$tag", width, 720) {
                FeedContent(state, feedListing, initialComposer = false, initialKind = FeedKind.ALL, writer = fake)
            }
            draw("social-post-$tag", width, 680) {
                PostPage(state, Opened.Post(101, textPost))
            }
        }

        // Composer previews (thread, review, wall message)
        state.change(Look("OCEAN", Look.DARK, black = false))
        draw("social-composers-dark", 680, 960) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(16.dp)) {
                ThreadComposer(PostDraft("Looking forward to episode 7."), "Episode 7 predictions", 1, 41, null, fake, {}) { _, _, _ -> }
                WallMessageComposer(9, "Mina", PostDraft("Happy birthday!"), fake, {}) {}
            }
        }
        state.change(Look("OCEAN", Look.LIGHT, black = false))
        draw("social-review-composer-light", 680, 620) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp), Arrangement.spacedBy(12.dp)) {
                ReviewComposer(41, PostDraft(longBody), ownReview, fake, {}) {}
            }
        }

        println("ok: social writer, validation, failure retention, feed filters, forum/review/profile/feed checks and dark/light/narrow views")
    } finally {
        state.social = prevSocial
    }
}
