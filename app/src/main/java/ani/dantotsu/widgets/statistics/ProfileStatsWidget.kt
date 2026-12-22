package ani.dantotsu.widgets.statistics

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.api.Query
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.BitmapUtil.downloadImageAsBitmap
import ani.dantotsu.util.Logger
import ani.dantotsu.widgets.WidgetKind
import ani.dantotsu.widgets.WidgetStyle
import ani.dantotsu.widgets.WidgetStyle.Role
import ani.dantotsu.widgets.drawAsync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.NumberFormat

/** The AniList profile as a small card: banner, avatar and the numbers. */
class ProfileStatsWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) = drawAsync {
        appWidgetIds.forEach { update(context, appWidgetManager, it) }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach { WidgetKind.STATS.prefs(context, it).edit().clear().apply() }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?
    ) = onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))

    private class Stat(val key: String, val label: Int)

    internal class Pictures(val banner: Bitmap?, val avatar: Bitmap?, val favourites: List<Bitmap>)

    companion object {
        private const val MINUTES = "minutes_watched"
        private const val FAVOURITES = "favourite_covers"
        private val DAYS = Stat(MINUTES, R.string.profile_days)
        private val ANIME = Stat("anime_count", R.string.anime)
        private val EPISODES = Stat("episodes_watched", R.string.widget_stat_episodes)
        private val MANGA = Stat("manga_count", R.string.manga)
        private val CHAPTERS = Stat("chapters_read", R.string.widget_stat_chapters)
        private const val CARD_HEIGHT = 166f
        private const val TWO_LINES = 84f
        private const val WIDE = 260f
        private const val WITH_COVERS = 310f
        private val SIZES = listOf(
            SizeF(110f, 60f), SizeF(110f, TWO_LINES), SizeF(110f, CARD_HEIGHT),
            SizeF(WIDE, 60f), SizeF(WIDE, TWO_LINES), SizeF(WIDE, CARD_HEIGHT),
            SizeF(WITH_COVERS, TWO_LINES), SizeF(WITH_COVERS, CARD_HEIGHT),
        )
        private const val FRESH_FOR = 3 * 60 * 60 * 1000L

        /** One at a time: a resize sends several updates in a row, and only the first has to load. */
        private val updating = Mutex()

        internal suspend fun update(
            context: Context, manager: AppWidgetManager, widgetId: Int,
            load: suspend (Int) -> Query.UserProfile? = { Anilist.query.getUserProfile(it)?.data?.user },
        ) = updating.withLock {
            val prefs = WidgetKind.STATS.prefs(context, widgetId)
            val userId = PrefManager.getVal(PrefName.AnilistUserId, "").toIntOrNull()
            // Loading can take a while or fail; until then it must not ask someone signed in to sign in.
            if (userId != null && !prefs.isOf(userId)) {
                manager.updateAppWidget(widgetId, views(context, widgetId, userId, Pictures(null, null, emptyList())))
            }
            try {
                val stale = System.currentTimeMillis() - prefs.getLong("last_update", 0) > FRESH_FOR
                if (userId != null && (stale || !prefs.isOf(userId) || !prefs.contains(MINUTES))) {
                    load(userId)?.let { save(prefs, userId, it) }
                }
            } catch (e: Exception) {
                Logger.log(e)
            }
            manager.updateAppWidget(widgetId, views(context, widgetId, userId, pictures(prefs.takeIf { it.isOf(userId) })))
        }

        private fun save(prefs: SharedPreferences, userId: Int, user: Query.UserProfile) {
            val favourites = user.favourites?.run { anime.nodes + manga.nodes }.orEmpty()
            prefs.edit()
                .putLong("last_update", System.currentTimeMillis())
                .putInt("user_id", userId)
                .putString("user_name", user.name)
                .putString("avatar_url", user.avatar?.medium ?: "")
                .putString("banner_url", user.bannerImage ?: "")
                .putString(FAVOURITES, favourites.mapNotNull { it.coverImage.large }.take(2).joinToString("\n"))
                .putInt(MINUTES, user.statistics.anime.minutesWatched)
                .putInt("anime_count", user.statistics.anime.count)
                .putInt("episodes_watched", user.statistics.anime.episodesWatched)
                .putInt("manga_count", user.statistics.manga.count)
                .putInt("chapters_read", user.statistics.manga.chaptersRead)
                .apply()
        }

        private suspend fun pictures(prefs: SharedPreferences?): Pictures = coroutineScope {
            fun picture(url: String?) = async(Dispatchers.IO) { url?.takeIf { it.isNotEmpty() }?.let(::downloadImageAsBitmap) }
            val banner = picture(prefs?.getString("banner_url", null))
            val avatar = picture(prefs?.getString("avatar_url", null))
            val favourites = prefs?.getString(FAVOURITES, null).orEmpty().lines().map(::picture)
            Pictures(banner.await(), avatar.await(), favourites.awaitAll().filterNotNull())
        }

        /** Numbers kept from another account must never show. */
        private fun SharedPreferences.isOf(userId: Int?) = userId != null && getInt("user_id", 0) == userId

        internal fun views(context: Context, widgetId: Int, userId: Int?, pictures: Pictures): RemoteViews {
            val prefs = WidgetKind.STATS.prefs(context, widgetId)
            val known = prefs.isOf(userId)
            val style = WidgetStyle.of(context, prefs, WidgetKind.STATS)
            // Someone who only reads gets the chapters big instead of zero days.
            val onlyReads = known && prefs.getInt(MINUTES, 0) == 0 && prefs.getInt(CHAPTERS.key, 0) > 0
            val hero = if (onlyReads) CHAPTERS else DAYS
            val stats = if (onlyReads) listOf(MANGA, ANIME) else listOf(EPISODES, CHAPTERS, ANIME, MANGA)
            // Offline keeps the last numbers; dashes stand in until there are any.
            fun number(stat: Stat) = if (known) shown(stat, prefs.getInt(stat.key, 0)) else "–"

            val banner = pictures.banner?.let { WidgetStyle.banner(context, widgetId, it) }
            val avatar = pictures.avatar?.let(WidgetStyle::avatar)
            val favourites = pictures.favourites.takeIf { it.size == 2 }?.let { (front, back) -> WidgetStyle.fan(front, back) }
            // Through MainActivity so the app lock applies; it opens the profile.
            val open = PendingIntent.getActivity(
                context, 3, // 0 to 2 belong to the other widgets
                Intent(context, MainActivity::class.java)
                    .apply { if (userId != null) putExtra("username", userId.toString()) }
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            return WidgetStyle.responsive(context, widgetId, SIZES) { size ->
                RemoteViews(context.packageName, R.layout.statistics_widget).apply {
                    fun show(id: Int, shown: Boolean) = setViewVisibility(id, if (shown) View.VISIBLE else View.GONE)
                    style.background(context, this, widgetId)
                    setOnClickPendingIntent(R.id.widgetContainer, open)

                    show(R.id.headerLayout, size.height >= CARD_HEIGHT)
                    show(R.id.bannerImage, banner != null)
                    show(R.id.bannerWash, banner == null)
                    // It reaches into the round corner, which only launchers from Android 12 on cut off.
                    show(R.id.bannerShape, banner == null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
                    banner?.let { setImageViewBitmap(R.id.bannerImage, it) }
                    setImageViewBitmap(R.id.bannerShape, WidgetStyle.cookie)
                    style.tint(this, R.id.bannerWash, Role.SECONDARY_TILE)
                    style.tint(this, R.id.bannerShape, Role.TERTIARY_TILE)
                    show(R.id.avatarLayout, avatar != null)
                    avatar?.let { setImageViewBitmap(R.id.userAvatar, it) }
                    style.tint(this, R.id.avatarRing, Role.BACKGROUND)
                    setTextViewText(
                        R.id.userLabel,
                        prefs.getString("user_name", null)?.takeIf { known } ?: context.getString(R.string.widget_name_stats),
                    )
                    style.text(this, R.id.userLabel, Role.TITLE)

                    style.signIn(this, signedIn = userId != null)
                    show(R.id.statsBody, userId != null)
                    setImageViewBitmap(R.id.heroShape, WidgetStyle.cookie)
                    style.tint(this, R.id.heroShape, Role.ACCENT)
                    val big = number(hero)
                    setTextViewText(R.id.heroNumber, big)
                    setTextViewTextSize(R.id.heroNumber, TypedValue.COMPLEX_UNIT_SP, heroSize(size, big))
                    setTextViewText(R.id.heroLabel, context.getString(hero.label))
                    show(R.id.heroLabel, size.height >= TWO_LINES)
                    style.text(this, R.id.heroNumber, Role.ON_ACCENT)
                    style.text(this, R.id.heroLabel, Role.ON_ACCENT)

                    val columns = when {
                        size.height < TWO_LINES -> stats.chunked(1)
                        else -> stats.chunked(2)
                    }.take(if (size.width >= WIDE) 2 else 1)
                    listOf(R.id.statsFirst, R.id.statsSecond).forEachIndexed { index, column ->
                        removeAllViews(column)
                        show(column, index < columns.size)
                        columns.getOrNull(index)?.forEach { addView(column, statView(context, style, it, number(it))) }
                    }
                    show(R.id.favouriteCovers, favourites != null && size.width >= WITH_COVERS)
                    favourites?.let { setImageViewBitmap(R.id.favouriteCovers, it) }
                }
            }
        }

        /** The number stays inside the cookie, however long it is. */
        private fun heroSize(size: SizeF, number: String): Float = when {
            size.height < TWO_LINES -> 15f
            number.length <= 3 -> if (size.height >= CARD_HEIGHT || size.width < WIDE) 26f else 22f
            else -> 17f
        }

        /** Days keep one decimal until there are ten of them. */
        private fun shown(stat: Stat, value: Int): String {
            if (stat.key != MINUTES) return NumberFormat.getIntegerInstance().format(value)
            val days = value / 1440.0
            return NumberFormat.getNumberInstance().apply { maximumFractionDigits = if (days < 10) 1 else 0 }.format(days)
        }

        private fun statView(context: Context, style: WidgetStyle, stat: Stat, number: String) =
            RemoteViews(context.packageName, R.layout.item_statistics_widget).apply {
                setTextViewText(R.id.tileNumber, number)
                setTextViewText(R.id.tileLabel, context.getString(stat.label))
                style.text(this, R.id.tileNumber, Role.TITLE)
                style.text(this, R.id.tileLabel, Role.TEXT)
            }
    }
}
