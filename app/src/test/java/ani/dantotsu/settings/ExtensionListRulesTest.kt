package ani.dantotsu.settings

import ani.dantotsu.parsers.ExtensionRepoMetaHelper
import ani.dantotsu.settings.paging.AvailableExtensionMeta
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Rules that the Android and the desktop app share: what the list shows and what counts as an update. */
class ExtensionListRulesTest {
    private data class One(val name: String, val lang: String, val adult: Boolean = false, val own: Boolean = false)

    private val meta = AvailableExtensionMeta<One>(
        pkgName = { it.name }, name = { it.name }, lang = { it.lang }, repository = { "" }, repoName = { null },
        isNsfw = { it.adult }, iconUrl = { "" }, displayVersion = { "" }, isRecommended = { it.own },
    )
    private val all = listOf(One("Guitar", "en"), One("Tea", "ja"), One("Late", "en", adult = true), One("Own", "all", own = true))

    private fun names(query: String = "", lang: String = "all", adult: Boolean = false) = meta.shown(all, query, lang, adult).map { it.name }

    @Test
    fun `recommended ones come first, whatever the language`() {
        assertEquals(listOf("Own", "Guitar", "Tea"), names())
        assertEquals(listOf("Own", "Tea"), names(lang = "ja"))
    }

    @Test
    fun `the search ignores case and also narrows recommended ones`() = assertEquals(listOf("Guitar"), names(query = "gUIt"))

    @Test
    fun `adult ones are shown only when wanted`() {
        assertFalse("Late" in names())
        assertTrue("Late" in names(adult = true))
    }

    @Test
    fun `an update has another version name and a higher code or library`() {
        fun update(name: String, code: Long, lib: Double) = ExtensionRepoMetaHelper.isUpdate("14.5", 5, 14.0, name, code, lib)
        assertTrue(update("14.6", 6, 14.0))
        assertTrue(update("15.1", 1, 15.0))
        assertTrue(update("", 6, 14.0))
        assertFalse(update("14.5", 6, 14.0))
        assertFalse(update("14.4", 4, 14.0))
        assertFalse(update("14.6", 5, 14.0))
    }
}
