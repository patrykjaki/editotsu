package ani.dantotsu.media

import org.junit.Assert.assertEquals
import org.junit.Test

class WatchOrderNamesTest {
    private fun short(vararg names: String) = watchOrderShortNames(names.toList())

    @Test
    fun `the shared beginning goes, the first name stays whole`() = assertEquals(
        listOf("Shingeki no Kyojin", "OVA", "Gaiden: Kuinaki Sentaku", "Season 2", "The Final Season"),
        short("Shingeki no Kyojin", "Shingeki no Kyojin OVA", "Shingeki no Kyojin Gaiden: Kuinaki Sentaku", "Shingeki no Kyojin Season 2", "Shingeki no Kyojin: The Final Season"),
    )

    @Test
    fun `a name of which hardly anything would be left stays whole`() =
        assertEquals(listOf("K-ON!", "K-ON!!", "Live House!", "Movie"), short("K-ON!", "K-ON!!", "K-ON!: Live House!", "K-ON! Movie"))

    @Test
    fun `a number alone is too little`() =
        assertEquals(listOf("Overlord", "Overlord II", "Overlord III", "Overlord 2021", "Ple Ple Pleiades"), short("Overlord", "Overlord II", "Overlord III", "Overlord 2021", "Overlord: Ple Ple Pleiades"))

    @Test
    fun `the beginning of a longer word is not the series`() = assertEquals(listOf("Fate", "Fateful Days"), short("Fate", "Fateful Days"))

    @Test
    fun `names that have little in common stay`() {
        val names = arrayOf("Bakemonogatari", "Nisemonogatari", "Bakemonogatari Recap", "Kizumonogatari", "Owarimonogatari")
        assertEquals(names.toList(), short(*names))
    }

    @Test
    fun `nothing and one name`() {
        assertEquals(emptyList<String>(), short())
        assertEquals(listOf("K-ON!"), short("K-ON!"))
    }
}
