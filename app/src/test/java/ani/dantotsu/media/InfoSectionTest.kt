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
    fun `whoever hid the relations before sees no prequel and sequel either, until they choose again`() {
        assertEquals(setOf(InfoSection.SEQUELS, InfoSection.RELATIONS), InfoSection.read(listOf("relations")))
        listOf(emptySet(), setOf(InfoSection.RELATIONS), setOf(InfoSection.SEQUELS), setOf(InfoSection.NEWS, InfoSection.RELATIONS)).forEach {
            assertEquals(it, InfoSection.read(InfoSection.toSave(it)))
        }
    }

    @Test
    fun `the description can be moved but not hidden`() {
        assertEquals(emptySet<InfoSection>(), InfoSection.read(listOf("description")))
        assertEquals(InfoSection.DESCRIPTION, InfoSection.orderOf(listOf("description", "next_chapter")).first())
    }

    @Test
    fun `without a saved order the page is as it always was`() {
        assertEquals(InfoSection.entries, InfoSection.readOrder(PrefName.InfoSectionOrder.data.default as String))
        assertEquals(InfoSection.entries, InfoSection.readOrder("nonsense"))
    }

    @Test
    fun `the stored names are unique and stay the same`() {
        assertEquals(
            listOf(
                "next_chapter", "adaptation", "description", "other_titles", "following", "trailer", "genres", "tags", "rankings",
                "links", "sequels", "watch_order", "news", "reviews", "relations", "characters", "staff", "recommended",
            ),
            InfoSection.entries.map { it.id },
        )
    }
}
