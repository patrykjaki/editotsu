package ani.dantotsu.media

import androidx.fragment.app.FragmentActivity
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.FileUrl
import ani.dantotsu.toGlideUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Home fills its rows up to five times during one start: covers already shown must not blink. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = android.app.Application::class)
class CoverRowUpdateTest {

    private val events = mutableListOf<String>()

    private fun list(vararg ids: Int) = ArrayList(ids.map { emptyMedia().copy(id = it) })

    private fun adapter(items: ArrayList<Media>) =
        MediaAdaptor(0, items, Robolectric.buildActivity(FragmentActivity::class.java).get()).apply {
            registerAdapterDataObserver(object : RecyclerView.AdapterDataObserver() {
                override fun onChanged() { events += "all" }
                override fun onItemRangeChanged(start: Int, count: Int, payload: Any?) {
                    events += "changed $start+$count ${if (payload == null) "with animation" else "in place"}"
                }
                override fun onItemRangeInserted(start: Int, count: Int) { events += "inserted $start+$count" }
                override fun onItemRangeRemoved(start: Int, count: Int) { events += "removed $start+$count" }
                override fun onItemRangeMoved(from: Int, to: Int, count: Int) { events += "moved $from>$to" }
            })
        }

    @Test
    fun `the same shows again are filled in their own places`() {
        adapter(list(1, 2, 3)).show(list(1, 2, 3))
        assertEquals(listOf("changed 0+3 in place"), events)
    }

    @Test
    fun `a new show does not redraw the others`() {
        val adapter = adapter(list(1, 2))
        adapter.show(list(9, 1, 2))
        assertEquals(setOf("changed 0+2 in place", "inserted 0+1"), events.toSet())
        assertEquals(3, adapter.itemCount)
    }

    @Test
    fun `a list that grew by itself is read again as a whole`() {
        val items = list(1, 2)
        val adapter = adapter(items)
        items += list(3)
        adapter.show(items)
        items += list(4)
        adapter.show(list(1))
        assertEquals(listOf("all", "all"), events)
        assertEquals(1, adapter.itemCount)
    }

    @Test
    fun `glide knows a picture again`() {
        val cover = "https://example.org/a.jpg"
        assertEquals(FileUrl(cover).toGlideUrl(), FileUrl(cover).toGlideUrl())
        assertEquals(
            FileUrl(cover, mapOf("Referer" to "a")).toGlideUrl(),
            FileUrl(cover, mapOf("Referer" to "a")).toGlideUrl(),
        )
        assertNotEquals(
            FileUrl(cover, mapOf("Referer" to "a")).toGlideUrl(),
            FileUrl(cover, mapOf("Referer" to "b")).toGlideUrl(),
        )
    }
}
