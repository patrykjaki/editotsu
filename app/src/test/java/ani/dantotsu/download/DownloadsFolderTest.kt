package ani.dantotsu.download

import org.junit.Assert.assertEquals
import org.junit.Test

class DownloadsFolderTest {
    private fun pick(vararg withDownloads: String) = pickDownloadsFolder { it in withDownloads }

    @Test
    fun `new installs get the new folder`() = assertEquals("Editotsu", pick())

    @Test
    fun `existing downloads stay where they are`() = assertEquals("Dantotsu", pick("Dantotsu"))

    @Test
    fun `the original app starting to download later changes nothing`() =
        assertEquals("Editotsu", pick("Editotsu", "Dantotsu"))
}
