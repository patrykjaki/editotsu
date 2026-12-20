package ani.dantotsu.download

import ani.dantotsu.media.MediaType
import com.google.gson.Gson
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HasStoredDownloadsTest {

    @Test
    fun hasStoredDownloads_falseForEmptyStates() {
        assertFalse(hasStoredDownloads(null))
        assertFalse(hasStoredDownloads(""))
        assertFalse(hasStoredDownloads("   "))
        assertFalse(hasStoredDownloads("[]"))
        assertFalse(hasStoredDownloads("null"))
    }

    @Test
    fun hasStoredDownloads_trueWhenEntryPresent() {
        val json = Gson().toJson(listOf(DownloadedType("Show", "Ep 1", MediaType.ANIME)))
        assertTrue(hasStoredDownloads(json))
    }
}
