package ani.dantotsu.media.anime.player

import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.ImageButton
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isVisible
import androidx.media3.ui.TimeBar
import ani.dantotsu.R
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.others.AniSkip
import ani.dantotsu.others.AniSkip.getType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import ani.dantotsu.together.android.WatchParty
import ani.dantotsu.together.android.personSeeksTo

class PlayerAniSkipManager(
    private val activity: AppCompatActivity,
    private val timeBar: TimeBar?,
    private val model: MediaDetailsViewModel,
    private val exoSkipOpEd: ImageButton,
    private val exoSkip: View,
    private val skipTimeButton: View,
    private val skipTimeText: TextView,
    private val timeStampText: TextView,
    private val getEngine: () -> PlaybackEngine?
) {

    private val handler = Handler(Looper.getMainLooper())
    private var isUpdating = false
    private var currentTimeStamp: AniSkip.Stamp? = null
    private val skippedTimeStamps: MutableList<AniSkip.Stamp> = mutableListOf()
    private var countDownTimer: CountDownTimer? = null
    private var disappeared = false
    private var functionStarted = false
    var isTimeStampsLoaded = false
    /**
     * The lookup already started for this episode ("<episode>:<duration known>"), so a seek or
     * rebuffer does not run the provider chain again. Cleared on episode change.
     */
    var timeStampsRequestKey: String? = null
    /** In PiP: auto-skip still runs, the skip button is not shown. */
    var buttonsSuppressed = false

    private val updateRunnable = object : Runnable {
        override fun run() {
            updateTimeStamp()
            if (isUpdating) {
                handler.postDelayed(this, 500)
            }
        }
    }

    fun init(track: Boolean = true) {
        setupTimeStampsObserver()
        setupSkipOpEdButton()
        if (track && PrefManager.getVal(PrefName.TimeStampsEnabled)) {
            startTracking()
        }
    }

    private fun setupTimeStampsObserver() {
        model.timeStamps.observe(activity) { stamps ->
            if (!stamps.isNullOrEmpty()) {
                isTimeStampsLoaded = true
                val adGroups = stamps.flatMap {
                    listOf(
                        (it.interval.startTime * 1000).toLong(),
                        (it.interval.endTime * 1000).toLong()
                    )
                }.toLongArray()
                val playedAdGroups = stamps.flatMap {
                    listOf(false, false)
                }.toBooleanArray()
                timeBar?.setAdGroupTimesMs(adGroups, playedAdGroups, adGroups.size)
                showSkipButton()
            } else {
                isTimeStampsLoaded = false
                exoSkipOpEd.visibility = View.GONE
                timeBar?.setAdGroupTimesMs(longArrayOf(), booleanArrayOf(), 0)
            }
        }
    }

    /** Only with times to skip, and unless it was switched off. */
    fun showSkipButton() {
        exoSkipOpEd.isVisible = isTimeStampsLoaded && PlayerButtons.AutoSkip.shown
    }

    // Crossed out = off; the label lets screen readers say the same thing.
    private fun updateSkipOpEdLook() {
        val on = PrefManager.getVal<Boolean>(PrefName.AutoSkipOPED)
        exoSkipOpEd.setImageResource(if (on) R.drawable.ic_round_fast_forward_24 else R.drawable.ic_auto_skip_off_24)
        exoSkipOpEd.showActive(on)
        exoSkipOpEd.contentDescription = activity.getString(
            if (on) R.string.player_cd_auto_skip_on else R.string.player_cd_auto_skip_off
        )
    }

    private fun setupSkipOpEdButton() {
        updateSkipOpEdLook()
        exoSkipOpEd.setOnClickListener {
            val enabled = PrefManager.getVal<Boolean>(PrefName.AutoSkipOPED)
            if (enabled) {
                snackString(activity.getString(R.string.disabled_auto_skip), activity)
                PrefManager.setVal(PrefName.AutoSkipOPED, false)
            } else {
                snackString(activity.getString(R.string.auto_skip), activity)
                PrefManager.setVal(PrefName.AutoSkipOPED, true)
            }
            updateSkipOpEdLook()
        }
    }

    /** The settings may have changed while the video waited. */
    fun settingsChanged() {
        if (PrefManager.getVal(PrefName.TimeStampsEnabled)) startTracking() else {
            stopTracking()
            hideSkipButtons()
            resetForNewEpisode()
        }
        if (!PrefManager.getVal<Boolean>(PrefName.ShowTimeStampButton)) hideSkipButtons()
        updateSkipOpEdLook()
    }

    fun startTracking() {
        isUpdating = true
        handler.removeCallbacks(updateRunnable)
        handler.post(updateRunnable)
    }

    fun stopTracking() {
        isUpdating = false
        handler.removeCallbacks(updateRunnable)
        cancelTimer()
        // The countdown is gone; without this the skip button never auto-hid after a resume.
        functionStarted = false
    }

    fun hideSkipButtons() {
        cancelTimer()
        // The skip button stood in for +time; put that back with it (theme mode has neither).
        if (skipTimeButton.isVisible) exoSkip.isVisible = PrefManager.getVal<Int>(PrefName.SkipTime) > 0
        skipTimeButton.visibility = View.GONE
        timeStampText.text = ""
        disappeared = true
        functionStarted = false
    }

    fun resetForNewEpisode() {
        disappeared = false
        functionStarted = false
        isTimeStampsLoaded = false
        timeStampsRequestKey = null
        // The previous episode's ranges must not skip anything in the next one.
        if (Looper.myLooper() == Looper.getMainLooper()) model.timeStamps.value = null
        else model.timeStamps.postValue(null)
        skippedTimeStamps.clear()
        cancelTimer()
    }


    fun skipCurrentInterval() {
        val new = currentTimeStamp ?: return
        val engine = getEngine() ?: return
        engine.skipPast(new)
    }

    private fun cancelTimer() {
        countDownTimer?.cancel()
        countDownTimer = null
    }

    private fun updateTimeStamp() {
        val engine = getEngine() ?: return
        if (engine.playbackState is PlaybackState.Idle) return

        val playerCurrentTime = engine.positionMs / 1000.0
        currentTimeStamp = model.timeStamps.value?.find { timestamp ->
            timestamp.interval.startTime <= playerCurrentTime &&
                    playerCurrentTime < (timestamp.interval.endTime - 1)
        }

        val new = currentTimeStamp
        timeStampText.text = if (new != null) {
            fun disappearSkip() {
                functionStarted = true
                skipTimeButton.showPlayerPill()
                exoSkip.visibility = View.GONE
                skipTimeText.text = new.skipType.getType().lowercase()
                skipTimeButton.setOnClickListener {
                    engine.skipPast(new)
                }

                cancelTimer()
                countDownTimer = object : CountDownTimer(5000, 1000) {
                    override fun onTick(millisUntilFinished: Long) {
                        if (currentTimeStamp == null) {
                            skipTimeButton.visibility = View.GONE
                            exoSkip.isVisible = PrefManager.getVal<Int>(PrefName.SkipTime) > 0
                            disappeared = false
                            functionStarted = false
                            cancelTimer()
                        }
                    }

                    override fun onFinish() {
                        skipTimeButton.visibility = View.GONE
                        exoSkip.isVisible = PrefManager.getVal<Int>(PrefName.SkipTime) > 0
                        disappeared = true
                        functionStarted = false
                        cancelTimer()
                    }
                }.start()
            }

            if (!buttonsSuppressed && PrefManager.getVal(PrefName.ShowTimeStampButton)) {
                if (!functionStarted && !disappeared && PrefManager.getVal(PrefName.AutoHideTimeStamps)) {
                    disappearSkip()
                } else if (!PrefManager.getVal<Boolean>(PrefName.AutoHideTimeStamps)) {
                    skipTimeButton.showPlayerPill()
                    exoSkip.visibility = View.GONE
                    skipTimeText.text = new.skipType.getType().lowercase()
                    skipTimeButton.setOnClickListener {
                        engine.skipPast(new)
                    }
                }
            }

            // in a watch party an automatic skip would move everyone, several times over
            val mayAutoSkip = !WatchParty.inRoom
            if (mayAutoSkip && PrefManager.getVal(PrefName.AutoSkipOPED) &&
                (new.skipType == "op" || new.skipType == "ed") &&
                !skippedTimeStamps.contains(new)
            ) {
                engine.skipPast(new)
                skippedTimeStamps.add(new)
            }

            if (mayAutoSkip && PrefManager.getVal(PrefName.AutoSkipRecap) &&
                new.skipType == "recap" &&
                !skippedTimeStamps.contains(new)
            ) {
                engine.skipPast(new)
                skippedTimeStamps.add(new)
            }

            new.skipType.getType()
        } else {
            disappeared = false
            functionStarted = false
            skipTimeButton.visibility = View.GONE
            exoSkip.isVisible = PrefManager.getVal<Int>(PrefName.SkipTime) > 0
            ""
        }
    }

    private fun PlaybackEngine.skipPast(stamp: AniSkip.Stamp) =
        personSeeksTo((stamp.interval.endTime * 1000).toLong(), exact = true)
}
