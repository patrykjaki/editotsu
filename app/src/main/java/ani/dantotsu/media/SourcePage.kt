package ani.dantotsu.media

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.View
import android.widget.ImageView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.databinding.FragmentMediaSourceBinding
import ani.dantotsu.databinding.ItemMediaSourceBinding
import ani.dantotsu.dp
import ani.dantotsu.navBarHeight
import ani.dantotsu.notifications.subscription.SubscriptionHelper
import ani.dantotsu.openSettings
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.parsers.BaseParser
import ani.dantotsu.parsers.DynamicAnimeParser
import ani.dantotsu.parsers.DynamicMangaParser
import ani.dantotsu.requestNotificationPermission
import ani.dantotsu.setBaseline
import ani.dantotsu.settings.SourceSettings
import ani.dantotsu.settings.openSourceSettings
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.settings
import ani.dantotsu.snackString
import ani.dantotsu.toPx
import ani.dantotsu.util.StoragePermissions.Companion.accessAlertDialog
import ani.dantotsu.util.StoragePermissions.Companion.hasDirAccess
import eu.kanade.tachiyomi.data.notification.Notifications
import okhttp3.Headers
import kotlin.math.max
import kotlin.math.roundToInt

// What the Watch, Read and novel pages have in common.

/** What the download services tell the page that shows the downloads. */
object DownloadBroadcast {
    const val STARTED = "ani.dantotsu.ACTION_DOWNLOAD_STARTED"
    const val FINISHED = "ani.dantotsu.ACTION_DOWNLOAD_FINISHED"
    const val FAILED = "ani.dantotsu.ACTION_DOWNLOAD_FAILED"
    const val PROGRESS = "ani.dantotsu.ACTION_DOWNLOAD_PROGRESS"
    const val EXTRA_DOWNLOADED_BYTES = "extra_downloaded_bytes"
    const val EXTRA_ESTIMATED_TOTAL_BYTES = "extra_estimated_total_bytes"
}

/** A broadcast for the app itself: without the package newer Android versions deliver it to nobody. */
fun Context.sendToApp(intent: Intent) = sendBroadcast(intent.setPackage(packageName))

fun Fragment.registerDownloadReceiver(receiver: BroadcastReceiver) {
    val filter = IntentFilter().apply {
        addAction(DownloadBroadcast.STARTED)
        addAction(DownloadBroadcast.FINISHED)
        addAction(DownloadBroadcast.FAILED)
        addAction(DownloadBroadcast.PROGRESS)
    }
    ContextCompat.registerReceiver(requireContext(), receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
}

/** An even number of columns about 100dp wide, at least four; [span] says how many an item takes. */
fun FragmentMediaSourceBinding.setGrid(span: (position: Int, columns: Int) -> Int): GridLayoutManager {
    val wanted = (root.resources.displayMetrics.widthPixels.dp / 100f).roundToInt()
    val columns = max(4, wanted - (wanted % 2))
    return GridLayoutManager(root.context, columns).also { grid ->
        grid.spanSizeLookup = object : GridLayoutManager.SpanSizeLookup() {
            override fun getSpanSize(position: Int) = span(position, columns)
        }
        mediaSourceRecycler.layoutManager = grid
    }
}

/** The button that jumps back to the top, shown once the list is a few rows down. */
fun FragmentMediaSourceBinding.bindScrollTop(grid: GridLayoutManager) {
    ScrollTop.setOnClickListener {
        mediaSourceRecycler.scrollToPosition(10)
        mediaSourceRecycler.smoothScrollToPosition(0)
    }
    mediaSourceRecycler.addOnScrollListener(object : RecyclerView.OnScrollListener() {
        override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
            if (grid.findFirstVisibleItemPosition() > 2) {
                ScrollTop.translationY = -(navBarHeight + 12.toPx).toFloat()
                ScrollTop.visibility = View.VISIBLE
            } else {
                ScrollTop.visibility = View.GONE
            }
        }
    })
}

/** Lets the list end above the page's bottom bar. */
fun FragmentMediaSourceBinding.endAboveBottomBar(activity: Activity?) {
    // A recreated activity can finish before its views exist, with this page already restored.
    val details = (activity as? MediaDetailsActivity)?.takeIf { it.bindingReady }?.binding ?: return
    val anchor = details.mediaBottomBarContainer ?: details.commentMessageContainer ?: return
    mediaSourceRecycler.setBaseline(anchor, includeSystemNavBar = anchor != details.mediaBottomBarContainer)
    mediaSourceRecycler.clipToPadding = false
}

/** Runs [action] once there is a folder to download to, asking for one first if needed. */
fun Activity.withDownloadFolder(action: () -> Unit) {
    if (hasDirAccess(this)) return action()
    val page = this as MediaDetailsActivity
    page.accessAlertDialog(page.launcher) { success ->
        if (success) action() else snackString(getString(R.string.download_permission_required))
    }
}

/** Saves that [media] is followed on [source] or no longer is, and says so. [latest]: newest number listed now. */
fun Fragment.setSubscribed(media: Media, subscribed: Boolean, source: String, latest: Float) {
    SubscriptionHelper.saveSubscription(media, subscribed)
    if (subscribed) {
        SubscriptionHelper.saveSource(media.id, source)
        // Only what comes after the list shown now counts as new.
        SubscriptionHelper.saveLatest(media.id, maxOf(latest, media.userProgress?.toFloat() ?: 0f))
        activity?.let {
            if (!requestNotificationPermission(it)) {
                snackString(getString(R.string.notifications_off_for_app))
                return
            }
        }
    }
    snackString(
        if (subscribed) getString(R.string.subscribed_notification, source)
        else getString(R.string.unsubscribed_notification)
    )
}

/** Settings of an extension's sources, opened over the media page; [onClosed] loads the list again. */
fun Fragment.openExtensionSettings(name: String, sources: List<SourceSettings>, onClosed: () -> Unit) {
    if (sources.isEmpty()) {
        Toast.makeText(requireContext(), getString(R.string.extensions_not_configurable), Toast.LENGTH_SHORT).show()
        return
    }
    openSourceSettings(
        sources,
        prompt = getString(R.string.extensions_select_source),
        title = name,
        onShown = { if (isAdded) (activity as? MediaDetailsActivity)?.setSourcePrefsVisible(it) },
        onClosed = onClosed,
    )
}

/** Shows what the source says ("Found: ...") now and whenever it changes, for as long as there is a page, and its gear. */
internal fun BaseParser.showIn(page: () -> ItemMediaSourceBinding?) {
    page()?.let {
        it.sourceCard.mediaSourceTitle.text = showUserText
        it.sourceCard.mediaSourceSettings.isVisible = hasSettings && it.sourceCard.mediaSourceNameContainer.isVisible
    }
    showUserTextListener = { text -> page()?.root?.post { page()?.sourceCard?.mediaSourceTitle?.text = text } }
}

/** Without any, the page has no gear that would open nothing. */
private val BaseParser.hasSettings: Boolean
    get() = when (this) {
        is DynamicAnimeParser -> extension.settings().isNotEmpty()
        is DynamicMangaParser -> extension.settings().isNotEmpty()
        else -> false
    }

/** The language and the season/scanlator field open as sheets. */
internal fun ItemMediaSourceBinding.attachSourceSheets() {
    SourcePicker.attachSheet(mediaSourceLanguageContainer, mediaSourceLanguage, { mediaSourceLanguageLabel.text })
    SourcePicker.attachSheet(mediaSourceScanlatorContainer, mediaSourceScanlator, { mediaSourceScanlatorLabel.text })
}

/** @param sources language code and name of each source in the extension */
internal fun ItemMediaSourceBinding.bindLanguages(sources: List<Pair<String, String>>, selected: Int) =
    SourcePicker.bindLanguageDropdown(
        context = root.context,
        languages = sources.map { LanguageMapper.getLanguageName(it.first) },
        names = sources.map { it.second },
        selectedIndex = selected,
        field = mediaSourceLanguage,
        labelView = mediaSourceLanguageLabel,
        iconView = mediaSourceLanguageIcon,
        container = mediaSourceLanguageContainer,
    )

/** The bell: a tap subscribes or unsubscribes, a long press opens the notification channel. */
internal fun Fragment.subscribeBell(
    button: ImageView,
    subscribed: Boolean,
    onChange: suspend (Boolean) -> Unit,
): MediaDetailsActivity.PopImageButton {
    button.setOnLongClickListener { openSettings(requireContext(), Notifications.CHANNEL_SUBSCRIPTION_CHECK) }
    return MediaDetailsActivity.PopImageButton(
        lifecycleScope,
        button,
        R.drawable.ic_round_notifications_active_24,
        R.drawable.ic_round_notifications_none_24,
        R.color.bg_opp,
        R.color.violet_400,
        subscribed,
        true,
        onChange,
    ).also { it.enabled(false) }
}

/** Shows on the bell whether [source] is subscribed to now; it may have changed elsewhere. */
internal fun MediaDetailsActivity.PopImageButton?.refreshed(mediaId: Int, source: String?, shown: Boolean): Boolean {
    val now = SubscriptionHelper.isSubscribedOn(mediaId, source)
    if (now != shown) this?.setState(now)
    return now
}

/** Address and request headers of a source's website; a source may fail to build its headers. */
internal fun webViewTarget(baseUrl: String, headers: () -> Headers): Pair<String, Map<String, String>> =
    baseUrl to (runCatching { headers().toMultimap().mapValues { it.value.getOrNull(0) ?: "" } }.getOrNull() ?: emptyMap())

/** Forgets how far each episode or chapter of [mediaId] was played or read. */
internal fun clearStoredProgress(mediaId: Int) {
    val prefix = "${mediaId}_"
    val stored = Regex("^${prefix}\\d+(\\.\\d+)?(_max)?$")
    PrefManager.getAllCustomValsForMedia(prefix).keys.filter(stored::matches).forEach(PrefManager::removeCustomVal)
}
