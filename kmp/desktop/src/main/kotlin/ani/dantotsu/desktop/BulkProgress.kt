package ani.dantotsu.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ani.dantotsu.media.Media
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class Advance(val media: Media, val before: Mine)

/** Wait out the entire undo interval before the first write. Never compensate with a second remote mutation. */
internal class BulkProgress(
    private val scope: CoroutineScope,
    private val waitMs: Long = 8000,
    private val commit: suspend (List<Advance>) -> Unit,
) {
    var pending by mutableStateOf<List<Advance>>(emptyList())
        private set
    var busy by mutableStateOf(false)
        private set
    private var work: Job? = null

    fun schedule(changes: List<Advance>) {
        if (busy || changes.isEmpty()) return
        val batch = changes.distinctBy { it.media.id }
        pending = batch
        busy = true
        work = scope.launch {
            delay(waitMs)
            if (pending !== batch) return@launch
            pending = emptyList()
            try { commit(batch) } finally { if (work === coroutineContext[Job]) busy = false }
        }
    }

    fun undo(): Boolean {
        if (pending.isEmpty()) return false
        cancel()
        return true
    }

    fun cancel() {
        work?.cancel()
        pending = emptyList()
        busy = false
    }
}
