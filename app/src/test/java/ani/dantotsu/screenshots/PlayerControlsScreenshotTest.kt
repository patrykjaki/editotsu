package ani.dantotsu.screenshots

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import android.view.LayoutInflater
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.Spinner
import android.widget.TextView
import ani.dantotsu.NoPaddingArrayAdapter
import ani.dantotsu.R
import ani.dantotsu.media.anime.player.LivelyControls
import ani.dantotsu.media.anime.player.PlayerButtons
import ani.dantotsu.media.anime.player.showPlaying
import ani.dantotsu.media.anime.player.PlayerDress
import ani.dantotsu.media.anime.player.PlayerLook
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.media.anime.player.showActive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/**
 * The player controller (player_controls.xml) over a black frame, landscape.
 * Episode and theme mode set the same views PlayerActivity sets (setupThemeMode and the
 * episode setup); if those change, change [themeMode] here too.
 */
@Config(qualifiers = PlayerControlsScreenshotTest.LANDSCAPE)
class PlayerControlsScreenshotTest : ScreenshotTest() {

    companion object {
        const val LANDSCAPE = "w870dp-h393dp-normal-long-notround-land-440dpi-keyshidden-nonav"
    }

    private fun controls(build: (View) -> Unit): View {
        val activity = Robolectric.buildActivity(ScreenHostActivity::class.java).setup().get()
        val frame = FrameLayout(activity).apply { setBackgroundColor(Color.BLACK) }
        activity.setContentView(frame)
        val view = LayoutInflater.from(activity).inflate(R.layout.player_controls, frame, false)
        frame.addView(view)
        build(view)
        return frame
    }

    private fun View.title(anime: String, items: List<String>) {
        findViewById<TextView>(R.id.exo_anime_title).text = anime
        findViewById<Spinner>(R.id.exo_ep_sel).adapter = NoPaddingArrayAdapter(context, R.layout.item_dropdown, items)
    }

    private fun episodeMode(v: View) {
        v.title("Andon Yakkyoku Nisshi", listOf("Episode 6: The Night Market"))
        // Subtitle and audio buttons show once the episode has tracks.
        v.findViewById<View>(R.id.exo_sub).visibility = View.VISIBLE
        v.findViewById<View>(R.id.exo_audio).visibility = View.VISIBLE
        v.findViewById<View>(R.id.exo_skip_op_ed).visibility = View.VISIBLE
    }

    private fun themeMode(v: View) {
        v.title("Andon Yakkyoku Nisshi", listOf("OP 1 · Paper Lanterns at Dawn"))
        listOf(
            R.id.exo_source, R.id.exo_sub, R.id.exo_audio, R.id.exo_settings,
            R.id.exo_skip_op_ed, R.id.exo_cast, R.id.exo_skip_timestamp, R.id.exo_skip,
        ).forEach { id -> v.findViewById<View>(id)?.visibility = View.GONE }
        v.findViewById<ImageButton>(R.id.exo_theme_repeat).apply {
            visibility = View.VISIBLE
            setImageResource(R.drawable.ic_round_repeat_24)
        }
        v.findViewById<View>(androidx.media3.ui.R.id.exo_playback_speed).visibility = View.VISIBLE
        v.findViewById<View>(R.id.exo_theme_favourite).visibility = View.VISIBLE
    }

    @Test fun episode() = shot(controls(::episodeMode), "player/episode")

    @Test fun episode_nowPlaying() = shot(controls { v ->
        episodeMode(v)
        v.findViewById<TextView>(R.id.exo_now_playing).apply {
            visibility = View.VISIBLE
            text = ani.dantotsu.animethemes.NowPlaying.label(Fixtures.themes.first().auto)
            setCompoundDrawablesRelativeWithIntrinsicBounds(R.drawable.ic_round_favorite_border_24, 0, 0, 0)
        }
    }, "player/episode_now_playing")

    @Test fun episode_lively() = shot(controls { v ->
        episodeMode(v)
        LivelyControls.dress(v)
        v.findViewById<ImageButton>(R.id.exo_skip_op_ed).showActive(true)
    }, "player/episode_lively")

    @Test fun lively_groupWithoutButtonsHasNoPill() {
        val frame = controls { v ->
            themeMode(v)
            LivelyControls.dress(v)
        }
        frame.measure(
            View.MeasureSpec.makeMeasureSpec(2392, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
        )
        org.junit.Assert.assertEquals(0, frame.findViewById<View>(R.id.exo_bottom_start).measuredWidth)
        org.junit.Assert.assertTrue(frame.findViewById<View>(R.id.exo_bottom_end).measuredWidth > 0)
    }

    /** The arrow used to hang between the title and the lines below it, and slid down with the song. */
    @Test fun backStaysOnTheTitlesLine_andPreviousAndNextAreEquallyFarFromPlay() {
        for (lively in listOf(true, false)) for (song in listOf(true, false)) {
            val frame = controls { v ->
                episodeMode(v)
                v.findViewById<View>(R.id.exo_now_playing).visibility = if (song) View.VISIBLE else View.GONE
                if (lively) LivelyControls.dress(v)
            }
            frame.measure(
                View.MeasureSpec.makeMeasureSpec(2392, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            )
            frame.layout(0, 0, 2392, 1080)
            fun middle(id: Int) = Rect().also { frame.findViewById<View>(id).run { it.set(0, 0, width, height); (frame as FrameLayout).offsetDescendantRectToMyCoords(this, it) } }
            val where = "lively=$lively song=$song"
            assertEquals(where, middle(R.id.exo_ep_sel).centerY(), middle(R.id.exo_back).centerY())
            assertEquals(where, middle(R.id.exo_lock).centerY(), middle(R.id.exo_back).centerY())
            if (lively) for (id in listOf(R.id.exo_skip, R.id.exo_bottom_end)) {
                assertEquals(where, middle(R.id.exo_top_actions).right, middle(id).right)
            }
            val play = middle(androidx.media3.ui.R.id.exo_play).centerX()
            assertEquals(where, (play - middle(R.id.exo_prev_ep).centerX()).toFloat(), (middle(R.id.exo_next_ep).centerX() - play).toFloat(), 1f)
        }
    }

    @Test fun theme() = shot(controls(::themeMode), "player/theme")

    @Test fun theme_failed() = shot(controls { v ->
        themeMode(v)
        v.findViewById<View>(R.id.exo_center_cont).visibility = View.GONE
        v.findViewById<View>(R.id.exo_theme_failed).visibility = View.VISIBLE
    }, "player/theme_failed")

    @Test @Config(fontScale = LARGE_FONT)
    fun episode_largeFont() = shot(controls(::episodeMode), "player/episode_font130")

    /** Changing the look in the settings of an open player used to reach only the play button. */
    @Test fun aLookChangedWhileThePlayerIsOpenLooksLikeOneItOpenedWith() {
        fun wear(vararg looks: PlayerLook): Bitmap {
            val frame = controls { v ->
                episodeMode(v)
                val dress = PlayerDress(v)
                looks.forEach { look ->
                    PrefManager.setVal(PrefName.PlayerLook, look.ordinal)
                    dress.wear()
                    PlayerButtons.showPlaying(v.findViewById(androidx.media3.ui.R.id.exo_play), false)
                    v.findViewById<ImageButton>(R.id.exo_skip_op_ed).showActive(true)
                }
            }
            frame.measure(
                View.MeasureSpec.makeMeasureSpec(2392, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            )
            frame.layout(0, 0, 2392, 1080)
            return Bitmap.createBitmap(2392, 1080, Bitmap.Config.ARGB_8888).also { frame.draw(Canvas(it)) }
        }
        val original = wear(PlayerLook.ORIGINAL)
        val modern = wear(PlayerLook.MODERN)
        assertFalse("the looks differ", original.sameAs(modern))
        assertEquals("to modern", "", difference(modern, wear(PlayerLook.ORIGINAL, PlayerLook.MODERN)))
        assertEquals("to original", "", difference(original, wear(PlayerLook.MODERN, PlayerLook.ORIGINAL)))
        assertEquals("there and back", "", difference(modern, wear(PlayerLook.MODERN, PlayerLook.ORIGINAL, PlayerLook.MODERN)))
    }

    /** Where two pictures differ, or nothing. */
    private fun difference(a: Bitmap, b: Bitmap): String {
        val area = Rect()
        val (one, other) = listOf(a, b).map { IntArray(it.width * it.height).also { px -> it.getPixels(px, 0, a.width, 0, 0, a.width, a.height) } }
        for (i in one.indices) if (one[i] != other[i]) area.union(Rect(i % a.width, i / a.width, i % a.width + 1, i / a.width + 1))
        return if (area.isEmpty) "" else area.toShortString()
    }
}
