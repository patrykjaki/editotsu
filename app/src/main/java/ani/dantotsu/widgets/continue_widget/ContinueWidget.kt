package ani.dantotsu.widgets.continue_widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.others.AppShortcuts
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.BitmapUtil
import ani.dantotsu.util.Logger
import ani.dantotsu.widgets.WidgetKind
import ani.dantotsu.widgets.WidgetStyle
import ani.dantotsu.widgets.WidgetStyle.Role
import ani.dantotsu.widgets.drawAsync
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import tachiyomi.core.util.lang.launchIO

/** The last thing watched or read, one tap away. */
class ContinueWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = drawAsync {
        val last = last(context)
        val cover = last?.cover?.takeIf { it.isNotEmpty() }?.let { BitmapUtil.downloadImageAsBitmap(it) }
        appWidgetIds.forEach { id ->
            appWidgetManager.updateAppWidget(id, views(context, id, last, cover))
        }
    }

    override fun onDisabled(context: Context) {
        WidgetKind.CONTINUE.prefs(context, 0).edit().clear().apply()
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?
    ) = onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))

    class Last(val title: String, val detail: String?, val cover: String?, val mediaId: Int, val anime: Boolean) {
        @get:DrawableRes
        val icon: Int get() = if (anime) R.drawable.ic_round_play_arrow_24 else R.drawable.ic_round_import_contacts_24

        @get:StringRes
        val action: Int get() = if (anime) R.string.continue_watching else R.string.continue_reading

        /** Its page; with [resume] the next episode or chapter opens there, like from the home Continue row. */
        fun intent(context: Context, resume: Boolean = true): Intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra("mediaId", mediaId)
            .putExtra("mediaType", if (anime) TYPE_ANIME else TYPE_MANGA)
            .putExtra("continue", resume)
            .putExtra(MediaDetailsActivity.EXTRA_RESUME, resume)
    }

    companion object {
        private const val PREFS_NAME = "ContinueWidgetPrefs"
        private const val KEY_RECENT = "recent"
        private const val MAX_RECENT = 8
        private const val KEY_TITLE = "active_title"
        private const val KEY_COVER = "active_cover"
        private const val KEY_DETAIL = "active_detail"
        private const val KEY_MEDIA_ID = "active_media_id"
        private const val KEY_MEDIA_TYPE = "active_media_type"
        private const val TYPE_ANIME = "ANIME"
        private const val TYPE_MANGA = "MANGA"
        private const val BUTTON_WIDTH = 230f
        private const val DETAIL_HEIGHT = 64f
        private const val TWO_LINES = 74f
        private const val HEADER_HEIGHT = 88f
        private const val TALL = 130f
        private val SIZES = listOf(110f, BUTTON_WIDTH).flatMap { width ->
            listOf(40f, DETAIL_HEIGHT, TWO_LINES, HEADER_HEIGHT, TALL).map { SizeF(width, it) }
        }

        private fun state(context: Context) = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

        fun last(context: Context): Last? = recent(context).firstOrNull()

        /** What was opened, the latest first and each title once. */
        fun recent(context: Context): List<Last> = state(context).run {
            val saved = getString(KEY_RECENT, null) ?: return listOfNotNull(onlyOne())
            return try {
                JSONArray(saved).run { (0 until length()).map { read(getJSONObject(it)) } }
            } catch (e: JSONException) {
                Logger.log(e)
                emptyList()
            }
        }

        /** Versions before 0.9.5 kept a single title. */
        private fun SharedPreferences.onlyOne(): Last? {
            val id = getInt(KEY_MEDIA_ID, 0)
            val title = getString(KEY_TITLE, null)
            if (id <= 0 || title.isNullOrEmpty()) return null
            return Last(title, getString(KEY_DETAIL, null), getString(KEY_COVER, null), id, getString(KEY_MEDIA_TYPE, null) != TYPE_MANGA)
        }

        private fun read(json: JSONObject) = Last(
            json.getString(KEY_TITLE), json.optString(KEY_DETAIL).ifEmpty { null }, json.optString(KEY_COVER).ifEmpty { null },
            json.getInt(KEY_MEDIA_ID), json.getString(KEY_MEDIA_TYPE) != TYPE_MANGA,
        )

        private fun write(last: Last) = JSONObject()
            .put(KEY_TITLE, last.title).put(KEY_DETAIL, last.detail).put(KEY_COVER, last.cover)
            .put(KEY_MEDIA_ID, last.mediaId).put(KEY_MEDIA_TYPE, if (last.anime) TYPE_ANIME else TYPE_MANGA)

        /** Shown at once: the player may stay open in a small window next to the widget. */
        fun watching(context: Context, title: String?, coverUrl: String?, detail: String?, mediaId: Int) {
            record(context, title, coverUrl, detail, mediaId, TYPE_ANIME)
            show(context.applicationContext)
        }

        /** Called on every page, so the reader calls [show] itself when it is left. */
        fun reading(context: Context, title: String?, coverUrl: String?, detail: String?, mediaId: Int) =
            record(context, title, coverUrl, detail, mediaId, TYPE_MANGA)

        /** Puts what was recorded on the widget and the app icon's menu. */
        fun show(context: Context) {
            WidgetKind.CONTINUE.redraw(context)
            WidgetKind.STACK.redraw(context)
            launchIO { AppShortcuts.update(context) }
        }

        /** Nothing is recorded in incognito. */
        private fun record(context: Context, title: String?, cover: String?, detail: String?, mediaId: Int, type: String) {
            if (title.isNullOrEmpty() || PrefManager.getVal<Boolean>(PrefName.Incognito)) return
            val recent = recent(context)
            if (recent.firstOrNull()?.let { it.mediaId == mediaId && it.detail == detail } == true) return
            val opened = Last(title, detail, cover, mediaId, type == TYPE_ANIME)
            val kept = (listOf(opened) + recent.filter { it.mediaId != mediaId }).take(MAX_RECENT)
            state(context).edit().putString(KEY_RECENT, JSONArray(kept.map(::write)).toString()).apply()
        }

        internal fun views(context: Context, widgetId: Int, last: Last?, cover: Bitmap?): RemoteViews {
            val style = WidgetStyle.of(context, WidgetKind.CONTINUE.prefs(context, widgetId), WidgetKind.CONTINUE)
            fun tap(request: Int, resume: Boolean) = PendingIntent.getActivity(
                context, request, last?.intent(context, resume) ?: AppShortcuts.intent(context, AppShortcuts.SEARCH),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val resume = tap(2, true)
            val page = tap(6, false) // 3 to 5 belong to the other widgets
            val artwork = cover?.let { WidgetStyle.backdrop(context, widgetId, it) }
            val sideCover = cover?.let { WidgetStyle.sideCover(context, widgetId, it) }
            val shapedCover = cover?.takeUnless { style.hasOwnBackground }?.let(WidgetStyle::shaped)
            return WidgetStyle.responsive(context, widgetId, SIZES) { size ->
                val wide = size.width >= BUTTON_WIDTH
                if (!wide && size.height >= TALL && last != null && shapedCover != null) {
                    return@responsive shaped(context, widgetId, style, last, shapedCover, page, resume)
                }
                RemoteViews(context.packageName, R.layout.widget_continue).apply {
                    style.background(context, this, widgetId)
                    style.artwork(this, artwork)
                    // Without room for the button the whole widget is the button.
                    val button = wide && size.height >= TWO_LINES
                    setOnClickPendingIntent(R.id.widgetContainer, if (button) page else resume)
                    setOnClickPendingIntent(R.id.widgetButton, resume)
                    setContentDescription(R.id.widgetButton, context.getString(last?.action ?: R.string.search))

                    val density = context.resources.displayMetrics.density
                    val side = (16 * density).toInt()
                    val edge = if (size.height >= HEADER_HEIGHT) side else (8 * density).toInt()
                    setViewPadding(R.id.widgetContent, side, edge, side, edge)
                    setViewVisibility(R.id.widgetHeader, if (size.height >= HEADER_HEIGHT && (wide || size.height >= TALL)) View.VISIBLE else View.GONE)
                    setInt(
                        R.id.widgetTitle, "setMaxLines",
                        when {
                            size.height >= TALL -> 3
                            size.height >= TWO_LINES && !wide -> 2
                            else -> 1
                        },
                    )
                    setTextViewText(
                        R.id.widgetHeader,
                        context.getString(last?.action ?: R.string.app_name),
                    )
                    setTextViewText(R.id.widgetTitle, last?.title ?: context.getString(R.string.widget_continue_empty_title))
                    setTextViewText(R.id.widgetDetail, last?.detail.orEmpty())
                    setViewVisibility(R.id.widgetDetail, if (last?.detail.isNullOrEmpty() || size.height < DETAIL_HEIGHT) View.GONE else View.VISIBLE)
                    style.text(this, R.id.widgetHeader, Role.ACCENT)
                    style.text(this, R.id.widgetTitle, Role.TITLE)
                    style.text(this, R.id.widgetDetail, Role.TEXT)

                    setViewVisibility(R.id.widgetCover, if (sideCover != null) View.VISIBLE else View.GONE)
                    sideCover?.let { setImageViewBitmap(R.id.widgetCover, it) }

                    setViewVisibility(R.id.widgetButton, if (button) View.VISIBLE else View.GONE)
                    setImageViewBitmap(R.id.widgetButtonShape, WidgetStyle.cookie)
                    setImageViewResource(
                        R.id.widgetButtonIcon,
                        last?.icon ?: R.drawable.ic_round_search_24,
                    )
                    style.tint(this, R.id.widgetButtonShape, Role.ACCENT)
                    style.tint(this, R.id.widgetButtonIcon, Role.ON_ACCENT)
                }
            }
        }

        /** With room for a square: the cover in a shape, the button and the episode over its edge. */
        private fun shaped(context: Context, widgetId: Int, style: WidgetStyle, last: Last, cover: Bitmap, page: PendingIntent, resume: PendingIntent) =
            RemoteViews(context.packageName, R.layout.widget_continue_shaped).apply {
                val density = context.resources.displayMetrics.density
                val (side, top) = WidgetStyle.squareInset(context, widgetId).let { (x, y) -> (x * density).toInt() to (y * density).toInt() }
                setViewPadding(R.id.widgetContainer, side, top, side, top)
                setOnClickPendingIntent(R.id.widgetContainer, page)
                setOnClickPendingIntent(R.id.widgetButtonShape, resume)
                setContentDescription(R.id.widgetButtonShape, context.getString(last.action))
                setContentDescription(R.id.widgetContainer, listOfNotNull(last.title, last.detail).joinToString(", "))
                setImageViewBitmap(R.id.widgetCover, cover)
                // "Chapter 12 (4/20)" is too long for the pill; the chapter is what matters.
                setTextViewText(R.id.widgetDetail, last.detail?.substringBefore(" (").orEmpty())
                val shown = if (last.detail.isNullOrEmpty()) View.GONE else View.VISIBLE
                setViewVisibility(R.id.widgetDetail, shown)
                setViewVisibility(R.id.widgetDetailBackground, shown)
                setImageViewResource(R.id.widgetButtonIcon, last.icon)
                style.tint(this, R.id.widgetDetailBackground, Role.TERTIARY_TILE)
                style.text(this, R.id.widgetDetail, Role.ON_TERTIARY_TILE)
                style.tint(this, R.id.widgetButtonShape, Role.ACCENT)
                style.tint(this, R.id.widgetButtonIcon, Role.ON_ACCENT)
            }
    }
}
