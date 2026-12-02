package ani.dantotsu.forum

import android.os.Bundle
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import ani.dantotsu.R
import ani.dantotsu.initActivity
import ani.dantotsu.themes.ThemeManager

/** Standalone host for [ForumFragment] when launched directly outside [ani.dantotsu.profile.activity.FeedActivity]. */
class ForumActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ThemeManager(this).applyTheme()
        val container = FrameLayout(this).apply { id = R.id.forumFragmentContainer }
        setContentView(container)
        initActivity(this)

        if (supportFragmentManager.findFragmentById(R.id.forumFragmentContainer) == null) {
            supportFragmentManager.beginTransaction()
                .replace(R.id.forumFragmentContainer, ForumFragment.newInstance(embedded = false))
                .commitNow()
        }
    }
}
