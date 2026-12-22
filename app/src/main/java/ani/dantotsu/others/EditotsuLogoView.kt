package ani.dantotsu.others

import android.content.Context
import android.graphics.drawable.Animatable
import android.util.AttributeSet
import androidx.appcompat.widget.AppCompatImageView
import ani.dantotsu.R
import ani.dantotsu.setSafeOnClickListener

/** Shared animated Editotsu logo used in Settings and Onboarding. Tapping replays the animation. */
class EditotsuLogoView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : AppCompatImageView(context, attrs, defStyleAttr) {

    init {
        if (drawable == null) {
            setImageResource(R.drawable.anim_splash)
        }
        setOnLogoClickListener(null)
    }

    fun play() {
        (drawable as? Animatable)?.start()
    }

    /** Jumps to the finished logo, for a page that takes over from the system splash screen. */
    fun showFinished() {
        (drawable as? Animatable)?.run {
            start()
            stop()
        }
    }

    fun setOnLogoClickListener(onClick: (() -> Unit)? = null) {
        setSafeOnClickListener {
            play()
            onClick?.invoke()
        }
    }
}
