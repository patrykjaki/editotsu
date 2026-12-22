package ani.dantotsu.media

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class DefaultLanguageTest {
    private val polish = Locale.forLanguageTag("pl-PL")

    @Test
    fun `English wins over the mixed entry`() {
        assertEquals(2, DefaultLanguage.indexIn(listOf("all", "ar", "en", "pl"), polish))
    }

    @Test
    fun `without English the phone's language is used`() {
        assertEquals(1, DefaultLanguage.indexIn(listOf("all", "pl"), polish))
        assertEquals(2, DefaultLanguage.indexIn(listOf("all", "pt", "pt-BR"), Locale.forLanguageTag("pt-BR")))
    }

    @Test
    fun `otherwise the first entry stays`() {
        assertEquals(0, DefaultLanguage.indexIn(listOf("all", "ja"), polish))
        assertEquals(0, DefaultLanguage.indexIn(emptyList(), polish))
    }
}
