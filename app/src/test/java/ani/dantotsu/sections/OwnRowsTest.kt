package ani.dantotsu.sections

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnRowsTest {
    private val list = OwnRow(100, "Cozy", anime = true, place = 2, list = "Cozy shows")
    private val search = OwnRow(
        101, "Old mecha", anime = true, place = 0,
        search = RowSearch(
            text = "a \"b\"", sort = "SCORE_DESC", genres = listOf("Mecha"), excludedGenres = listOf("Not Ecchi"),
            tags = listOf("Space"), excludedTags = listOf("Not Idol"), format = "TV", status = "FINISHED", source = "ORIGINAL",
            country = "JP", season = "FALL", year = 1995, onList = false, adult = true,
        ),
    )

    @Test
    fun `rows are saved and read back`() {
        assertEquals(listOf(list, search), OwnRows.read(OwnRows.write(listOf(list, search))))
        assertEquals(emptyList<OwnRow>(), OwnRows.read(OwnRows.write(emptyList())))
    }

    @Test
    fun `a row that can't be read doesn't take the others with it`() {
        val good = """{"id":100,"name":"A","anime":true,"list":"L","new":{"x":1}}"""
        val bad = listOf(
            "5", "{}", """{"id":101,"name":"B","anime":true}""", """{"id":101,"name":" ","anime":true,"list":"L"}""",
            """{"id":3,"name":"B","anime":true,"list":"L"}""", """{"id":101,"name":"B","anime":true,"list":"L","search":{}}""",
            """{"id":"x","name":"B","anime":true,"list":"L"}""", good,
        )
        assertEquals(listOf("A"), OwnRows.read("""{"v":9,"rows":[$good,${bad.joinToString(",")}]}""").map { it.name })
        listOf("", "x", "[]", "{}", """{"rows":1}""").forEach { assertEquals(it, emptyList<OwnRow>(), OwnRows.read(it)) }
    }

    @Test
    fun `there is a maximum, and a removed row's number is used again`() {
        var rows = emptyList<OwnRow>()
        repeat(OwnRows.MAX) { rows = OwnRows.add(rows, list.copy(name = "Row $it"))!! }
        assertEquals(rows.size, rows.map { it.id }.toSet().size)
        assertNull(OwnRows.add(rows, list))
        assertEquals(rows, OwnRows.read(OwnRows.write(rows)))
        val fewer = rows.filterNot { it.id == 102 }
        assertEquals(102, OwnRows.add(fewer, list)!!.last().id)
        assertEquals(OwnRows.MAX_NAME, OwnRows.add(emptyList(), list.copy(name = "x".repeat(99)))!!.single().name.length)
    }

    @Test
    fun `own rows stand between the ones of the app`() {
        val builtIn = listOf(3, 0, 1)
        assertEquals(builtIn, OwnRows.arrange(builtIn, emptyList()))
        val order = OwnRows.arrange(builtIn, listOf(list, search))
        assertEquals(listOf(101, 3, 0, 100, 1), order)
        assertEquals(builtIn to listOf(search, list), OwnRows.split(order, listOf(list, search)))
        assertEquals(listOf(3, 0, 1, 100), OwnRows.arrange(builtIn, OwnRows.add(emptyList(), list)!!))
    }

    @Test
    fun `saving an older order doesn't lose a row`() {
        assertEquals(listOf(1, 0) to listOf(list.copy(place = 1), search), OwnRows.split(listOf(1, 100, 0), listOf(list, search)))
    }

    @Test
    fun `every order survives being saved`() {
        fun permutations(of: List<Int>): List<List<Int>> =
            if (of.isEmpty()) listOf(of) else of.flatMap { first -> permutations(of - first).map { listOf(first) + it } }
        permutations(listOf(0, 1, 2, 100, 101)).forEach { order ->
            val (builtIn, own) = OwnRows.split(order, listOf(list, search))
            assertEquals(order, OwnRows.arrange(builtIn, OwnRows.read(OwnRows.write(own))))
        }
    }

    @Test
    fun `pulling again and again asks once`() {
        assertTrue(OwnRows.reloadOnPull(null, 0))
        assertFalse(OwnRows.reloadOnPull(1_000, 2_000))
        assertTrue(OwnRows.reloadOnPull(1_000, 1_000 + 5 * 60_000))
        assertTrue("the clock was set back", OwnRows.reloadOnPull(5_000, 1_000))
    }

    @Test
    fun `without a connection the row keeps what it shows`() {
        val items = OwnRowState.Items(listOf(1))
        assertEquals(items, OwnRowState.next(items, null))
        assertEquals(OwnRowState.Failed, OwnRowState.next<Int>(OwnRowState.Loading, null))
        assertEquals(OwnRowState.Failed, OwnRowState.next<Int>(null, null))
        assertEquals(OwnRowState.Empty, OwnRowState.next(items, emptyList()))
        assertEquals(items, OwnRowState.next(OwnRowState.Failed, listOf(1)))
    }
}
