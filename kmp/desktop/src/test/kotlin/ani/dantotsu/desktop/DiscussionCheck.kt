package ani.dantotsu.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.api.*
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json

internal fun discussionCheck(to: File, state: AppState) {
    val now = (System.currentTimeMillis() / 1000).toInt()
    val first = Query.Review(1, 41, "ANIME", "The harbour feels like a character in its own right.",
        "A quiet story about two friends rebuilding a boat. The first few episodes take their time, but the sound of the shipyard and the changing weather make that time feel well spent. " +
            "The best moments happen on the walk home after school. Watch the light in the windows as the seasons change. ~!The final race is cancelled.!~",
        18, 21, "NO_VOTE", 86, false, "", now - 7200, null, User(1, "Mina"))
    val second = first.copy(id = 2, createdAt = now - 86400, summary = "A beautifully drawn summer, with a slow middle.",
        body = "I kept coming back for the backgrounds. I wish we had spent a little more time with the rest of the crew.",
        score = 74, rating = 9, ratingAmount = 12, user = User(2, "Ren"))
    val reviews = DiscussionPages(listOf(first), Query.Review::id)
    val thread = ForumThread(7, "Which background detail did you notice on a rewatch?",
        "I just spotted the same blue bicycle at three different stops. What else did you catch?", replyCount = 2, createdAt = now - 3600, viewCount = 58, likeCount = 4,
        user = ThreadUser(1, "Mina"), categories = listOf(ThreadCategory(1, "Anime")))
    val threads = DiscussionPages<ForumThread>(emptyList(), ForumThread::id)
    val replies = DiscussionPages<ThreadComment>(emptyList(), ThreadComment::id)
    runBlocking {
        reviews.load { null }
        check(reviews.failed && reviews.rows == listOf(first))
        reviews.ask()
        reviews.load { check(it == 1); Batch(listOf(first), true) }
        reviews.ask()
        reviews.load { check(it == 2); Batch(listOf(first, second), false) }
        check(reviews.rows == listOf(first, second) && !reviews.more)
        reviews.ask(true)
        reviews.load { error("Offline") }
        check(reviews.failed && reviews.rows.size == 2)
        reviews.ask()
        check(reviews.loading)
        reviews.load { check(it == 1); Batch(listOf(first, second), false) }
        threads.load { Batch(listOf(thread,
            thread.copy(id = 8, title = "Episode 6 discussion", body = "What did you think of the new ending?", replyCount = 25, viewCount = 361, likeCount = 17, user = ThreadUser(2, "Ren"),
                categories = listOf(ThreadCategory(5, "Release Discussion"))),
            thread.copy(id = 9, title = "From the page to the screen", body = "Comparing the framing in the first chapter and the pilot.", replyCount = 12, viewCount = 148, likeCount = 6, isLocked = true,
                categories = listOf(ThreadCategory(2, "Manga")))), true) }
        replies.load { Batch(listOf(ThreadComment(1, user = ThreadUser(2, "Ren"),
            comment = "Check the ferry timetable in episode three. ~!It changes after the storm.!~",
            childComments = Json.parseToJsonElement("""[{"id":2,"comment":"Good catch! I missed that.","user":{"name":"Mina"}}]"""))), false) }
    }
    check(flattenThreadCommentTree(replies.rows).map { it.depth } == listOf(0, 1))
    check("secret" !in commentBody(reviewText("""<span class="markdown_spoiler"><b>secret</b></span>"""), false))
    check("cancelled" !in commentBody(first.body, false))
    fun draw(name: String, width: Int, height: Int, content: @Composable () -> Unit) {
        val scene = ImageComposeScene(width, height, Density(1f), coroutineContext = Turns) {
            EditotsuTheme(state.look, mac = true) {
                CompositionLocalProvider(LocalPageStart provides 20.dp) {
                    Surface(Modifier.fillMaxSize()) { content() }
                }
            }
        }
        try {
            repeat(20) { Turns.take(); scene.render(it * 32_000_000L).close() }
            scene.render(700_000_000L).use { to.resolve("$name.png").writeBytes(checkNotNull(it.encodeToData()).bytes) }
        } finally { scene.close() }
    }
    for ((suffix, width) in listOf("dark" to 660, "light" to 430)) {
        if (suffix == "light") state.change(Look("OCEAN", Look.LIGHT, black = false))
        draw("reviews-$suffix", width, 560) {
            LazyColumn {
                item { Text(text(R.string.reviews), Modifier.padding(20.dp), style = MaterialTheme.typography.titleLarge) }
                reviews(reviews, state)
            }
        }
        val filter = ForumFilter()
        draw("forum-$suffix", width, 665) {
            LazyColumn {
                item { Text(text(R.string.forum), Modifier.padding(20.dp), style = MaterialTheme.typography.titleLarge) }
                forum(filter, threads)
            }
        }
        draw("thread-$suffix", width, 525) {
            Column(Modifier.padding(20.dp), Arrangement.spacedBy(16.dp)) { ThreadBody(thread, replies, close = {}) }
        }
    }
    println("ok: retry, refresh, duplicate reviews, spoiler, nested comments and six discussion views")
}
