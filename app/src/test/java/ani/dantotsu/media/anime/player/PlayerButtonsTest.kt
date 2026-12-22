package ani.dantotsu.media.anime.player

import ani.dantotsu.settings.saving.PrefName
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerButtonsTest {
    @Test
    fun `every button is shown until it is switched off`() {
        assertEquals(PlayerButtons.entries.map { it.name }.toSet(), PrefName.PlayerButtons.data.default)
    }
}
