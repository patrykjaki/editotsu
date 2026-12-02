package ani.dantotsu.settings

import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.app.NotificationManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.view.View
import android.view.animation.LinearInterpolator
import androidx.appcompat.graphics.drawable.DrawableWrapperCompat
import androidx.core.app.NotificationCompat
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.others.animatorsEnabled
import ani.dantotsu.others.labelWithCount
import ani.dantotsu.parsers.novel.NovelExtension
import ani.dantotsu.snackString
import ani.dantotsu.util.Logger
import com.google.android.material.button.MaterialButton
import eu.kanade.tachiyomi.data.notification.Notifications
import eu.kanade.tachiyomi.extension.InstallStep
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import rx.Observable
import rx.Subscription
import rx.android.schedulers.AndroidSchedulers
import java.util.concurrent.ConcurrentHashMap

/**
 * "Update all" on the installed-extension lists (as in Aniyomi/Mihon), and the
 * single-row update, which is a batch of one.
 *
 * Each extension gets its own notification (id from its package) with its name.
 * When the whole batch has ended, one snackbar sums it up. Updates run to the end
 * on the application context: unsubscribing cancels an install, so they are not
 * tied to the screen; each subscription is dropped when its update ends.
 */
object ExtensionUpdateAll {
    fun <T> pending(items: List<T>, hasUpdate: (T) -> Boolean): List<T> = items.filter(hasUpdate)

    fun novelHasUpdate(ext: NovelExtension): Boolean = when (ext) {
        is NovelExtension.Installed -> ext.hasUpdate
        is NovelExtension.JsPlugin -> ext.hasUpdate
        else -> false
    }

    /** One extension to update: its package, shown name, and the install stream. */
    class Item(val pkg: String, val name: String, val update: () -> Observable<InstallStep>)

    /** Result of one update: null [error] means updated. */
    data class Outcome(val name: String, val error: String?)

    /** What the summary snackbar says, without Android resources (tested on the JVM). */
    sealed class Summary {
        data class OneUpdated(val name: String) : Summary()
        data class OneFailed(val name: String, val reason: String?) : Summary()
        data class AllUpdated(val count: Int) : Summary()
        data class SomeFailed(val updated: Int, val failedNames: List<String>) : Summary()
    }

    fun summarize(outcomes: List<Outcome>): Summary? {
        if (outcomes.isEmpty()) return null
        if (outcomes.size == 1) {
            val o = outcomes[0]
            return if (o.error == null) Summary.OneUpdated(o.name) else Summary.OneFailed(o.name, o.error)
        }
        val failed = outcomes.filter { it.error != null }.map { it.name }
        return if (failed.isEmpty()) Summary.AllUpdated(outcomes.size)
        else Summary.SomeFailed(outcomes.size - failed.size, failed)
    }

    /** Why an update whose install stream has ended did not install; null when it did. */
    enum class Failure { NOT_LISTED, CANCELLED, FAILED }

    /**
     * The stream ends after its last step whatever that step is, so ending says nothing:
     * only [InstallStep.Installed] is an update. No step at all means no repository lists
     * the extension any more; Idle is a dismissed install prompt.
     */
    fun failureOf(last: InstallStep?): Failure? = when (last) {
        InstallStep.Installed -> null
        null -> Failure.NOT_LISTED
        InstallStep.Idle -> Failure.CANCELLED
        else -> Failure.FAILED
    }

    private fun failureText(context: Context, failure: Failure): String = context.getString(
        when (failure) {
            Failure.NOT_LISTED -> R.string.extension_update_not_listed
            Failure.CANCELLED -> R.string.extension_update_cancelled
            Failure.FAILED -> R.string.extension_update_install_failed
        }
    )

    fun notificationId(pkg: String): Int = "extension-update:$pkg".hashCode()

    // ic_round_sync_24 arrowheads point counter-clockwise.
    internal const val SYNC_SPIN_DEGREES = -360f
    private const val SYNC_SPIN_DURATION_MS = 900L

    private val running = ConcurrentHashMap<String, Subscription>()
    private val refreshing = ConcurrentHashMap.newKeySet<String>()
    private val _activePackages = MutableStateFlow<Set<String>>(emptySet())

    /** Packages currently refreshing repo metadata or downloading/installing an update. */
    val activePackages: StateFlow<Set<String>> = _activePackages.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private fun publishActive() {
        _activePackages.value = running.keys.toSet() + refreshing.toSet()
    }

    internal fun isBatchActive(pendingPkgs: Collection<String>, active: Set<String>): Boolean =
        pendingPkgs.isNotEmpty() && pendingPkgs.all { it in active }

    internal fun changedPackages(previous: Set<String>, current: Set<String>): Set<String> =
        (previous - current) + (current - previous)

    /**
     * Starts every update not already running. [onFinished] runs on the main thread
     * once all of them ended, with true when at least one failed.
     */
    fun run(
        context: Context,
        items: List<Item>,
        refresh: (suspend () -> Unit)? = null,
        onFinished: (anyFailed: Boolean) -> Unit = {},
    ) {
        val toQueue = items.filter { !running.containsKey(it.pkg) && !refreshing.contains(it.pkg) }
        if (toQueue.isEmpty()) {
            onFinished(false)
            return
        }
        if (refresh == null) return start(context, toQueue, onFinished)
        // The repository list in memory can be hours old, and a repository replaces its apk
        // files on every release: an update started from it downloads a file that is gone.
        // So the list is fetched again first, as opening the Available tab does.
        toQueue.forEach { refreshing.add(it.pkg) }
        publishActive()
        scope.launch {
            runCatching { refresh() }.onFailure { Logger.log(it) }
            start(context, toQueue, onFinished)
        }
    }

    /**
     * Refreshes the repository index before starting a single-row update so the row's
     * icon spins immediately on tap and stays in [activePackages] across the refresh.
     */
    fun runOne(
        context: Context,
        pkg: String,
        refresh: suspend () -> Unit,
        resolve: () -> Item?,
        onNoUpdate: () -> Unit,
    ) {
        if (running.containsKey(pkg) || !refreshing.add(pkg)) return
        publishActive()
        val app = context.applicationContext
        scope.launch {
            runCatching { refresh() }.onFailure { Logger.log(it) }
            val item = runCatching { resolve() }.onFailure { Logger.log(it) }.getOrNull()
            if (item != null) {
                start(app, listOf(item)) {}
                if (item.pkg != pkg) {
                    refreshing.remove(pkg)
                    publishActive()
                }
            } else {
                refreshing.remove(pkg)
                publishActive()
                onNoUpdate()
            }
        }
    }

    private fun start(context: Context, items: List<Item>, onFinished: (anyFailed: Boolean) -> Unit) {
        val app = context.applicationContext
        val toStart = items.filter { !running.containsKey(it.pkg) }
        if (toStart.isEmpty()) {
            items.forEach { refreshing.remove(it.pkg) }
            publishActive()
            onFinished(false)
            return
        }
        toStart.forEach { refreshing.add(it.pkg) }
        publishActive()
        val outcomes = ArrayList<Outcome>()
        val endedPkgs = HashSet<String>()
        fun ended(item: Item, reason: String?) {
            if (!endedPkgs.add(item.pkg)) return
            running.remove(item.pkg)
            refreshing.remove(item.pkg)
            publishActive()
            outcomes += Outcome(item.name, reason)
            if (reason == null) notifyDone(app, item) else notifyFailed(app, item, reason)
            if (outcomes.size == toStart.size) {
                summarize(outcomes)?.let { snackString(text(app, it)) }
                onFinished(outcomes.any { it.error != null })
            }
        }
        for (item in toStart) {
            var last: InstallStep? = null
            try {
                val subscription = item.update()
                    .observeOn(AndroidSchedulers.mainThread())
                    .subscribe(
                        { step ->
                            last = step
                            notifyProgress(app, item, step)
                        },
                        { error ->
                            Logger.log(error)
                            ended(item, error.message ?: app.getString(R.string.extension_update_unknown_error))
                        },
                        { ended(item, failureOf(last)?.let { failureText(app, it) }) },
                    )
                // a stream that ended synchronously already called ended()
                if (item.pkg !in endedPkgs) {
                    running[item.pkg] = subscription
                }
            } catch (error: Throwable) {
                Logger.log(error)
                ended(item, error.message ?: app.getString(R.string.extension_update_unknown_error))
            } finally {
                refreshing.remove(item.pkg)
            }
        }
        publishActive()
    }

    fun text(context: Context, summary: Summary): String = when (summary) {
        is Summary.OneUpdated -> context.getString(R.string.extension_update_done_title, summary.name)
        is Summary.OneFailed -> context.getString(
            R.string.extension_update_one_failed, summary.name,
            summary.reason ?: context.getString(R.string.extension_update_unknown_error),
        )
        is Summary.AllUpdated -> context.resources.getQuantityString(
            R.plurals.extension_update_summary_done, summary.count, summary.count,
        )
        is Summary.SomeFailed -> context.getString(
            R.string.extension_update_summary_failed, summary.updated, summary.failedNames.size,
            summary.failedNames.joinToString(", "),
        )
    }

    private fun manager(context: Context) =
        context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun stepText(context: Context, step: InstallStep): String? = when (step) {
        InstallStep.Pending -> context.getString(R.string.extension_update_step_pending)
        InstallStep.Downloading -> context.getString(R.string.extension_update_step_downloading)
        InstallStep.Installing -> context.getString(R.string.extension_update_step_installing)
        else -> null
    }

    private fun notifyProgress(context: Context, item: Item, step: InstallStep) {
        val text = stepText(context, step) ?: return
        val n = NotificationCompat.Builder(context, Notifications.CHANNEL_DOWNLOADER_PROGRESS)
            .setSmallIcon(R.drawable.ic_round_sync_24)
            .setContentTitle(context.getString(R.string.extension_update_progress_title, item.name))
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        manager(context).notify(notificationId(item.pkg), n)
    }

    private fun notifyFailed(context: Context, item: Item, reason: String) {
        val n = NotificationCompat.Builder(context, Notifications.CHANNEL_DOWNLOADER_ERROR)
            .setSmallIcon(R.drawable.ic_round_info_24)
            .setContentTitle(context.getString(R.string.extension_update_failed_title, item.name))
            .setContentText(reason)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        manager(context).notify(notificationId(item.pkg), n)
    }

    private fun notifyDone(context: Context, item: Item) {
        val n = NotificationCompat.Builder(context, Notifications.CHANNEL_DOWNLOADER_PROGRESS)
            .setSmallIcon(R.drawable.ic_circle_check)
            .setContentTitle(context.getString(R.string.extension_update_done_title, item.name))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        manager(context).notify(notificationId(item.pkg), n)
    }

    private class SpinningDrawable(wrapped: Drawable) : DrawableWrapperCompat(wrapped) {
        var degrees: Float = 0f
            set(value) {
                field = value
                invalidateSelf()
            }

        override fun draw(canvas: Canvas) {
            val b = bounds
            val save = canvas.save()
            canvas.rotate(degrees, b.exactCenterX(), b.exactCenterY())
            super.draw(canvas)
            canvas.restoreToCount(save)
        }
    }

    /** Spins an update/install sync icon continuously while active without resetting mid-spin. */
    fun setSpinning(view: View, spinning: Boolean) {
        if (!spinning) {
            stopSpinning(view)
            return
        }
        val existing = view.getTag(R.id.extension_update_spin_anim) as? ObjectAnimator
        if (existing != null && existing.isRunning) return
        existing?.cancel()
        if (!animatorsEnabled(view.context)) {
            view.setTag(R.id.extension_update_spin_anim, null)
            view.rotation = 0f
            return
        }
        val anim = ObjectAnimator.ofFloat(view, View.ROTATION, 0f, SYNC_SPIN_DEGREES).apply {
            duration = SYNC_SPIN_DURATION_MS
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            start()
        }
        view.setTag(R.id.extension_update_spin_anim, anim)
    }

    fun stopSpinning(view: View) {
        (view.getTag(R.id.extension_update_spin_anim) as? ObjectAnimator)?.cancel()
        view.setTag(R.id.extension_update_spin_anim, null)
        view.rotation = 0f
    }

    /** Spins a MaterialButton's leading sync icon while a batch update is active. */
    fun setButtonIconSpinning(button: MaterialButton, spinning: Boolean) {
        if (!spinning) {
            (button.getTag(R.id.extension_update_spin_anim) as? ValueAnimator)?.cancel()
            button.setTag(R.id.extension_update_spin_anim, null)
            (button.icon as? SpinningDrawable)?.degrees = 0f
            return
        }
        val existing = button.getTag(R.id.extension_update_spin_anim) as? ValueAnimator
        if (existing != null && existing.isRunning) return
        existing?.cancel()
        if (!animatorsEnabled(button.context)) {
            button.setTag(R.id.extension_update_spin_anim, null)
            (button.icon as? SpinningDrawable)?.degrees = 0f
            return
        }
        val icon = button.icon ?: return
        val wrapper = icon as? SpinningDrawable ?: SpinningDrawable(icon.mutate()).also { button.icon = it }
        val anim = ValueAnimator.ofFloat(0f, SYNC_SPIN_DEGREES).apply {
            duration = SYNC_SPIN_DURATION_MS
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { wrapper.degrees = it.animatedValue as Float }
            start()
        }
        button.setTag(R.id.extension_update_spin_anim, anim)
    }

    /**
     * Shows the button with the count when [pending] is non-empty; a tap updates each
     * one. Enabled and spinning states track [activePackages] so they survive rebinds.
     */
    fun <T> bind(button: MaterialButton, pending: List<T>, refresh: (suspend () -> Unit)? = null, toItem: (T) -> Item) {
        val visible = pending.isNotEmpty()
        button.isVisible = visible
        if (!visible) {
            setButtonIconSpinning(button, false)
            return
        }
        val items = pending.map(toItem)
        val batchActive = isBatchActive(items.map { it.pkg }, activePackages.value)
        button.text = button.context.labelWithCount(button.context.getString(R.string.extensions_update_all), pending.size)
        button.isEnabled = !batchActive
        setButtonIconSpinning(button, batchActive)
        button.setOnClickListener {
            run(button.context, items, refresh)
        }
    }
}
