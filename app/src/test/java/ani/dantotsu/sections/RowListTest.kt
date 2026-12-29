package ani.dantotsu.sections

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RowListTest {

    @Test
    fun `hidden rows stay out of the way when one is moved`() {
        val rows = RowList(listOf("a", "x", "b", "c"), listOf("x"), keepsPlace = true)
        assertTrue(rows.move(0, 2))
        assertEquals(listOf("b", "c", "a"), rows.shown)
        assertEquals(listOf("b", "x", "c", "a"), rows.order)
        assertTrue(rows.move(2, 0))
        assertEquals(listOf("a", "x", "b", "c"), rows.order)
        assertFalse(rows.move(0, 3))
        assertFalse(rows.move(-1, 0))
        assertFalse(rows.move(1, 1))
    }

    @Test
    fun `a section comes back to its place`() {
        val rows = RowList(listOf("a", "b", "c"), emptyList(), keepsPlace = true)
        rows.set("b", false)
        assertEquals(listOf("a", "c") to listOf("b"), rows.shown to rows.hidden)
        rows.set("b", true)
        assertEquals(listOf("a", "b", "c"), rows.shown)
    }

    /** How the rows of Home always worked. */
    @Test
    fun `a row of Home goes to the end when it is switched on, and first of the hidden when off`() {
        val rows = RowList(listOf(0, 1, 2, 3), listOf(1), keepsPlace = false)
        assertEquals(listOf(0, 2, 3, 1), rows.order)
        rows.set(0, false)
        assertEquals(listOf(2, 3, 0, 1), rows.order)
        rows.set(1, true)
        assertEquals(listOf(2, 3, 1), rows.shown)
        assertEquals(listOf(2, 3, 1, 0), rows.order)
        rows.set(1, true)
        rows.set(9, true)
        assertEquals(listOf(2, 3, 1, 0), rows.order)
    }

    private val default = listOf("a", "b", "c", "d")

    @Test
    fun `an order is always whole`() {
        assertEquals(default, SectionOrder.complete(emptyList(), default))
        assertEquals(listOf("d", "a", "b", "c"), SectionOrder.complete(listOf("d", "?", "a", "d"), default))
        assertEquals(listOf("a", "b", "d", "c"), SectionOrder.complete(listOf("b", "d", "c"), default))
        assertEquals(listOf("c", "d", "b", "a"), SectionOrder.complete(listOf("c", "b", "a"), default))
    }

    @Test
    fun `an order is saved and read back, nonsense is no order`() {
        assertEquals(default, SectionOrder.read(SectionOrder.write(default)))
        assertEquals(listOf("a"), SectionOrder.read("""{"v":2,"order":["a",{"b":1}],"more":1}"""))
        listOf("", "x", "[]", "{}", """{"order":"a"}""").forEach { assertEquals(it, emptyList<String>(), SectionOrder.read(it)) }
    }

    @Test
    fun `views of one section stay together in their order`() {
        val views = listOf("b1", "b2", "a1", "a2", "c1")
        assertEquals(listOf("c1", "a1", "a2", "b1", "b2"), SectionOrder.sorted(views, listOf("c", "a", "b")) { it.take(1) })
        assertEquals(views, SectionOrder.sorted(views, listOf("b", "a", "c")) { it.take(1) })
    }
}
