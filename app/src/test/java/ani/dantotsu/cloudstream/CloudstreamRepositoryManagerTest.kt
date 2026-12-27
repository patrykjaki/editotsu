package ani.dantotsu.cloudstream

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CloudstreamRepositoryManagerTest {

    @Test
    fun resolveUrl_keepsGithubHostAndRewritesBlob() {
        assertEquals(
            "https://github.com/owner/repo/raw/main/repo.json",
            CloudstreamRepositoryManager.resolveUrl("github.com/owner/repo/raw/main/repo.json"),
        )
        assertEquals(
            "https://raw.githubusercontent.com/owner/repo/main/repo.json",
            CloudstreamRepositoryManager.resolveUrl("https://github.com/owner/repo/blob/main/repo.json"),
        )
    }

    @Test
    fun resolveUrl_handlesMixedCaseSchemeAndUserRepo() {
        assertEquals(
            "https://example.com/repo.json",
            CloudstreamRepositoryManager.resolveUrl("CloudstreamRepo://https://example.com/repo.json/"),
        )
        assertEquals(
            "https://raw.githubusercontent.com/owner/repo/builds/repo.json",
            CloudstreamRepositoryManager.resolveUrl("owner/repo"),
        )
    }

    @Test
    fun resolveUrl_rejectsRemovedShortcodesAndBlank() {
        assertNull(CloudstreamRepositoryManager.resolveUrl(""))
        assertNull(CloudstreamRepositoryManager.resolveUrl("   "))
        assertNull(CloudstreamRepositoryManager.resolveUrl("megarepo"))
        assertNull(CloudstreamRepositoryManager.resolveUrl("official"))
    }

    /** Cloudstream's own repository keeps its list on the default branch. */
    @Test
    fun candidates_lookOnTheDefaultBranchToo() {
        assertEquals(
            listOf("builds", "HEAD").map { "https://raw.githubusercontent.com/owner/repo/$it/repo.json" },
            CloudstreamRepositoryManager.candidates("owner/repo"),
        )
        assertEquals(listOf("https://example.com/repo.json"), CloudstreamRepositoryManager.candidates("https://example.com/repo.json"))
        assertEquals(emptyList<String>(), CloudstreamRepositoryManager.candidates("official"))
    }

    /** One folder for two repositories: removing one took the other's plugins along. */
    @Test
    fun sanitize_keepsLongAddressesApart() {
        val long = "https://raw.githubusercontent.com/owner/" + "a".repeat(80)
        val names = listOf(CloudstreamRepositoryManager.sanitize("$long/one"), CloudstreamRepositoryManager.sanitize("$long/two"))
        assertEquals(2, names.toSet().size)
        assertEquals(listOf(80, 80), names.map { it.length })
    }
}
