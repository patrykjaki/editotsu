package ani.dantotsu.settings

import ani.dantotsu.media.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RepoLinkTest {
    @Test
    fun `links of the manga and anime apps add to the right list`() {
        for (scheme in listOf("tachiyomi", "mihon", "MIHON")) assertEquals(MediaType.MANGA, RepoLink.mediaType(scheme, null))
        assertEquals(MediaType.ANIME, RepoLink.mediaType("aniyomi", null))
        assertEquals(MediaType.NOVEL, RepoLink.mediaType("editotsu", "novel"))
        assertNull(RepoLink.mediaType("editotsu", null))
        assertTrue(RepoLink.matches("mihon", "extension-store"))
        assertFalse(RepoLink.matches("mihon", "library"))
        assertFalse(RepoLink.matches("https", "add-repo"))
    }

    /** A link Android never hands over does nothing when it is tapped, and one we don't understand only shows an error. */
    @Test
    fun `the manifest listens to exactly these links`() {
        val manifest = listOf("src/main/AndroidManifest.xml", "app/src/main/AndroidManifest.xml").map(::File).first { it.exists() }.readText()
        val filter = manifest.split("<intent-filter").single { "\"add-repo\"" in it }.substringBefore("</intent-filter>")
        val schemes = Regex("android:scheme=\"([^\"]+)\"").findAll(filter).map { it.groupValues[1] }.toSet()
        assertTrue("mihon" in schemes)
        schemes.forEach { assertTrue(it, RepoLink.matches(it, "add-repo") && RepoLink.matches(it, "extension-store")) }
    }
}
