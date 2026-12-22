package ani.dantotsu.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class CloudstreamPluginTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val installed = CloudstreamInstalledPlugin(
        internalName = "Site", name = "SiteProvider", version = 2, repositoryUrl = "repo", filePath = "x", fileHash = "a",
    )

    private fun offered(version: Int, hash: String? = "a", repository: String = "repo", name: String = "Site") =
        CloudstreamPluginEntry(
            CloudstreamPlugin("url", "SiteProvider", name, version = version, fileHash = hash), repository, "Repo",
        )

    @Test
    fun `only something newer from the same repository is an update`() {
        assertTrue(offered(3).updates(installed))
        assertTrue("another file, same number", offered(2, hash = "b").updates(installed))
        assertFalse(offered(2).updates(installed))
        assertFalse(offered(2, hash = null).updates(installed))
        assertFalse("older", offered(1, hash = "b").updates(installed))
        assertFalse(offered(3, repository = "other").updates(installed))
        assertFalse(offered(3, name = "Other").updates(installed))
    }

    @Test
    fun `rows drop the Provider ending and fill in the icon size`() {
        assertEquals("InternetArchive", CloudstreamRow.name("InternetArchiveProvider"))
        assertEquals("Provider", CloudstreamRow.name("Provider"))
        assertEquals("https://icons.example/?s=128", CloudstreamRow.iconUrl("https://icons.example/?s=%size%"))
        assertNull(CloudstreamRow.iconUrl(" "))
    }

    @Test
    fun `an update that does not load leaves the working plugin in place`() {
        val file = folder.newFile("Site.cs3").apply { writeText("old"); setReadOnly() }
        val fresh = folder.newFile("Site.cs3.new").apply { writeText("broken") }
        assertFalse(PluginFile.replace(file, fresh) { false })
        assertEquals("old", file.readText())
        assertEquals(listOf("Site.cs3"), folder.root.list()!!.toList())
    }

    @Test
    fun `an update that loads takes over`() {
        val file = folder.newFile("Site.cs3").apply { writeText("old"); setReadOnly() }
        val fresh = folder.newFile("Site.cs3.new").apply { writeText("new") }
        assertTrue(PluginFile.replace(file, fresh) { file.readText() == "new" && !file.canWrite() })
        assertEquals("new", file.readText())
        assertEquals(listOf("Site.cs3"), folder.root.list()!!.toList())
    }

    @Test
    fun `a first install that does not load leaves nothing behind`() {
        val file = File(folder.root, "Site.cs3")
        assertFalse(PluginFile.replace(file, folder.newFile("Site.cs3.new")) { false })
        assertEquals(emptyList<String>(), folder.root.list()!!.toList())
    }

    @Test
    fun `a plugin made for the Cloudstream app is told apart from a failed install`() {
        assertTrue(CloudstreamRow.needsCloudstreamApp(IOException("did not load", NoClassDefFoundError("app class"))))
        assertFalse(CloudstreamRow.needsCloudstreamApp(IOException("did not load", IllegalStateException())))
        assertFalse(CloudstreamRow.needsCloudstreamApp(IOException("no connection")))
    }
}
