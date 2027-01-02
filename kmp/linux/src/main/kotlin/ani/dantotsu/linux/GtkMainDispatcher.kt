package ani.dantotsu.linux

import java.awt.AWTEvent
import java.awt.ActiveEvent
import java.awt.EventQueue
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.MainCoroutineDispatcher
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.internal.MainDispatcherFactory

/** Where [kotlinx.coroutines.Dispatchers.Main] runs. Swapped in tests that have no GTK loop. */
var mainLoop: CoroutineDispatcher = GtkLoop

/** Runs `Dispatchers.Main` on GTK's thread instead of Swing's, which isn't started here. */
object GtkMainDispatcher : MainCoroutineDispatcher() {
    override val immediate: MainCoroutineDispatcher get() = this
    override fun dispatch(context: CoroutineContext, block: Runnable) = mainLoop.dispatch(context, block)
    override fun toString(): String = "GtkMainDispatcher"
}

/**
 * Runs on GTK's thread what is meant for the one of Java's own windows. Compose tidies its list of places there shortly after a page
 * has changed. If the page is laid out at the same time, a place can get lost, and the page then stops.
 */
object GtkEventQueue : EventQueue() {
    override fun postEvent(event: AWTEvent) {
        if (event is ActiveEvent) mainLoop.dispatch(EmptyCoroutineContext) { event.dispatch() } else super.postEvent(event)
    }
}

@OptIn(InternalCoroutinesApi::class)
class GtkMainDispatcherFactory : MainDispatcherFactory {
    // Higher than kotlinx-coroutines-swing (0).
    override val loadPriority: Int get() = 1
    override fun createDispatcher(allFactories: List<MainDispatcherFactory>): MainCoroutineDispatcher = GtkMainDispatcher
    override fun hintOnError(): String = "GTK main loop"
}
