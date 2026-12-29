package ani.dantotsu.foryou

import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

class RecommendedLayoutTest {
    @Test
    fun `the row is a title line and one content view, or dragging rows leaves covers behind`() {
        val nodes = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(File("src/main/res/layout/fragment_home.xml")).getElementsByTagName("*")
        val row = (0 until nodes.length).map { nodes.item(it) as Element }
            .single { it.getAttribute("android:id") == "@+id/homeRecommendedContainer" }
        val children = (0 until row.childNodes.length).map { row.childNodes.item(it) }.filterIsInstance<Element>()
        assertEquals(2, children.size)
        val inside = children[1].getElementsByTagName("*")
        val ids = (0 until inside.length).map { (inside.item(it) as Element).getAttribute("android:id") }
        assertEquals(1, ids.count { it == "@+id/homeBecauseRows" })
        assertEquals(1, ids.count { it == "@+id/homeRecommendedRecyclerView" })
    }
}
