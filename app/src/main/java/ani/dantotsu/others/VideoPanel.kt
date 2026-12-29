package ani.dantotsu.others

import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.view.View
import android.view.WindowManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import ani.dantotsu.keepLeftToRight
import com.google.android.material.color.MaterialColors
import com.google.android.material.sidesheet.SideSheetDialog

/**
 * What the player opens in landscape: a panel at the right edge. The video and its subtitles
 * stay as bright as they are, so a change can be seen right away.
 */
object VideoPanel {

    fun fits(context: Context) = context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    fun create(context: Context): SideSheetDialog = SideSheetDialog(context).apply {
        setFitsSystemWindows(false)
        keepLeftToRight()
        window?.let { window ->
            window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            // no system bars sliding in over the player
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowCompat.getInsetsController(window, window.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    /** Width and surface, once the dialog is shown. */
    fun fit(dialog: Dialog, content: View, widthDp: Int) {
        dialog.findViewById<View>(com.google.android.material.R.id.m3_side_sheet)?.apply {
            updateLayoutParams { width = (widthDp * resources.displayMetrics.density).toInt() }
            backgroundTintList = ColorStateList.valueOf(
                MaterialColors.getColor(content, com.google.android.material.R.attr.colorSurfaceContainerLow)
            )
        }
    }

    /** Keeps the content clear of a camera hole or a navigation bar at the right edge. */
    fun clearEdge(content: View) {
        ViewCompat.setOnApplyWindowInsetsListener(content) { view, insets ->
            val edge = insets.getInsets(
                WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.navigationBars()
            )
            view.updatePadding(right = edge.right)
            insets
        }
        ViewCompat.requestApplyInsets(content)
    }
}
