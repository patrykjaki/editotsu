package ani.dantotsu.animethemes

import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ani.dantotsu.databinding.ViewThemeMiniPlayerBinding
import com.bumptech.glide.Glide
import kotlinx.coroutines.launch

/**
 * Shared M3 Expressive mini bar for background audio-only AnimeThemes playback,
 * scoped to [ThemesActivity] and [MediaThemesFragment].
 */
object ThemeMiniPlayerBar {

    fun bind(
        owner: LifecycleOwner,
        binding: ViewThemeMiniPlayerBinding,
        onVisibilityChanged: (Boolean) -> Unit = {},
    ) {
        binding.themeMiniPlayPause.setOnClickListener { ThemeAudioSession.togglePlayPause() }
        binding.themeMiniNext.setOnClickListener { ThemeAudioSession.next() }
        binding.themeMiniClose.setOnClickListener { ThemeAudioSession.stop(binding.root.context) }
        binding.root.setOnClickListener {
            if (!ThemeNowPlayingSheet.show(binding.root.context)) {
                ThemeAudioSession.openInVideoPlayer(binding.root.context)
            }
        }

        var lastVisible = false
        var lastArtworkUrl: String? = null
        var lastPlaying: Boolean? = null
        owner.lifecycleScope.launch {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                ThemeAudioSession.state.collect { state ->
                    val track = state.track
                    val visible = state.active && track != null
                    binding.root.isVisible = visible
                    if (lastVisible != visible) {
                        lastVisible = visible
                        onVisibilityChanged(visible)
                    }
                    if (!visible || track == null) return@collect
                    binding.themeMiniTitle.text = track.songTitle.ifBlank { track.tag }
                    val subtitle = state.error ?: listOfNotNull(
                        track.tag.takeIf { it.isNotBlank() },
                        state.showTitle.takeIf { it.isNotBlank() },
                    ).joinToString(" · ")
                    binding.themeMiniSubtitle.text = subtitle
                    if (lastArtworkUrl != state.artworkUrl) {
                        lastArtworkUrl = state.artworkUrl
                        val art = state.artworkUrl
                        if (art.isNullOrBlank()) {
                            Glide.with(binding.themeMiniCover).clear(binding.themeMiniCover)
                            binding.themeMiniCover.isVisible = false
                            binding.themeMiniIconFallback.isVisible = true
                        } else {
                            binding.themeMiniCover.isVisible = true
                            binding.themeMiniIconFallback.isVisible = false
                            Glide.with(binding.themeMiniCover).load(art).centerCrop().into(binding.themeMiniCover)
                        }
                    }

                    if (lastPlaying != state.showsPause) {
                        binding.themeMiniPlayPause.showPlayPause(state.showsPause, first = lastPlaying == null)
                        lastPlaying = state.showsPause
                    }

                    binding.themeMiniNext.isVisible = state.hasNext
                    binding.themeMiniProgress.showSong(state)
                }
            }
        }
    }
}
