package ani.dantotsu.widgets.upcoming

import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.download.savedMediaGson
import ani.dantotsu.media.Media
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.BitmapUtil.downloadImageAsBitmap
import ani.dantotsu.util.Logger
import ani.dantotsu.widgets.WidgetKind
import ani.dantotsu.widgets.WidgetStyle
import ani.dantotsu.widgets.WidgetStyle.Role
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking

class UpcomingRemoteViewsFactory(private val context: Context) : RemoteViewsService.RemoteViewsFactory {
    private class Row(val id: Int, val title: String, val cover: String?, val episode: Int?, val airsAt: Long)

    @Volatile
    private var rows: List<Row> = emptyList()
    @Volatile
    private var style: WidgetStyle? = null
    private val prefs = WidgetKind.UPCOMING.prefs(context, 0)

    override fun onCreate() = Unit

    /** Runs on a background thread, also right after [onCreate]. */
    override fun onDataSetChanged() {
        style = WidgetStyle.of(context, prefs, WidgetKind.UPCOMING)
        try {
            val user = PrefManager.getVal<String>(PrefName.AnilistUserId)
            if (user.isEmpty()) {
                rows = emptyList()
                return
            }
            val savedAt = prefs.getLong(UpcomingWidget.LAST_UPDATE, 0)
            val age = System.currentTimeMillis() - savedAt
            val saved = prefs.getString(UpcomingWidget.SAVED_MEDIA, null)
                ?.takeIf { prefs.getString(UpcomingWidget.USER_ID, null) == user }
                ?.let(::read)
            val outdated = saved == null || age > FRESH_FOR ||
                saved.any { (it.timeUntilAiring ?: 0) <= age || it.anime?.nextAiringEpisode == null }
            // What was saved stays on screen while the list can't be loaded.
            saved?.let { rows = it.airing(savedAt) }
            if (!outdated) return
            if (saved == null) rows = emptyList()
            val loaded = runBlocking(Dispatchers.IO) {
                Anilist.getSavedToken()
                Anilist.query.getUpcomingAnime(user)
            } ?: return
            val now = System.currentTimeMillis()
            rows = loaded.airing(now)
            prefs.edit()
                .putLong(UpcomingWidget.LAST_UPDATE, now)
                .putString(UpcomingWidget.USER_ID, user)
                .putString(UpcomingWidget.SAVED_MEDIA, savedMediaGson.toJson(loaded))
                .apply()
        } catch (e: Exception) {
            Logger.log(e)
        }
    }

    private fun read(json: String): List<Media>? = try {
        savedMediaGson.fromJson(json, Array<Media>::class.java)?.toList()
    } catch (e: Exception) {
        Logger.log(e)
        null
    }

    /** What still airs, once per title. */
    private fun List<Media>.airing(loadedAt: Long): List<Row> = distinctBy { it.id }.mapNotNull { media ->
        val airsAt = loadedAt + (media.timeUntilAiring ?: return@mapNotNull null)
        if (airsAt <= System.currentTimeMillis()) return@mapNotNull null
        Row(media.id, media.userPreferredName, media.cover, media.anime?.nextAiringEpisode?.let { it + 1 }, airsAt)
    }.sortedBy { it.airsAt }

    override fun getViewAt(position: Int): RemoteViews? {
        val row = rows.getOrNull(position) ?: return null
        val style = style ?: return null
        return RemoteViews(context.packageName, R.layout.item_upcoming_widget).apply {
            setTextViewText(R.id.rowTitle, row.title)
            setTextViewText(R.id.rowDetail, detail(row))
            val left = row.airsAt - System.currentTimeMillis()
            val today = left < DateUtils.DAY_IN_MILLIS
            setTextViewText(R.id.rowCountdown, countdown(left))
            style.text(this, R.id.rowTitle, Role.TITLE)
            style.text(this, R.id.rowDetail, Role.TEXT)
            style.text(this, R.id.rowCountdown, if (today) Role.ON_ACCENT else Role.ON_SECONDARY_TILE)
            style.tint(this, R.id.rowBackground, Role.ROW)
            style.tint(this, R.id.rowCountdownBackground, if (today) Role.ACCENT else Role.SECONDARY_TILE)
            val cover = row.cover?.takeIf { it.isNotEmpty() }?.let { downloadImageAsBitmap(it) }
            setViewVisibility(R.id.rowCover, if (cover != null) View.VISIBLE else View.GONE)
            cover?.let { setImageViewBitmap(R.id.rowCover, WidgetStyle.rowCover(it)) }
            setOnClickFillInIntent(R.id.widget_item, Intent().putExtra("mediaId", row.id))
        }
    }

    private fun detail(row: Row): String {
        val soon = row.airsAt - System.currentTimeMillis() < 6 * DateUtils.DAY_IN_MILLIS
        val airs = DateUtils.formatDateTime(
            context, row.airsAt,
            if (soon) DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY or DateUtils.FORMAT_SHOW_TIME
            else DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_NO_YEAR,
        )
        val episode = row.episode ?: return airs
        return context.getString(
            R.string.calendar_time_and_distance, context.getString(R.string.episode_n, episode.toString()), airs,
        )
    }

    override fun getCount(): Int = rows.size
    override fun getLoadingView(): RemoteViews? = null
    override fun getViewTypeCount(): Int = 1
    override fun getItemId(position: Int): Long = rows.getOrNull(position)?.id?.toLong() ?: position.toLong()
    override fun hasStableIds(): Boolean = true
    override fun onDestroy() {
        rows = emptyList()
    }

    companion object {
        private const val FRESH_FOR = 4 * 60 * 60 * 1000L

        /** "1d 4h", "16h", "45m": short, and still true when the widget is drawn an hour later. */
        internal fun countdown(left: Long): String {
            val minutes = left / DateUtils.MINUTE_IN_MILLIS
            val hours = minutes / 60
            val days = hours / 24
            return when {
                days > 0 && hours % 24 > 0 -> "${days}d ${hours % 24}h"
                days > 0 -> "${days}d"
                hours > 0 -> "${hours}h"
                else -> "${minutes.coerceAtLeast(1)}m"
            }
        }
    }
}
