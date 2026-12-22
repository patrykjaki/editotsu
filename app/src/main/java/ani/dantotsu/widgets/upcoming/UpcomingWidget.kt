package ani.dantotsu.widgets.upcoming

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.others.AppShortcuts
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.widgets.WidgetKind
import ani.dantotsu.widgets.WidgetStyle
import ani.dantotsu.widgets.WidgetStyle.Role
import ani.dantotsu.widgets.drawAsync
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The next episodes of the shows on the list. */
class UpcomingWidget : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_REFRESH) {
            WidgetKind.UPCOMING.prefs(context, 0).edit().remove(LAST_UPDATE).remove(SAVED_MEDIA).apply()
            WidgetKind.UPCOMING.redraw(context)
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) =
        drawAsync { draw(context, appWidgetManager, appWidgetIds) }

    /** The colours are shared, so they go with the last widget only. */
    override fun onDisabled(context: Context) {
        WidgetKind.UPCOMING.prefs(context, 0).edit().clear().apply()
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?
    ) = drawAsync { draw(context, appWidgetManager, intArrayOf(appWidgetId)) }

    companion object {
        internal const val SAVED_MEDIA = "serialized_media"
        internal const val LAST_UPDATE = "last_update"
        internal const val USER_ID = "user_id"
        private const val ACTION_REFRESH = "ani.dantotsu.widgets.upcoming.ACTION_REFRESH"
        private val LIST_ONLY = SizeF(110f, 60f)
        private val WITH_TITLE = SizeF(110f, 150f)

        private const val MAX_ROWS = 20
        private val drawing = Mutex()

        private suspend fun draw(context: Context, manager: AppWidgetManager, ids: IntArray) = drawing.withLock {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                // The rows go with the widget: asked to reload the list alone, newer Android versions
                // put the widget's previous look back over the one just sent.
                val user = PrefManager.getVal(PrefName.AnilistUserId, "")
                if (user.isNotEmpty() && WidgetKind.UPCOMING.prefs(context, 0).getString(USER_ID, null) != user) {
                    // Loading can take a while; until then it must not ask someone signed in to sign in.
                    val none = RemoteViews.RemoteCollectionItems.Builder().build()
                    ids.forEach { id ->
                        manager.updateAppWidget(id, views(context, id) {
                            setRemoteAdapter(R.id.widgetListView, none)
                            setTextViewText(R.id.emptyText, "")
                        })
                    }
                }
                val items = items(context)
                ids.forEach { id ->
                    manager.updateAppWidget(id, views(context, id) { setRemoteAdapter(R.id.widgetListView, items) })
                }
            } else {
                ids.forEach { id ->
                    val rows = Intent(context, UpcomingRemoteViewsService::class.java)
                        .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
                        .apply { data = Uri.parse(toUri(Intent.URI_INTENT_SCHEME)) }
                    @Suppress("DEPRECATION")
                    manager.updateAppWidget(id, views(context, id) { setRemoteAdapter(R.id.widgetListView, rows) })
                }
                @Suppress("DEPRECATION")
                manager.notifyAppWidgetViewDataChanged(ids, R.id.widgetListView)
            }
        }

        @RequiresApi(Build.VERSION_CODES.S)
        private fun items(context: Context): RemoteViews.RemoteCollectionItems {
            val factory = UpcomingRemoteViewsFactory(context)
            factory.onDataSetChanged()
            return RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1).apply {
                repeat(minOf(factory.count, MAX_ROWS)) { i -> factory.getViewAt(i)?.let { addItem(factory.getItemId(i), it) } }
            }.build()
        }

        internal fun views(context: Context, widgetId: Int, fillList: RemoteViews.() -> Unit): RemoteViews {
            val style = WidgetStyle.of(context, WidgetKind.UPCOMING.prefs(context, widgetId), WidgetKind.UPCOMING)
            val signedIn = PrefManager.getVal(PrefName.AnilistUserId, "").isNotEmpty()

            val home = Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            val refresh = PendingIntent.getBroadcast(
                context, 0, Intent(context, UpcomingWidget::class.java).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val openRow = PendingIntent.getActivity(
                context, 0, home,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
            )
            // Signed out it says so, and home has the button for it.
            val openTitle = PendingIntent.getActivity(
                context, 1, if (signedIn) AppShortcuts.intent(context, AppShortcuts.CALENDAR) else home,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

            return WidgetStyle.responsive(context, widgetId, listOf(LIST_ONLY, WITH_TITLE)) { size ->
                RemoteViews(context.packageName, R.layout.upcoming_widget).apply {
                    style.background(context, this, widgetId)
                    setViewVisibility(R.id.headerLayout, if (size == WITH_TITLE) View.VISIBLE else View.GONE)
                    style.text(this, R.id.widgetTitle, Role.TITLE)
                    style.tint(this, R.id.refreshBackground, Role.ROW)
                    style.tint(this, R.id.refreshIcon, Role.TITLE)
                    setOnClickPendingIntent(R.id.refreshButton, refresh)
                    setOnClickPendingIntent(R.id.widgetContainer, openTitle)

                    setEmptyView(R.id.widgetListView, R.id.emptyText)
                    setTextViewText(R.id.emptyText, if (signedIn) context.getString(R.string.widget_upcoming_empty) else "")
                    fillList()
                    setViewVisibility(R.id.refreshButton, if (signedIn) View.VISIBLE else View.GONE)
                    style.signIn(this, signedIn)
                    style.text(this, R.id.emptyText, Role.TEXT)
                    setPendingIntentTemplate(R.id.widgetListView, openRow)
                }
            }
        }
    }
}
