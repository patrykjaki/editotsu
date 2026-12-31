package ani.dantotsu.others

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.annotation.DrawableRes
import androidx.appcompat.app.AppCompatDelegate
import androidx.appcompat.content.res.AppCompatResources
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.getThemeColor
import ani.dantotsu.isOnline
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.themes.ThemeManager
import ani.dantotsu.themes.ThemeSwitch
import ani.dantotsu.util.Logger
import ani.dantotsu.widgets.continue_widget.ContinueWidget

/** The menu a long press on the app icon opens. Everything goes through [MainActivity], so the app lock applies. */
object AppShortcuts {
    const val EXTRA = "shortcut"
    const val SEARCH = "search"
    const val CALENDAR = "calendar"
    private const val DOWNLOADS = "downloads"
    private const val CONTINUE = "continue"
    private val ICON_BACKGROUND = com.google.android.material.R.attr.colorPrimaryContainer
    private val ICON_COLOR = com.google.android.material.R.attr.colorOnPrimaryContainer

    @Volatile
    private var shown: List<Any?>? = null

    fun intent(context: Context, target: String): Intent = Intent(context, MainActivity::class.java)
        .setAction(Intent.ACTION_MAIN)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        .putExtra(EXTRA, target)

    /** The page a shortcut opens on top of the main screen; Search is a tab of it, so it has none. */
    fun page(context: Context, incoming: Intent): Intent? = when (incoming.getStringExtra(EXTRA)) {
        CALENDAR -> NavTab.CALENDAR.intent(context)
            .takeIf { isOnline(context) && !PrefManager.getVal<Boolean>(PrefName.OfflineMode) }
        DOWNLOADS -> NavTab.DOWNLOADS.intent(context)
        else -> null
    }

    /** Draws icons, so call it off the main thread. */
    fun update(context: Context) {
        try {
            val themed = ThemeManager.themedContext(context, isDark(context))
            // Setting them again closes the menu if it is open, so only when it would look different.
            val look = listOf(
                ContinueWidget.last(context)?.run { "$mediaId $title" },
                PrefManager.getVal<String>(PrefName.AppPassword).isNotEmpty(),
                themed.getThemeColor(ICON_BACKGROUND), themed.getThemeColor(ICON_COLOR),
            )
            if (look == shown) return
            ShortcutManagerCompat.setDynamicShortcuts(context, build(context, themed))
            shown = look
        } catch (e: Exception) {
            // a launcher without shortcuts, or too many changes in a row
            Logger.log(e)
        }
    }

    internal fun build(context: Context, themed: Context): List<ShortcutInfoCompat> {
        fun shortcut(id: String, label: String, @DrawableRes icon: Int, intent: Intent, rank: Int) =
            ShortcutInfoCompat.Builder(context, id)
                .setShortLabel(label)
                .setIcon(IconCompat.createWithAdaptiveBitmap(icon(themed, icon)))
                .setIntent(intent)
                .setRank(rank)
                .build()

        val last = ContinueWidget.last(context)?.let {
            val locked = PrefManager.getVal<String>(PrefName.AppPassword).isNotEmpty()
            val action = context.getString(if (it.anime) R.string.continue_watching else R.string.continue_reading)
            shortcut(
                CONTINUE, if (locked) action else it.title,
                it.icon,
                it.intent(context).setAction(Intent.ACTION_MAIN), 0,
            )
        }
        return listOfNotNull(
            last,
            shortcut(SEARCH, context.getString(R.string.search), R.drawable.ic_round_search_24, intent(context, SEARCH), 1),
            shortcut(CALENDAR, context.getString(R.string.release_calendar), R.drawable.ic_round_calendar_today_24, intent(context, CALENDAR), 2),
            shortcut(DOWNLOADS, context.getString(NavTab.DOWNLOADS.label), R.drawable.ic_download_24, intent(context, DOWNLOADS), 3),
        )
    }

    /** An adaptive icon: 108 units, of which the launcher shows the middle 72. */
    private fun icon(themed: Context, @DrawableRes glyph: Int): Bitmap {
        val unit = 3
        val bitmap = Bitmap.createBitmap(108 * unit, 108 * unit, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(themed.getThemeColor(ICON_BACKGROUND))
        AppCompatResources.getDrawable(themed, glyph)?.mutate()?.run {
            setTint(themed.getThemeColor(ICON_COLOR))
            setBounds(36 * unit, 36 * unit, 72 * unit, 72 * unit)
            draw(canvas)
        }
        return bitmap
    }

    private fun isDark(context: Context): Boolean =
        when (ThemeSwitch.nightModeForPref(PrefManager.getVal(PrefName.DarkMode))) {
            AppCompatDelegate.MODE_NIGHT_YES -> true
            AppCompatDelegate.MODE_NIGHT_NO -> false
            else -> context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
                Configuration.UI_MODE_NIGHT_YES
        }
}
