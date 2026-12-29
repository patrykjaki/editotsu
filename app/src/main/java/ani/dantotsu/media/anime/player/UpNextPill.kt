package ani.dantotsu.media.anime.player

import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import ani.dantotsu.R
import com.google.android.material.progressindicator.CircularProgressIndicator

/** Draws the "Up next" pill of player_view.xml; [ani.dantotsu.media.anime.nextup.UpNext] decides when. */
class UpNextPill(player: View, onPlay: () -> Unit, onClose: () -> Unit) {
    private val pill: View = player.findViewById(R.id.exo_up_next)
    private val ring: CircularProgressIndicator = pill.findViewById(R.id.exo_up_next_ring)
    private val episode: TextView = pill.findViewById(R.id.exo_up_next_episode)
    private val close: View = pill.findViewById(R.id.exo_up_next_close)

    init {
        pill.setOnClickListener { onPlay() }
        close.setOnClickListener { onClose() }
    }

    /** [progress] fills the ring up to the moment the episode starts; null: it waits for a tap. */
    fun show(number: String, progress: Float?) {
        val context = pill.context
        val label = context.getString(R.string.episode_n, number)
        if (!pill.isVisible || episode.text.toString() != label) {
            episode.text = label
            pill.contentDescription = context.getString(R.string.up_next_cd, label)
        }
        ring.isVisible = progress != null
        progress?.let { ring.setProgressCompat((it * ring.max).toInt(), false) }
        close.contentDescription = context.getString(if (progress != null) R.string.up_next_stop else R.string.close)
        pill.showPlayerPill()
    }

    fun hide() {
        pill.isVisible = false
    }
}
