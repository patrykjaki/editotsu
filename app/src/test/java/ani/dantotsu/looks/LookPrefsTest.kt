package ani.dantotsu.looks

import ani.dantotsu.media.InfoSection
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.internal.Location
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LookPrefsTest {
    private val stored = HashMap<PrefName, Any>()
    private val setting = { key: PrefName -> stored[key] ?: key.data.default }

    private fun put(values: Map<LookField, LookValue>) =
        values.forEach { (field, value) -> stored += LookPrefs.settings(field, value, setting) }

    /** The other end of the scale from the defaults, so a field that isn't written shows up. */
    private val other = mapOf(
        LookField.COLOURS to LookValue.Word("#0A0B0C"),
        LookField.NAV_BAR to LookValue.Names(listOf("home", "calendar")),
        LookField.HOME_ROWS to LookValue.Names(listOf("7", "8", "0", "1")),
        LookField.HIDDEN_INFO to LookValue.Names(listOf("news", "tags")),
        LookField.INFO_ORDER to LookValue.Names(InfoSection.entries.map { it.id }.reversed()),
    ) + LookField.entries.mapNotNull { field ->
        when (val now = LookPrefs.current { it.data.default }.getValue(field)) {
            is LookValue.Flag -> field to LookValue.Flag(!now.on)
            is LookValue.Pick -> field to LookValue.Pick(LookPrefs.RULES.picks.getValue(field).last)
            else -> null
        }
    }

    @Test
    fun `every field is written and read back`() {
        assertEquals(LookField.entries.toSet(), other.keys)
        put(other)
        assertEquals(other, LookPrefs.current(setting))
        put(LookPrefs.ReadyMade.DEFAULT.values)
        assertEquals(LookPrefs.ReadyMade.DEFAULT.values, LookPrefs.current(setting))
    }

    /** A look can come from anyone, so this list only grows by things that are purely looks. */
    @Test
    fun `nothing but looks is ever written`() {
        val written = LookField.entries.flatMap { field ->
            listOf(other, LookPrefs.ReadyMade.DEFAULT.values).flatMap { LookPrefs.settings(field, it.getValue(field), setting).keys }
        }.toSet()
        assertEquals(
            setOf(
                "Theme", "UseCustomTheme", "CustomThemeInt", "UseMaterialYou", "DarkMode", "UseOLED", "UseSourceTheme",
                "UseSystemFont", "NavTabs", "HomeTopButton", "ImmersiveMode", "HomeLayout", "HomeLayoutOrder", "HomeBanner",
                "ContinueWatchingPlayButton", "SmallView", "CarouselClearLogo", "CoverShape", "CoverSize", "CoverTitles",
                "CoverScore", "CoverEpisodeCount", "HiddenInfoSections", "InfoSectionOrder", "BannerAnimations", "BlurBanners", "BlurRadius",
                "BlurSampling",
            ),
            written.map { it.name }.toSet(),
        )
        assertTrue(written.all { it.data.prefLocation == Location.UI })
    }

    @Test
    fun `a look goes through a code and back`() {
        listOf(other, LookPrefs.ReadyMade.DEFAULT.values).forEach { values ->
            val sent = LookCode.encode(Look("Mine", values), LookPrefs.RULES)
            assertEquals(LookCode.Result.Found(Look("Mine", values)), LookCode.decode(sent, LookPrefs.RULES))
        }
    }

    @Test
    fun `every theme can be shared`() {
        LookPrefs.RULES.themes.forEach { theme ->
            put(mapOf(LookField.COLOURS to LookValue.Word(theme)))
            assertEquals(LookValue.Word(theme), LookPrefs.current(setting)[LookField.COLOURS])
        }
    }

    @Test
    fun `rows the look doesn't show keep their order below`() {
        put(mapOf(LookField.HOME_ROWS to LookValue.Names(listOf("6", "0"))))
        assertEquals(listOf(6, 0, 1, 2, 8, 3, 4, 5), stored[PrefName.HomeLayoutOrder])
        assertEquals(listOf(0, 6), (stored[PrefName.HomeLayout] as List<*>).indices.filter { (stored[PrefName.HomeLayout] as List<*>)[it] == true })
    }

    @Test
    fun `ready made looks only hold values that exist`() = LookPrefs.ReadyMade.entries.forEach { ready ->
        val look = Look(ready.name, ready.values)
        assertEquals(look, LookJson.read(LookJson.write(look), LookPrefs.RULES))
    }
}
