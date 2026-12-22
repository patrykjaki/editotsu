package ani.dantotsu.screenshots

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.view.marginBottom
import androidx.core.view.marginLeft
import androidx.core.view.marginTop
import ani.dantotsu.R
import ani.dantotsu.others.SkeletonView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric

/** The loading placeholders take the room the real rows take, so a list does not jump when it loads. */
class SkeletonViewTest : ScreenshotTest() {
    private val activity by lazy {
        Robolectric.buildActivity(ScreenHostActivity::class.java).setup().get()
    }
    private val density get() = activity.resources.displayMetrics.density
    private val longText = "A title long enough to run over several lines on any phone, twice over and then some more"

    private val twoLines = "Text that is just long enough to need a second line here"

    /** Inflates a real row, fills it, and returns its outer height (margins included) in dp. */
    private fun rowHeight(layout: Int, widthDp: Int = 393, fill: (View) -> Unit = {}): Float {
        val parent = FrameLayout(activity)
        val row = LayoutInflater.from(activity).inflate(layout, parent, false)
        fill(row)
        parent.addView(row)
        parent.measure(
            View.MeasureSpec.makeMeasureSpec((widthDp * density).toInt(), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED),
        )
        return (row.measuredHeight + row.marginTop + row.marginBottom) / density
    }

    private fun View.text(id: Int, value: String = longText) = findViewById<TextView>(id).run {
        isVisible = true
        text = value
    }

    private fun check(name: String, real: Float, skeleton: Int, tolerance: Float = 8f) {
        println("SKELETON $name real=$real skeleton=$skeleton")
        assertTrue("$name: the row is $real dp, its skeleton $skeleton dp", kotlin.math.abs(real - skeleton) <= tolerance)
    }

    @Test fun episodeCard() = check("episode", rowHeight(R.layout.item_episode_list, 377) {
        it.text(R.id.itemEpisodeTitle); it.text(R.id.itemEpisodeDesc, longText + longText); it.text(R.id.itemEpisodeDate, "2013-04-14")
    }, SkeletonView.rowDp(null))

    @Test fun episodeGrid() = check("episode grid", rowHeight(R.layout.item_episode_grid), SkeletonView.rowDp("episode_grid"), 1f)

    @Test fun episodeCompact() = check("episode compact", rowHeight(R.layout.item_episode_compact), SkeletonView.rowDp("episode_compact"), 1f)

    @Test fun chapter() = check("chapter", rowHeight(R.layout.item_chapter_list), SkeletonView.rowDp("chapters"), 1f)

    @Test fun cover() = check("cover", rowHeight(R.layout.item_media_compact) {
        it.text(R.id.itemCompactTitle); it.text(R.id.itemCompactUserProgress, "12"); it.text(R.id.itemCompactTotal, " | 24")
    }, SkeletonView.rowDp("covers"))

    @Test fun userStatus() = check("status", rowHeight(R.layout.item_user_status) { it.text(R.id.profileUserName, "name") }, SkeletonView.rowDp("circles"), 6f)

    @Test fun comment() = check("comment", rowHeight(R.layout.item_comments) {
        it.text(R.id.commentUserName, "name"); it.text(R.id.commentText, twoLines)
        it.findViewById<View>(R.id.commentTotalReplies).isVisible = false
    }, SkeletonView.rowDp("comments"), 24f)

    @Test fun post() = check("post", rowHeight(R.layout.item_activity) {
        it.text(R.id.activityUserName, "name"); it.text(R.id.activityTime, "1h"); it.text(R.id.activityContent, twoLines)
        it.findViewById<View>(R.id.activityBannerContainer).isVisible = false
    }, SkeletonView.rowDp("posts"), 24f)

    @Test fun thread() = check("thread", rowHeight(R.layout.item_forum_thread) {
        it.text(R.id.threadAuthorName, "name"); it.text(R.id.threadTitle, "A title"); it.text(R.id.threadBodyPreview)
    }, SkeletonView.rowDp("posts"), 24f)

    @Test fun notification() = check("notification", rowHeight(R.layout.item_notification) {
        it.findViewById<View>(R.id.notificationCoverContainer).isVisible = true
        it.findViewById<View>(R.id.notificationCoverUserContainer).isVisible = false
    }, SkeletonView.rowDp("notifications"), 6f)

    @Test fun follower() = check("follower", rowHeight(R.layout.item_follower), SkeletonView.rowDp("people"), 1f)

    @Test fun developer() = check("developer", rowHeight(R.layout.item_developer) {
        it.text(R.id.devName, "name"); it.text(R.id.devRole, "role")
    }, SkeletonView.rowDp("people"), 6f)

    @Test fun extension() = check("extension", rowHeight(R.layout.item_extension) {
        it.text(R.id.extensionNameTextView, "name"); it.text(R.id.extensionVersionTextView, "1.0")
    }, SkeletonView.rowDp("extensions"), 6f)

    @Test fun theme() = check("theme", rowHeight(R.layout.item_anime_theme_row, 361) {
        it.text(R.id.themeTag, "OP 1"); it.text(R.id.themeSong, "Song"); it.text(R.id.themeMeta, "Artist")
    }, SkeletonView.rowDp("themes"), 6f)

    @Test fun bigGenre() {
        val parent = androidx.recyclerview.widget.RecyclerView(activity).apply {
            layoutManager = androidx.recyclerview.widget.LinearLayoutManager(activity)
        }
        val row = ani.dantotsu.media.GenreAdapter("ANIME", true).onCreateViewHolder(parent, 0).itemView
        val params = row.layoutParams as android.view.ViewGroup.MarginLayoutParams
        check("big genre", (params.height + params.topMargin + params.bottomMargin) / density, SkeletonView.rowDp("genres_big"), 1f)
    }

    @Test fun genre() = check("genre", rowHeight(R.layout.item_genre), SkeletonView.rowDp("genres"), 1f)

    @Test fun mediaList() = check("media list", rowHeight(R.layout.item_media_large, 361), SkeletonView.rowDp("media_list"), 4f)

    @Test fun episodeCardEdges() {
        val row = LayoutInflater.from(activity).inflate(R.layout.item_episode_list, FrameLayout(activity), false)
        assertEquals(SkeletonView.EPISODE_SIDE_DP * density, row.marginLeft.toFloat(), 1f)
    }

    @Test fun everyShape() {
        for (mode in SkeletonView.MODES) {
            val frame = FrameLayout(activity)
            activity.setContentView(frame)
            val view = SkeletonView(activity).apply { setMode(mode) }
            frame.addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            shot(frame, "skeleton/${mode ?: "episodes"}")
            assertTrue("$mode has no height", view.height > 0)
        }
    }
}
