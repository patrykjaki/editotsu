package ani.dantotsu.media.anime.player

import ani.dantotsu.others.DarkOverlay
import android.content.res.ColorStateList
import android.graphics.Color
import android.widget.ImageView
import ani.dantotsu.px
import android.view.Gravity
import android.animation.ObjectAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.drawable.Animatable
import android.media.AudioManager
import android.media.AudioManager.STREAM_MUSIC
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.animation.AnimationUtils
import android.widget.TextView
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import androidx.core.math.MathUtils.clamp
import androidx.core.view.updateLayoutParams
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.GesturesListener
import ani.dantotsu.R
import ani.dantotsu.others.ExpressivePillHelper
import ani.dantotsu.brightnessConverter
import ani.dantotsu.circularReveal
import ani.dantotsu.dp
import ani.dantotsu.getCurrentBrightnessValue
import ani.dantotsu.hideSystemBars
import ani.dantotsu.others.ResettableTimer
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toPx
import ani.dantotsu.together.android.personSeeksBy
import com.google.android.material.slider.Slider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How long the volume or brightness bar stays after the last change. */
private const val LEVEL_BAR_MS = 1000L

class PlayerGestureManager(
    private val activity: AppCompatActivity,
    private val playerView: VideoPlayerView,
    private val exoBrightnessCont: View,
    private val exoVolumeCont: View,
    private val exoBrightness: Slider,
    private val exoVolume: Slider,
    private val getEngine: () -> PlaybackEngine?,
    private val isPlayerInitialized: () -> Boolean,
    private val onSeekCommitted: ((Long) -> Unit)? = null
) {

    private val handler = Handler(Looper.getMainLooper())
    private var notchHeight = 0
    var isLocked = false
    private var isSeeking = false
    private var isFastForwarding = false
    private var seekTimesF = 0
    private var seekTimesR = 0
    private var pendingSeekTargetMs = -1L
    private val seekTimerF = ResettableTimer()
    private val seekTimerR = ResettableTimer()

    private var fastForwardStartX = 0f
    private var fastForwardInitialSpeed = 1f
    private var lastFastForwardSpeed = 1f

    private val minLongPressSpeed = 0.25f
    private val maxLongPressSpeed = 4f
    private val dragSpeedSensitivity = 4f
    private val minSpeedUpdateDelta = 0.01f
    private val horizontalDeadZoneRatio = 0.03f

    private val temporarySpeed = TemporaryPlaybackSpeed(getEngine) { speed ->
        playerView.findViewById<TextView>(R.id.exo_fast_forward_text).apply {
            text = PlayerDisplayFormat.speed(speed)
            showPlayerPill()
        }
    }

    val holdsSpeed get() = isFastForwarding

    fun stopTemporarySpeed() {
        isFastForwarding = false
        temporarySpeed.stop()
        playerView.findViewById<TextView>(R.id.exo_fast_forward_text).visibility = View.GONE
    }

    fun updateNotchHeight(height: Int) {
        this.notchHeight = height
        checkNotch()
    }

    fun checkNotch() {
        if (notchHeight != 0) {
            val orientation = activity.resources.configuration.orientation
            playerView
                .findViewById<View>(R.id.exo_controller_margin)
                ?.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                    if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
                        marginStart = notchHeight
                        marginEnd = notchHeight
                        topMargin = 0
                    } else {
                        topMargin = notchHeight
                        marginStart = 0
                        marginEnd = 0
                    }
                }
            playerView.findViewById<View>(androidx.media3.ui.R.id.exo_buffering)?.translationY =
                (if (orientation == Configuration.ORIENTATION_LANDSCAPE) 0 else (notchHeight + 8.toPx)).dp
            // either bar can be on either side (PlayerSwipes)
            val side = 16f.px + if (orientation == Configuration.ORIENTATION_LANDSCAPE) notchHeight else 0
            for (bar in listOf(exoBrightnessCont, exoVolumeCont)) bar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
                marginStart = side
                marginEnd = side
            }
            // in line with the +time button it stands in for, and clear of the camera
            playerView.findViewById<View>(R.id.exo_skip_timestamp)
                ?.updateLayoutParams<ViewGroup.MarginLayoutParams> { marginEnd = side }
            playerView.findViewById<View>(R.id.exo_up_next)
                ?.updateLayoutParams<ViewGroup.MarginLayoutParams> { marginEnd = side }
        }
    }

    /** The bars on their way in or out. */
    private val slides = mutableListOf<ObjectAnimator>()
    private var entering = emptyList<androidx.dynamicanimation.animation.SpringAnimation>()

    fun handleController() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && activity.isInPictureInPictureMode) {
            return
        }
        val overshoot = AnimationUtils.loadInterpolator(activity, R.anim.over_shoot)
        val controllerDuration = (300 * PrefManager.getVal<Float>(PrefName.AnimationSpeed)).toLong()

        val lively = PlayerLook.worn.lively && controllerDuration > 0
        // Everything goes where it belongs first, so leaving can start while the controls still come in.
        entering.forEach { if (it.isRunning) it.skipToEnd() }
        entering = emptyList()
        slides.removeAll { !it.isRunning }

        fun animate(id: Int, property: String, from: Float, to: Float) =
            ObjectAnimator.ofFloat(playerView.findViewById(id), property, from, to).apply {
                setAutoCancel(true)
                if (property == "translationY") interpolator = overshoot
                duration = controllerDuration
                start()
            }.also { slides += it }

        // A tap during the fade-out brings the controls back instead of fading them out again.
        if (playerView.isControllerFullyVisible && !playerView.isControllerHiding) {
            animate(R.id.exo_controller, "alpha", 1f, 0f)
            animate(R.id.exo_bottom_cont, "translationY", 0f, 128f)
            animate(R.id.exo_timeline_cont, "translationY", 0f, 128f)
            animate(R.id.exo_top_cont, "translationY", 0f, -128f)
            playerView.hideControllerAfter(controllerDuration)
        } else {
            checkNotch()
            slides.forEach { it.cancel() }
            playerView.showController()
            animate(R.id.exo_controller, "alpha", 0f, 1f)
            if (lively) entering = LivelyControls.enter(playerView) else {
                animate(R.id.exo_bottom_cont, "translationY", 128f, 0f)
                animate(R.id.exo_timeline_cont, "translationY", 128f, 0f)
                animate(R.id.exo_top_cont, "translationY", -128f, 0f)
            }
        }
    }

    /** Buttons to seek with, for those who switched double tap off. */
    fun showSeekButtons() {
        val shown = if (PrefManager.getVal(PrefName.DoubleTap)) View.GONE else View.VISIBLE
        for (id in listOf(R.id.exo_fast_forward_button_cont, R.id.exo_fast_rewind_button_cont)) {
            playerView.findViewById<View>(id)?.visibility = shown
        }
    }

    fun seek(forward: Boolean, event: MotionEvent? = null) {
        val engine = getEngine() ?: return
        val seekTime = PrefManager.getVal<Int>(PrefName.SeekTime)
        val forwardText = playerView.findViewById<TextView>(R.id.exo_fast_forward_anim)
        val rewindText = playerView.findViewById<TextView>(R.id.exo_fast_rewind_anim)
        val fastForwardCard = playerView.findViewById<View>(R.id.exo_fast_forward)
        val fastRewindCard = playerView.findViewById<View>(R.id.exo_fast_rewind)

        val deltaMs = if (forward) seekTime * 1000L else -seekTime * 1000L
        val maxDur = engine.durationMs.takeIf { it > 0L } ?: Long.MAX_VALUE
        if (!isSeeking || pendingSeekTargetMs < 0L) {
            pendingSeekTargetMs = engine.positionMs.coerceAtLeast(0L)
        }
        pendingSeekTargetMs = (pendingSeekTargetMs + deltaMs).coerceIn(0L, maxDur)

        val (card, text) = if (forward) {
            val t = "+${seekTime * ++seekTimesF}"
            forwardText.text = t
            handler.post { engine.personSeeksBy(seekTime * 1000L) }
            fastForwardCard to forwardText
        } else {
            val t = "-${seekTime * ++seekTimesR}"
            rewindText.text = t
            handler.post { engine.personSeeksBy(-seekTime * 1000L) }
            fastRewindCard to rewindText
        }

        val showCardAnim = ObjectAnimator.ofFloat(card, "alpha", 0f, 1f).setDuration(300)
        val showTextAnim = ObjectAnimator.ofFloat(text, "alpha", 0f, 1f).setDuration(150)

        fun startAnim() {
            // The pill is already there on the next taps: it bumps with every step.
            if (isSeeking && PlayerLook.worn.lively) ExpressivePillHelper.popTap(text, startScale = 0.85f)
            else showTextAnim.start()
            (text.compoundDrawables.firstNotNullOfOrNull { it } as? Animatable)?.apply {
                if (!isRunning) start()
            }
            if (!isSeeking && event != null) {
                playerView.hideController()
                card.circularReveal(event.x.toInt(), event.y.toInt(), !forward, 800)
                showCardAnim.start()
            }
        }

        fun stopAnim() {
            handler.post {
                showCardAnim.cancel()
                showTextAnim.cancel()
                ObjectAnimator.ofFloat(card, "alpha", card.alpha, 0f).setDuration(150).start()
                ObjectAnimator.ofFloat(text, "alpha", 1f, 0f).setDuration(150).start()
            }
        }

        startAnim()
        isSeeking = true

        if (forward) {
            seekTimerR.reset(
                {
                    val committedTarget = pendingSeekTargetMs
                    pendingSeekTargetMs = -1L
                    isSeeking = false
                    stopAnim()
                    seekTimesF = 0
                    if (committedTarget >= 0L) {
                        handler.post { onSeekCommitted?.invoke(committedTarget) }
                    }
                },
                850
            )
        } else {
            seekTimerF.reset(
                {
                    val committedTarget = pendingSeekTargetMs
                    pendingSeekTargetMs = -1L
                    isSeeking = false
                    stopAnim()
                    seekTimesR = 0
                    if (committedTarget >= 0L) {
                        handler.post { onSeekCommitted?.invoke(committedTarget) }
                    }
                },
                850
            )
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    fun initGestures() {
        val audioManager = activity.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val gestureSpeed = (300 * PrefManager.getVal<Float>(PrefName.AnimationSpeed)).toLong()

        val brightnessRunnable = Runnable {
            if (exoBrightnessCont.visibility == View.VISIBLE) {
                val currentAlpha = exoBrightnessCont.alpha
                if (currentAlpha > 0f) {
                    val anim = ObjectAnimator.ofFloat(exoBrightnessCont, "alpha", currentAlpha, 0f)
                    anim.duration = gestureSpeed
                    anim.addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            exoBrightnessCont.visibility = View.GONE
                            exoBrightnessCont.alpha = 1f
                            checkNotch()
                        }
                    })
                    anim.start()
                } else {
                    exoBrightnessCont.visibility = View.GONE
                    exoBrightnessCont.alpha = 1f
                    checkNotch()
                }
            }
        }

        val volumeRunnable = Runnable {
            if (exoVolumeCont.visibility == View.VISIBLE) {
                val currentAlpha = exoVolumeCont.alpha
                if (currentAlpha > 0f) {
                    val anim = ObjectAnimator.ofFloat(exoVolumeCont, "alpha", currentAlpha, 0f)
                    anim.duration = gestureSpeed
                    anim.addListener(object : android.animation.AnimatorListenerAdapter() {
                        override fun onAnimationEnd(animation: android.animation.Animator) {
                            exoVolumeCont.visibility = View.GONE
                            exoVolumeCont.alpha = 1f
                            checkNotch()
                        }
                    })
                    anim.start()
                } else {
                    exoVolumeCont.visibility = View.GONE
                    exoVolumeCont.alpha = 1f
                    checkNotch()
                }
            }
        }

        fun brightnessHide() {
            handler.removeCallbacks(brightnessRunnable)
            handler.postDelayed(brightnessRunnable, LEVEL_BAR_MS)
        }

        fun volumeHide() {
            handler.removeCallbacks(volumeRunnable)
            handler.postDelayed(volumeRunnable, LEVEL_BAR_MS)
        }

        exoBrightnessCont.visibility = View.GONE
        exoVolumeCont.visibility = View.GONE

        playerView.setControllerVisibilityListener { visibility ->
            if (visibility == View.GONE) {
                activity.hideSystemBars()
                brightnessHide()
                volumeHide()
            }
        }

        playerView.findViewById<View>(R.id.exo_full_area)?.setOnClickListener {
            handleController()
        }

        showSeekButtons()
        playerView.findViewById<View>(R.id.exo_fast_forward_button)?.setOnClickListener {
            if (isPlayerInitialized()) seek(true)
        }
        playerView.findViewById<View>(R.id.exo_fast_rewind_button)?.setOnClickListener {
            if (isPlayerInitialized()) seek(false)
        }

        // The settings can change while the player is open, so each gesture asks for its own.
        run {
            fun doubleTap(forward: Boolean, event: MotionEvent) {
                if (!isLocked && isPlayerInitialized() && PrefManager.getVal<Boolean>(PrefName.DoubleTap)) {
                    seek(forward, event)
                }
            }

            val brightnessPercent = playerView.findViewById<TextView>(R.id.exo_brightness_percent)
            val volumePercent = playerView.findViewById<TextView>(R.id.exo_volume_percent)
            for (level in listOf(exoBrightness, exoVolume)) {
                DarkOverlay.tint(level)
                // The slider leaves room at both ends of its track; hang that over the card's edges,
                // so 0% is empty and 100% is full.
                level.updateLayoutParams {
                    height = (level.parent as View).layoutParams.height + 2 * level.trackSidePadding
                }
            }
            val brightnessIcon = playerView.findViewById<ImageView>(R.id.exo_brightness_icon)
            val volumeIcon = playerView.findViewById<ImageView>(R.id.exo_volume_icon)
            val onFill = ColorStateList.valueOf(DarkOverlay.onAccent(activity))
            val onVideo = ColorStateList.valueOf(Color.WHITE)
            fun showLevel(text: TextView, icon: ImageView, value: Float) {
                text.text = activity.getString(R.string.percent_value, (value * 10).roundToInt())
                // the fill has reached the middle of the icon
                icon.imageTintList = if (value >= 1.3f) onFill else onVideo
            }
            fun showVolume(value: Float) {
                showLevel(volumePercent, volumeIcon, value)
                volumeIcon.setImageResource(
                    if (value > 0f) R.drawable.ic_round_volume_up_24 else R.drawable.ic_round_volume_off_24
                )
            }

            exoBrightness.value = (getCurrentBrightnessValue(activity) * 10f)
                .takeIf { it.isFinite() }?.coerceIn(0f, 10f) ?: 0f
            showLevel(brightnessPercent, brightnessIcon, exoBrightness.value)
            exoBrightness.addOnChangeListener { _, value, _ ->
                showLevel(brightnessPercent, brightnessIcon, value)
                val lp = activity.window.attributes
                lp.screenBrightness = brightnessConverter((value.takeIf { !it.isNaN() } ?: 0f) / 10, false)
                activity.window.attributes = lp
                brightnessHide()
            }

            val volumeMax = audioManager.getStreamMaxVolume(STREAM_MUSIC)
            exoVolume.value = if (volumeMax > 0) {
                (audioManager.getStreamVolume(STREAM_MUSIC).toFloat() / volumeMax * 10f)
                    .takeIf { it.isFinite() }?.coerceIn(0f, 10f) ?: 0f
            } else {
                0f
            }

            showVolume(exoVolume.value)
            exoVolume.addOnChangeListener { _, value, _ ->
                showVolume(value)
                val volume = ((value.takeIf { !it.isNaN() } ?: 0f) / 10 * volumeMax).roundToInt()
                audioManager.setStreamVolume(STREAM_MUSIC, volume, 0)
                volumeHide()
            }

            fun fastForward(event: MotionEvent) {
                // The lock blocks changing things in the player, speed included.
                if (isLocked) return
                val engine = getEngine() ?: return
                // the bars of a swipe before it would stay beside the speed
                for (hide in listOf(brightnessRunnable, volumeRunnable)) {
                    handler.removeCallbacks(hide)
                    hide.run()
                }
                isFastForwarding = true
                fastForwardStartX = event.rawX
                fastForwardInitialSpeed = clamp(engine.playbackSpeed * holdSpeed(), minLongPressSpeed, maxLongPressSpeed)
                temporarySpeed.start(fastForwardInitialSpeed)
                lastFastForwardSpeed = fastForwardInitialSpeed
            }

            fun updateFastForwardSpeed(event: MotionEvent) {
                if (getEngine() == null) return
                if (!isFastForwarding) return
                val width = playerView.width.toFloat().takeIf { it > 0f } ?: return
                val deltaX = event.rawX - fastForwardStartX
                if (abs(deltaX) < width * horizontalDeadZoneRatio) return
                val deltaRatio = deltaX / width
                val targetSpeed = clamp(
                    fastForwardInitialSpeed + (deltaRatio * dragSpeedSensitivity),
                    minLongPressSpeed,
                    maxLongPressSpeed
                )
                if (abs(targetSpeed - lastFastForwardSpeed) < minSpeedUpdateDelta) return
                temporarySpeed.update(targetSpeed)
                lastFastForwardSpeed = targetSpeed
            }

            fun stopFastForward() {
                stopTemporarySpeed()
            }

            var hiddenBySwipe = false
            fun attachSideGestureArea(
                areaId: Int,
                forward: Boolean,
            ) {
                val detector = GestureDetector(
                    activity,
                    object : GesturesListener() {
                        override fun onLongClick(event: MotionEvent) {
                            if (PrefManager.getVal(PrefName.FastForward)) fastForward(event)
                        }

                        override fun onDoubleClick(event: MotionEvent) {
                            doubleTap(forward, event)
                        }

                        override fun onScrollYClick(y: Float) {
                            if (!isLocked && PrefManager.getVal(PrefName.Gestures)) {
                                val volume = PlayerSwipes.chosen().changesVolume(right = forward)
                                val slider = if (volume) exoVolume else exoBrightness
                                val container = if (volume) exoVolumeCont else exoBrightnessCont
                                slider.value = clamp(slider.value + y / 100, 0f, 10f)
                                val other = if (volume) brightnessRunnable else volumeRunnable
                                handler.removeCallbacks(other)
                                other.run()
                                // beside the other hand, where the finger doesn't cover it
                                container.updateLayoutParams<FrameLayout.LayoutParams> {
                                    gravity = Gravity.CENTER_VERTICAL or if (forward) Gravity.START else Gravity.END
                                }
                                container.alpha = 1f
                                if (container.visibility != View.VISIBLE) {
                                    container.visibility = View.VISIBLE
                                }
                                if (volume) volumeHide() else brightnessHide()
                                // only the bar matters until the finger is lifted
                                if (playerView.isControllerFullyVisible && !playerView.isControllerHiding) {
                                    hiddenBySwipe = true
                                    handleController()
                                }
                            }
                        }

                        override fun onSingleClick(event: MotionEvent) =
                            if (isSeeking) doubleTap(forward, event) else handleController()
                    }
                )
                val area = playerView.findViewById<View>(areaId)
                area?.isClickable = true
                area?.setOnTouchListener { v, event ->
                    detector.onTouchEvent(event)
                    when (event.action) {
                        MotionEvent.ACTION_MOVE -> updateFastForwardSpeed(event)
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            stopFastForward()
                            if (hiddenBySwipe) {
                                hiddenBySwipe = false
                                if (!playerView.isControllerFullyVisible || playerView.isControllerHiding) handleController()
                            }
                            if (exoVolumeCont.visibility == View.VISIBLE) volumeHide()
                            if (exoBrightnessCont.visibility == View.VISIBLE) brightnessHide()
                        }
                    }
                    v.performClick()
                    true
                }
            }

            attachSideGestureArea(
                areaId = R.id.exo_rewind_area,
                forward = false,
            )
            attachSideGestureArea(
                areaId = R.id.exo_forward_area,
                forward = true,
            )
        }
    }
}
