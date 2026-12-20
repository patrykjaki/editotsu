package ani.dantotsu.home

import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

object OnboardingGate {
    fun shouldShow(
        onboardingDone: Boolean,
        anilistToken: String?,
        malUserName: String?,
        animeRepos: Set<String>,
        mangaRepos: Set<String>,
        novelRepos: Set<String> = emptySet(),
        cloudstreamRepos: Set<String> = emptySet(),
        isViewIntent: Boolean,
    ): Boolean = !onboardingDone &&
        !isViewIntent &&
        anilistToken.isNullOrBlank() &&
        malUserName.isNullOrBlank() &&
        animeRepos.isEmpty() &&
        mangaRepos.isEmpty() &&
        novelRepos.isEmpty() &&
        cloudstreamRepos.isEmpty()

    fun shouldShowFromPrefs(isViewIntent: Boolean): Boolean = shouldShow(
        onboardingDone = PrefManager.getVal(PrefName.OnboardingDone),
        anilistToken = PrefManager.getVal(PrefName.AnilistToken),
        malUserName = PrefManager.getVal(PrefName.MALUserName),
        animeRepos = PrefManager.getVal(PrefName.AnimeExtensionRepos),
        mangaRepos = PrefManager.getVal(PrefName.MangaExtensionRepos),
        novelRepos = PrefManager.getVal(PrefName.NovelExtensionRepos),
        cloudstreamRepos = PrefManager.getVal(PrefName.CloudstreamExtensionRepos),
        isViewIntent = isViewIntent,
    )
}
