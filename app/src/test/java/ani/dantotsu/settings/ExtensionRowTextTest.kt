package ani.dantotsu.settings

import ani.dantotsu.settings.ExtensionEmptyState.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtensionRowTextTest {

    @Test
    fun `all fields are joined with a dot`() {
        assertEquals(
            "English · 16.10 · 18+ · Yūzōnō",
            ExtensionRowText.versionLine("English", "16.10", true, "Yūzōnō")
        )
    }

    @Test
    fun `blank fields are dropped`() {
        assertEquals("Multi · 14.11", ExtensionRowText.versionLine("Multi", "14.11", false, null))
        assertEquals("1.4.62", ExtensionRowText.versionLine(" ", "1.4.62", false, ""))
    }

    @Test
    fun `only the account's own repositories are recommended`() {
        fun own(url: String) = ExtensionRowText.isFromAccount(url, "me")
        assertTrue(own("https://raw.githubusercontent.com/me/things/repo/index.min.json"))
        assertTrue(own("https://github.com/Me/things"))
        assertFalse(own("https://raw.githubusercontent.com/other/me/repo/index.min.json"))
        assertFalse(own("https://raw.githubusercontent.com.example.org/me/things"))
        assertFalse(own("http://github.com/me/things"))
        assertFalse(own("me/things"))
        assertFalse(ExtensionRowText.isFromAccount("https://github.com/", ""))
    }

    @Test
    fun `items present means no empty state`() {
        assertEquals(Kind.NONE, ExtensionEmptyState.kind(3, "x", installedPage = false, hasRepos = false))
    }

    @Test
    fun `search with no match wins over the other states`() {
        assertEquals(Kind.NO_MATCH, ExtensionEmptyState.kind(0, "pahe", installedPage = true, hasRepos = true))
        assertEquals(Kind.NO_MATCH, ExtensionEmptyState.kind(0, "pahe", installedPage = false, hasRepos = false))
    }

    @Test
    fun `installed page with nothing installed`() {
        assertEquals(Kind.NO_INSTALLED, ExtensionEmptyState.kind(0, " ", installedPage = true, hasRepos = false))
    }

    @Test
    fun `available page without repositories`() {
        assertEquals(Kind.NO_REPOS, ExtensionEmptyState.kind(0, "", installedPage = false, hasRepos = false))
    }

    @Test
    fun `available page with repositories but no items`() {
        assertEquals(Kind.NO_AVAILABLE, ExtensionEmptyState.kind(0, "", installedPage = false, hasRepos = true))
        assertEquals(
            Kind.ALL_INSTALLED,
            ExtensionEmptyState.kind(0, "", installedPage = false, hasRepos = true, allInstalled = true),
        )
    }
}
