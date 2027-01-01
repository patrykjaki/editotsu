package ani.dantotsu.media.anime

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContinueEpisodeTest {
    private fun episodes(vararg numbers: String) = numbers.associateWith { Episode(it) }
    private fun next(episodes: Map<String, Episode>, progress: Int?, last: String? = null, shares: Map<String, Float> = emptyMap()) =
        ContinueEpisode.find(episodes, progress, last, 0.8f, shares::get)

    @Test
    fun goesOnAfterTheListsProgress() = assertEquals("4", next(episodes("1", "2", "3", "4", "5"), 3))

    @Test
    fun theOneOpenedLastCountsWhenItIsFurther() = assertEquals("5", next(episodes("1", "2", "3", "4", "5"), 2, last = "5"))

    @Test
    fun startsAtTheFirst() = assertEquals("1", next(episodes("1", "2"), null))

    @Test
    fun aWatchedOneMakesPlaceForTheNext() {
        assertEquals("3", next(episodes("1", "2", "3"), 1, shares = mapOf("2" to 0.9f)))
        assertEquals("2", next(episodes("1", "2", "3"), 1, shares = mapOf("2" to 0.5f)))
    }

    @Test
    fun nothingIsLeftAfterTheNewest() {
        assertNull(next(episodes("1", "2", "3"), 3))
        assertNull(next(episodes("1", "2"), 1, shares = mapOf("2" to 0.95f)))
        assertNull(next(emptyMap(), null))
    }

    @Test
    fun sourcesThatCountOnFromAnEarlierSeasonGoByPlace() = assertEquals("15", next(episodes("13", "14", "15"), 2))
}
