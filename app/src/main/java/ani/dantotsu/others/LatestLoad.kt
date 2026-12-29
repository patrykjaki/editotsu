package ani.dantotsu.others

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicInteger

/** Loads one at a time, and gives on only what was asked for last: a slow older answer never replaces a newer one. */
class LatestLoad {
    private val asked = AtomicInteger()
    private val turn = Mutex()

    suspend fun <T> run(load: suspend () -> T, show: (T) -> Unit) {
        val mine = asked.incrementAndGet()
        turn.withLock {
            if (mine != asked.get()) return
            val loaded = load()
            if (mine == asked.get()) show(loaded)
        }
    }
}
