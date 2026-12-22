package ani.dantotsu.animethemes

import android.graphics.drawable.Animatable
import android.content.res.ColorStateList
import android.widget.ImageButton
import androidx.appcompat.content.res.AppCompatResources
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.others.showCookie
import ani.dantotsu.others.showRunning
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.CircularProgressIndicator

/** Shows pause or play and says so; morphs between them unless it is the [first] time. */
internal fun MaterialButton.showPlayPause(pause: Boolean, first: Boolean) {
    contentDescription = context.getString(if (pause) R.string.theme_pause else R.string.theme_play)
    if (first) {
        setIconResource(if (pause) R.drawable.ic_round_pause_24 else R.drawable.ic_round_play_arrow_24)
        return
    }
    val morph = AppCompatResources.getDrawable(context, if (pause) R.drawable.anim_play_to_pause else R.drawable.anim_pause_to_play)
    icon = morph
    (morph as? Animatable)?.start()
}

/** The ring around a play button: how far the song is. */
internal fun CircularProgressIndicator.showSong(state: ThemeAudioState) {
    val position = if (state.durationMs > 0L) (state.positionMs * max / state.durationMs).toInt() else 0
    showRunning(position.takeUnless { state.buffering }, running = state.showsPause)
}

/**
 * A list row's play button: quiet until its song is loaded, then a filled cookie that stays while
 * the song is paused. Returns whether the song is loaded, for the row's own colour.
 */
internal fun ImageButton.showSong(state: ThemeAudioState, track: ThemeTrack, animate: Boolean): Boolean {
    val loaded = state.matches(track)
    val pause = loaded && state.showsPause
    val primary = context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
    setImageResource(if (pause) R.drawable.ic_round_pause_24 else R.drawable.ic_round_play_arrow_24)
    contentDescription = context.getString(if (pause) R.string.theme_pause else R.string.theme_play)
    imageTintList = ColorStateList.valueOf(
        if (loaded) context.getThemeColor(com.google.android.material.R.attr.colorOnPrimary) else primary
    )
    showCookie(loaded, primary, context.getThemeColor(com.google.android.material.R.attr.colorSurface), animate, turns = pause)
    return loaded
}
