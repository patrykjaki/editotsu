package ani.dantotsu.media.anime.player

import ani.dantotsu.settings.saving.PrefName
import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerSwipesTest {
    private fun sides(swipes: PlayerSwipes) = swipes.changesVolume(right = false) to swipes.changesVolume(right = true)

    @Test
    fun `the default is brightness on the left and volume on the right`() {
        assertEquals(PlayerSwipes.BRIGHTNESS_VOLUME.ordinal, PrefName.PlayerSwipes.data.default)
        assertEquals(false to true, sides(PlayerSwipes.BRIGHTNESS_VOLUME))
    }

    @Test
    fun `the other choices`() {
        assertEquals(true to false, sides(PlayerSwipes.VOLUME_BRIGHTNESS))
        assertEquals(true to true, sides(PlayerSwipes.VOLUME))
        assertEquals(false to false, sides(PlayerSwipes.BRIGHTNESS))
    }

    @Test
    fun `holding plays twice as fast unless changed`() {
        assertEquals(2f, HOLD_SPEEDS[PrefName.HoldSpeed.data.default as Int])
    }

    @Test
    fun `the setting shows each bar on the side where it appears`() {
        val swipes = PlayerSwipes.BRIGHTNESS_VOLUME
        assertEquals(true, swipes.volumeBar(right = false))
        assertEquals(false, swipes.volumeBar(right = true))
        assertEquals(ani.dantotsu.R.string.player_swipes_volume_brightness, swipes.label)
        assertEquals(ani.dantotsu.R.string.player_swipes_brightness_volume, PlayerSwipes.VOLUME_BRIGHTNESS.label)
    }
}
