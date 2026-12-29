package ani.dantotsu.media.anime.player

enum class PlaybackTarget {
    LOCAL,
    REMOTE_CAST
}

class PlaybackCoordinator(
    private val getEngine: () -> PlaybackEngine?,
    private val audioFocusController: AudioFocusController
) {

    var userPlayIntent: Boolean = true
        private set

    var audioFocusState: FocusState = FocusState.NONE
        private set

    var isBecomingNoisySuppressed: Boolean = false
        private set

    var isLifecycleSuppressed: Boolean = false
        private set

    /**
     * Asked first when the person presses play or pause; true when the watch party does it for
     * everyone through [follow].
     */
    var onPerson: ((playing: Boolean) -> Boolean)? = null

    /** Paused for a reason of this phone alone: another app took the sound, the sleep timer, a closed player. */
    private var stoppedHere = false

    /** Not playing (or not here) because of this phone, whatever the person or a watch party wants. */
    val heldHere: Boolean
        get() = stoppedHere || isBecomingNoisySuppressed || isLifecycleSuppressed ||
                playbackTarget != PlaybackTarget.LOCAL || audioFocusState == FocusState.TRANSIENT_LOSS ||
                audioFocusState == FocusState.DELAYED || audioFocusState == FocusState.FAILED

    /** Play was asked for while the player was off screen. */
    private var playWhenVisible = false

    var playbackTarget: PlaybackTarget = PlaybackTarget.LOCAL
        private set

    enum class FocusState {
        NONE,
        GRANTED,
        DELAYED,
        FAILED,
        TRANSIENT_LOSS,
        TRANSIENT_CAN_DUCK
    }

    init {
        audioFocusController.setListener { change ->
            handleAudioFocusChange(change)
        }
    }

    val shouldPlayLocally: Boolean
        get() = playbackTarget == PlaybackTarget.LOCAL &&
                userPlayIntent &&
                audioFocusState == FocusState.GRANTED &&
                !isBecomingNoisySuppressed &&
                !isLifecycleSuppressed

    fun play() {
        userPlayIntent = true
        isBecomingNoisySuppressed = false
        stoppedHere = false

        if (playbackTarget == PlaybackTarget.REMOTE_CAST) {
            // Handled by remote cast player
            return
        }
        if (isLifecycleSuppressed) {
            // Off screen: a stream that finishes loading late, or a headset's play button,
            // must not start sound without a picture. It starts when the player is back.
            playWhenVisible = true
            getEngine()?.pause()
            return
        }

        val result = audioFocusController.requestFocus()
        when (result) {
            is FocusResult.Granted -> {
                audioFocusState = FocusState.GRANTED
                getEngine()?.play()
            }
            is FocusResult.Delayed -> {
                audioFocusState = FocusState.DELAYED
                getEngine()?.pause()
            }
            is FocusResult.Failed -> {
                audioFocusState = FocusState.FAILED
                getEngine()?.pause()
            }
        }
    }

    /** Plays or pauses because somebody wants that, not because of this phone. */
    fun follow(playing: Boolean) {
        if (playing) play() else {
            pause()
            stoppedHere = false
        }
    }

    /** A press on play or pause, on screen, in the notification or on a headset. */
    fun personSets(playing: Boolean) {
        if (playing) {
            // whatever stopped this phone is over: the person wants to go on
            isBecomingNoisySuppressed = false
            stoppedHere = false
        }
        if (onPerson?.invoke(playing) != true) follow(playing)
    }

    fun pause() {
        stoppedHere = true
        userPlayIntent = false
        playWhenVisible = false
        if (playbackTarget == PlaybackTarget.LOCAL) {
            getEngine()?.pause()
        }
    }

    fun togglePlayPause() {
        // paused by a headphone unplug or audio focus still has userPlayIntent set:
        // the tap should resume, not "pause" an already paused player
        val playing = if (playbackTarget == PlaybackTarget.LOCAL) shouldPlayLocally else userPlayIntent
        personSets(!playing)
    }

    private fun handleAudioFocusChange(change: FocusChangeType) {
        if (playbackTarget == PlaybackTarget.REMOTE_CAST) return

        when (change) {
            FocusChangeType.GAIN -> {
                audioFocusState = FocusState.GRANTED
                if (userPlayIntent && !isBecomingNoisySuppressed && !isLifecycleSuppressed) {
                    getEngine()?.play()
                }
            }
            FocusChangeType.LOSS_TRANSIENT,
            FocusChangeType.LOSS_TRANSIENT_CAN_DUCK -> {
                audioFocusState = FocusState.TRANSIENT_LOSS
                getEngine()?.pause()
            }
            FocusChangeType.LOSS -> {
                audioFocusState = FocusState.NONE
                userPlayIntent = false
                stoppedHere = true
                getEngine()?.pause()
                audioFocusController.abandonFocus()
            }
        }
    }

    fun onBecomingNoisy() {
        isBecomingNoisySuppressed = true
        if (playbackTarget == PlaybackTarget.LOCAL) {
            getEngine()?.pause()
        }
    }

    fun setLifecycleSuppressed(suppressed: Boolean) {
        isLifecycleSuppressed = suppressed
        if (playbackTarget == PlaybackTarget.LOCAL) {
            if (suppressed) {
                getEngine()?.pause()
            } else if (playWhenVisible) {
                playWhenVisible = false
                play()
            } else if (userPlayIntent && audioFocusState == FocusState.GRANTED && !isBecomingNoisySuppressed) {
                getEngine()?.play()
            }
        }
    }

    fun setPlaybackTarget(target: PlaybackTarget) {
        if (playbackTarget == target) return
        playbackTarget = target

        if (target == PlaybackTarget.REMOTE_CAST) {
            getEngine()?.pause()
            audioFocusController.abandonFocus()
            audioFocusState = FocusState.NONE
        } else {
            if (userPlayIntent) {
                play()
            }
        }
    }

    fun release() {
        audioFocusController.abandonFocus()
        audioFocusController.setListener(null)
        onPerson = null
        audioFocusState = FocusState.NONE
        userPlayIntent = false
        playWhenVisible = false
    }
}
