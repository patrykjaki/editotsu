package ani.dantotsu.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import ani.dantotsu.widgets.continue_widget.ContinueWidget
import ani.dantotsu.widgets.continue_widget.StackWidget
import ani.dantotsu.widgets.statistics.ProfileStatsWidget
import ani.dantotsu.widgets.upcoming.UpcomingWidget
import tachiyomi.core.util.lang.launchIO

/** The home screen widgets, and where each keeps its colours. */
enum class WidgetKind(
    @param:StringRes val title: Int,
    private val provider: Class<out AppWidgetProvider>,
    private val textColorKey: String,
) {
    CONTINUE(R.string.widget_name_continue, ContinueWidget::class.java, "text_color"),
    STACK(R.string.widget_name_stack, StackWidget::class.java, "text_color"),
    UPCOMING(R.string.widget_name_upcoming, UpcomingWidget::class.java, "countdown_text_color"),
    STATS(R.string.widget_name_stats, ProfileStatsWidget::class.java, "stats_text_color");

    class ColorSlot(val key: String, val default: Int, val allowAlpha: Boolean)

    /** Top background, bottom background, title and text, in this order. */
    val colorSlots by lazy {
        listOf(
            ColorSlot(BACKGROUND, 0x80000000.toInt(), allowAlpha = true),
            ColorSlot("background_fade", Color.TRANSPARENT, allowAlpha = true),
            ColorSlot("title_text_color", Color.WHITE, allowAlpha = false),
            ColorSlot(textColorKey, Color.WHITE, allowAlpha = false),
        )
    }

    /** Profile stats keeps colours for each widget, the others share theirs. */
    fun prefs(context: Context, widgetId: Int): SharedPreferences = context.getSharedPreferences(
        when (this) {
            CONTINUE -> "ani.dantotsu.widgets.ContinueWidget"
            STACK -> "ani.dantotsu.widgets.StackWidget"
            UPCOMING -> "ani.dantotsu.widgets.UpcomingWidget"
            STATS -> "ani.dantotsu.widgets.Statistics.$widgetId"
        },
        Context.MODE_PRIVATE,
    )

    private fun ids(context: Context): IntArray =
        AppWidgetManager.getInstance(context)?.getAppWidgetIds(ComponentName(context, provider)) ?: intArrayOf()

    /** The widgets that show the colours of [widgetId]. */
    fun sharing(context: Context, widgetId: Int): IntArray =
        if (this == STATS) intArrayOf(widgetId) else (ids(context) + widgetId).distinct().toIntArray()

    /** Has the widgets drawn again by their provider. */
    fun redraw(context: Context, ids: IntArray = ids(context)) {
        if (ids.isEmpty()) return
        context.sendBroadcast(
            Intent(context, provider)
                .setAction(AppWidgetManager.ACTION_APPWIDGET_UPDATE)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        )
    }

    companion object {
        const val BACKGROUND = "background_color"
        private const val USE_APP_THEME = "use_app_theme"
        private const val LAST_LOOK = "last_look"

        /** On until it is switched off, also for widgets that saved colours before the switch existed. */
        fun usesAppTheme(prefs: SharedPreferences): Boolean =
            prefs.getBoolean(USE_APP_THEME, true)

        fun setUsesAppTheme(prefs: SharedPreferences, on: Boolean) =
            prefs.edit().putBoolean(USE_APP_THEME, on).apply()

        fun of(context: Context, widgetId: Int): WidgetKind? {
            val provider = AppWidgetManager.getInstance(context)?.getAppWidgetInfo(widgetId)?.provider ?: return null
            return entries.find { it.provider.name == provider.className }
        }

        /** Redraws the widgets once the app's theme or account is another one than they show. */
        fun followApp(context: Context) {
            if (entries.all { it.ids(context).isEmpty() }) return
            val look = "${WidgetStyle.appTheme(context).hashCode()} ${PrefManager.getVal<String>(PrefName.AnilistUserId)}"
            val prefs = context.getSharedPreferences("ani.dantotsu.widgets", Context.MODE_PRIVATE)
            if (prefs.getString(LAST_LOOK, null) == look) return
            prefs.edit().putString(LAST_LOOK, look).apply()
            entries.forEach { it.redraw(context) }
        }
    }
}

/** Draws widgets off the main thread and keeps the broadcast alive meanwhile; outside one there is nothing to keep. */
internal fun BroadcastReceiver.drawAsync(draw: suspend () -> Unit) {
    val broadcast: BroadcastReceiver.PendingResult? = goAsync()
    launchIO {
        try {
            draw()
        } catch (e: Exception) {
            Logger.log(e)
        } finally {
            broadcast?.finish()
        }
    }
}
