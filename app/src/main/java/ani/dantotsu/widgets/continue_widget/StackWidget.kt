package ani.dantotsu.widgets.continue_widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import androidx.annotation.RequiresApi
import ani.dantotsu.MainActivity
import ani.dantotsu.R
import ani.dantotsu.others.AppShortcuts
import ani.dantotsu.util.BitmapUtil
import ani.dantotsu.widgets.WidgetKind
import ani.dantotsu.widgets.WidgetStyle
import ani.dantotsu.widgets.WidgetStyle.Role
import ani.dantotsu.widgets.drawAsync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** What was watched and read last, as a stack of cards. The manifest offers it from Android 12 on. */
class StackWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        drawAsync { appWidgetIds.forEach { appWidgetManager.updateAppWidget(it, views(context, it)) } }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?
    ) = onUpdate(context, appWidgetManager, intArrayOf(appWidgetId))

    companion object {
        @RequiresApi(Build.VERSION_CODES.S)
        internal suspend fun cards(context: Context, widgetId: Int, style: WidgetStyle) = coroutineScope {
            val cards = RemoteViews.RemoteCollectionItems.Builder().setHasStableIds(true).setViewTypeCount(1)
            val recent = ContinueWidget.recent(context)
            recent.map { async(Dispatchers.IO) { it.cover?.let(BitmapUtil::downloadImageAsBitmap) ?: style.plainArtwork } }
                .awaitAll()
                .forEachIndexed { i, cover ->
                    cards.addItem(recent[i].mediaId.toLong(), card(context, style, recent[i], WidgetStyle.card(context, widgetId, cover)))
                }
            cards.build()
        }

        @RequiresApi(Build.VERSION_CODES.S)
        private suspend fun views(context: Context, widgetId: Int): RemoteViews {
            val style = WidgetStyle.of(context, WidgetKind.STACK.prefs(context, widgetId), WidgetKind.STACK)
            val cards = cards(context, widgetId, style)
            val open = PendingIntent.getActivity(
                context, 4,
                Intent(context, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            val search = PendingIntent.getActivity(
                context, 5, AppShortcuts.intent(context, AppShortcuts.SEARCH),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return RemoteViews(context.packageName, R.layout.widget_stack).apply {
                style.background(context, this, widgetId)
                setTextViewText(R.id.emptyText, context.getString(R.string.widget_continue_empty_title))
                style.text(this, R.id.emptyText, Role.TITLE)
                setOnClickPendingIntent(R.id.stackEmpty, search)
                setRemoteAdapter(R.id.widgetStack, cards)
                setEmptyView(R.id.widgetStack, R.id.stackEmpty)
                setPendingIntentTemplate(R.id.widgetStack, open)
            }
        }

        internal fun card(context: Context, style: WidgetStyle, opened: ContinueWidget.Last, artwork: Bitmap) =
            RemoteViews(context.packageName, R.layout.item_stack_widget).apply {
                setImageViewBitmap(R.id.cardArtwork, artwork)
                setTextViewText(R.id.cardTitle, opened.title)
                setTextViewText(R.id.cardDetail, opened.detail.orEmpty())
                setViewVisibility(R.id.cardDetail, if (opened.detail.isNullOrEmpty()) View.GONE else View.VISIBLE)
                setImageViewBitmap(R.id.cardButtonShape, WidgetStyle.cookie)
                setImageViewResource(R.id.cardButtonIcon, opened.icon)
                style.tint(this, R.id.cardButtonShape, Role.ACCENT)
                style.tint(this, R.id.cardButtonIcon, Role.ON_ACCENT)
                setOnClickFillInIntent(R.id.widget_item, Intent().putExtras(opened.intent(context, resume = false)))
                setOnClickFillInIntent(R.id.cardButtonShape, Intent().putExtras(opened.intent(context)))
                setContentDescription(R.id.cardButtonShape, context.getString(opened.action))
            }
    }
}
