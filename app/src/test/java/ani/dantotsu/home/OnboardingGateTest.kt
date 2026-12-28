package ani.dantotsu.home

import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.AddRepositoryBottomSheet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingGateTest {

    @Test
    fun opensAndroidsSettingsOnlyWhenItStoppedAsking() {
        assertTrue(refusedForGood(rationaleBefore = false, rationaleAfter = false, tookMs = 80))
        assertFalse("closed without an answer", refusedForGood(rationaleBefore = false, rationaleAfter = false, tookMs = 1500))
        assertFalse("the first no", refusedForGood(rationaleBefore = false, rationaleAfter = true, tookMs = 1500))
        assertFalse("the second no", refusedForGood(rationaleBefore = true, rationaleAfter = false, tookMs = 1500))
    }

    @Test
    fun showsOnlyOnFreshInstallWithoutViewIntent() {
        assertTrue(
            OnboardingGate.shouldShow(
                onboardingDone = false,
                anilistToken = "",
                malUserName = "",
                animeRepos = emptySet(),
                mangaRepos = emptySet(),
                novelRepos = emptySet(),
                cloudstreamRepos = emptySet(),
                isViewIntent = false,
            )
        )
    }

    @Test
    fun skipsWhenAlreadyCompletedOrHasExistingData() {
        assertFalse(OnboardingGate.shouldShow(true, "", "", emptySet(), emptySet(), emptySet(), emptySet(), false))
        assertFalse(OnboardingGate.shouldShow(false, "tok", "", emptySet(), emptySet(), emptySet(), emptySet(), false))
        assertFalse(OnboardingGate.shouldShow(false, "", "user", emptySet(), emptySet(), emptySet(), emptySet(), false))
        assertFalse(OnboardingGate.shouldShow(false, "", "", setOf("https://example.com/repo.json"), emptySet(), emptySet(), emptySet(), false))
        assertFalse(OnboardingGate.shouldShow(false, "", "", emptySet(), setOf("https://example.com/index.min.json"), emptySet(), emptySet(), false))
        assertFalse(OnboardingGate.shouldShow(false, "", "", emptySet(), emptySet(), setOf("https://example.com/novels.json"), emptySet(), false))
        assertFalse(OnboardingGate.shouldShow(false, "", "", emptySet(), emptySet(), emptySet(), setOf("https://example.com/cs.json"), false))
        assertFalse(OnboardingGate.shouldShow(false, "", "", emptySet(), emptySet(), emptySet(), emptySet(), true))
    }

    @Test
    fun validatesAndNormalizesRepoUrls() {
        assertNull(AddRepositoryBottomSheet.isValidUrl("https://example.com/repo.json", MediaType.ANIME))
        assertNull(AddRepositoryBottomSheet.isValidUrl("owner/repo", MediaType.ANIME))
        assertNull(AddRepositoryBottomSheet.isValidUrl("owner/repo/main", MediaType.MANGA))
        assertNotNull(AddRepositoryBottomSheet.isValidUrl("https://example.com/not-a-repo.html", MediaType.ANIME))
        assertNotNull(AddRepositoryBottomSheet.isValidUrl("justonepart", MediaType.MANGA))

        assertEquals(
            "https://raw.githubusercontent.com/owner/repo/repo/repo.json",
            AddRepositoryBottomSheet.getRepoUrl("owner/repo"),
        )
        assertEquals(
            "https://example.com/index.min.json",
            AddRepositoryBottomSheet.getRepoUrl("https://example.com/index.min.json"),
        )
    }
}
