package ani.dantotsu.home.status

import android.os.CountDownTimer

class StoryTimer(
    private val updateInterval: Long
) {
    private lateinit var timer: CountDownTimer
    private var prevVal = 0
    private var pauseLength = 0L
    var onTimerCompleted: () -> Unit = {}
    var percentTick: (Int) -> Unit = {}
    var timeLeft: Long = 0
        private set

    /** Starts a story from the beginning, or with [remaining] left of it. */
    fun start(remaining: Long = updateInterval) {
        pauseLength = updateInterval - remaining
        timeLeft = remaining
        tick(remaining)
    }

    private fun tick(durationInMillis: Long) {
        cancel()
        timer = object : CountDownTimer(durationInMillis, 1) {
            override fun onTick(millisUntilFinished: Long) {
                timeLeft = millisUntilFinished
                val percent =
                    ((pauseLength + durationInMillis - millisUntilFinished) * 100 / (pauseLength + durationInMillis)).toInt()
                if (percent != prevVal) {
                    percentTick.invoke(percent)
                    prevVal = percent
                }
            }

            override fun onFinish() {
                // cleared first: the callback may start the next story
                pauseLength = 0
                timeLeft = 0
                onTimerCompleted.invoke()
            }
        }
        timer.start()
    }

    fun cancel() {
        if (::timer.isInitialized) {
            timer.cancel()
        }
    }

    fun pause() {
        if (::timer.isInitialized) {
            timer.cancel()
            pauseLength = updateInterval - timeLeft
        }
    }

    fun resume() {
        if (::timer.isInitialized && timeLeft > 0) {
            start(timeLeft)
        }
    }

    fun setOnTimerCompletedListener(onTimerCompleted: () -> Unit) {
        this.onTimerCompleted = onTimerCompleted
    }

    fun setOnPercentTickListener(percentTick: (Int) -> Unit) {
        this.percentTick = percentTick
    }
}
