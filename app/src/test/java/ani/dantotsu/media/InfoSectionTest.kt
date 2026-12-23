package ani.dantotsu.media

import ani.dantotsu.settings.saving.PrefName
import org.junit.Assert.assertEquals
import org.junit.Test

class InfoSectionTest {

    @Test
    fun `everything shows until someone hides it`() {
        assertEquals(emptyList<String>(), PrefName.HiddenInfoSections.data.default)
        assertEquals(emptySet<InfoSection>(), InfoSection.read(emptyList()))
    }

    @Test
    fun `a saved name that no longer exists is ignored`() {
        assertEquals(setOf(InfoSection.TAGS, InfoSection.REVIEWS), InfoSection.read(listOf("reviews", "from a newer version", "tags")))
    }

    @Test
    fun `the stored names are unique and stay the same`() {
        assertEquals(
            listOf(
                "next_chapter", "adaptation", "other_titles", "following", "trailer", "genres", "tags", "rankings",
                "links", "watch_order", "news", "reviews", "relations", "characters", "staff", "recommended",
            ),
            InfoSection.entries.map { it.id },
        )
    }
}
