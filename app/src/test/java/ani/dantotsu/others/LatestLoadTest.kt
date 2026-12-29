package ani.dantotsu.others

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class LatestLoadTest {
    @Test
    fun `a slow older load never replaces the newer one`() = runBlocking {
        val latest = LatestLoad()
        val shown = mutableListOf<String>()
        val slow = CompletableDeferred<String>()
        val first = launch { latest.run({ slow.await() }) { shown += it } }
        yield()
        val skipped = launch { latest.run({ "my list" }) { shown += it } }
        yield()
        val last = launch { latest.run({ "dubbed" }) { shown += it } }
        yield()
        slow.complete("all")
        listOf(first, skipped, last).forEach { it.join() }
        assertEquals(listOf("dubbed"), shown)
    }

    @Test
    fun `loads after each other are all shown`() = runBlocking {
        val latest = LatestLoad()
        val shown = mutableListOf<Int>()
        repeat(3) { n -> latest.run({ n }) { shown += it } }
        assertEquals(listOf(0, 1, 2), shown)
    }
}
