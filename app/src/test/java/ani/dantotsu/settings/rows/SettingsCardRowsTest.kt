package ani.dantotsu.settings.rows

import com.google.android.material.shape.ShapeAppearanceModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsCardRowsTest {

    private fun item(kind: Kind) = ScreenItem.RowItem(Row(id = "r", title = 0, kind = kind))

    private val plain = item(Kind.Action(onClick = null))
    private val inSection = item(Kind.Custom(layout = 0, bind = { _, _ -> }, inSection = true))
    private val ownCard = item(Kind.Custom(layout = 0, bind = { _, _ -> }))
    private val more = ScreenItem.More(section = 0, count = 3, expanded = false)
    private val header = ScreenItem.Header(1)

    @Test
    fun `rows, in-section custom rows and show more share the section card`() {
        listOf(plain, inSection, more).forEach {
            assertTrue(SettingsCards.isCardRow(it))
            assertFalse(SettingsCards.isStandaloneCard(it))
        }
    }

    @Test
    fun `a custom row that is a card itself does not join the section card`() {
        assertFalse(SettingsCards.isCardRow(ownCard))
        assertTrue(SettingsCards.isStandaloneCard(ownCard))
    }

    @Test
    fun `a header and the end of the list end the card`() {
        listOf(header, null).forEach {
            assertFalse(SettingsCards.isCardRow(it))
            assertFalse(SettingsCards.isStandaloneCard(it))
        }
    }

    private fun corners(shape: ShapeAppearanceModel) = with(shape) {
        listOf(topLeftCornerSize, topRightCornerSize, bottomLeftCornerSize, bottomRightCornerSize)
    }

    @Test
    fun `a detaching row ends up the same card wherever it was in its section`() {
        val alone = corners(SettingsCards.detachShape(2f, first = true, last = true, topF = 0f, bottomF = 0f))
        for (first in listOf(true, false)) for (last in listOf(true, false)) {
            assertEquals(alone, corners(SettingsCards.detachShape(2f, first, last, topF = 1f, bottomF = 1f)))
        }
    }
}
