package ani.dantotsu.settings

import ani.dantotsu.media.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class AddRepositoryValidationTest {

    @Test
    fun isValidUrl_acceptsUppercaseSchemeAndTrailingSlash() {
        assertNull(AddRepositoryBottomSheet.isValidUrl("HTTPS://example.com/repo.json/", MediaType.ANIME))
        assertNull(AddRepositoryBottomSheet.isValidUrl("HTTPS://example.com/plugins.json/", MediaType.NOVEL))
    }

    @Test
    fun isValidUrl_rejectsWhitespaceInShortPath() {
        assertNotNull(AddRepositoryBottomSheet.isValidUrl("foo bar/baz", MediaType.ANIME))
        assertNotNull(AddRepositoryBottomSheet.isValidUrl("owner/repo/my branch", MediaType.MANGA))
    }

    @Test
    fun getRepoUrl_stripsTrailingSlashAndRewritesGithubBlob() {
        assertEquals(
            "https://example.com/repo.json",
            AddRepositoryBottomSheet.getRepoUrl("https://example.com/repo.json/"),
        )
        assertEquals(
            "https://raw.githubusercontent.com/owner/repo/main/index.min.json",
            AddRepositoryBottomSheet.getRepoUrl("https://github.com/owner/repo/blob/main/index.min.json"),
        )
    }

    /** A repo link from outside the app goes through this check before it is offered. */
    @Test
    fun isValidUrl_rejectsTextThatIsNotARepo() {
        listOf("foo", "", " ", "a/b/c/d", "javascript:alert(1)").forEach {
            assertNotNull(it, AddRepositoryBottomSheet.isValidUrl(it, MediaType.ANIME))
        }
    }
}
