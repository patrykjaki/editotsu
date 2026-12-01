package ani.dantotsu.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsModeSummaryTest {

    @Test
    fun `no active modes hides the hint line`() {
        assertNull(
            formatActiveModeSummary(
                incognito = false,
                rescue = false,
                offline = false,
                incognitoHint = "Incognito: progress isn't saved",
                rescueHint = "Rescue: using MAL until AniList is back",
                offlineHint = "Offline: only downloads and local files",
            )
        )
    }

    @Test
    fun `single active mode returns its hint`() {
        assertEquals(
            "Incognito: progress isn't saved",
            formatActiveModeSummary(
                incognito = true,
                rescue = false,
                offline = false,
                incognitoHint = "Incognito: progress isn't saved",
                rescueHint = "Rescue: using MAL until AniList is back",
                offlineHint = "Offline: only downloads and local files",
            )
        )
    }

    @Test
    fun `multiple active modes are joined cleanly`() {
        assertEquals(
            "Incognito: progress isn't saved · Rescue: using MAL until AniList is back",
            formatActiveModeSummary(
                incognito = true,
                rescue = true,
                offline = false,
                incognitoHint = "Incognito: progress isn't saved",
                rescueHint = "Rescue: using MAL until AniList is back",
                offlineHint = "Offline: only downloads and local files",
            )
        )
    }
}
