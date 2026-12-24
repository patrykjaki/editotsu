package ani.dantotsu.media

import org.junit.Assert.assertEquals
import org.junit.Test

class NothingFoundTest {
    @Test
    fun withoutExtensionsItLeadsToThem() {
        assertEquals(NothingFound.NO_EXTENSIONS, NothingFound.of(listOf("Local", "Downloaded"), downloads = false))
        assertEquals(NothingFound.NO_EXTENSIONS, NothingFound.of(emptyList(), downloads = false))
    }

    @Test
    fun withSourcesAnotherOneIsOffered() {
        assertEquals(NothingFound.TRY_ANOTHER, NothingFound.of(listOf("Source", "Local", "Downloaded"), downloads = false))
    }

    @Test
    fun downloadsAskForNoSource() {
        assertEquals(NothingFound.NO_DOWNLOADS, NothingFound.of(listOf("Source", "Local", "Downloaded"), downloads = true))
    }
}
