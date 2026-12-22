package ani.dantotsu.download.anime

import ani.dantotsu.R
import ani.dantotsu.download.DownloadsPageFragment
import ani.dantotsu.settings.SettingsDialogFragment

class OfflineAnimeFragment : DownloadsPageFragment(
    title = R.string.anime,
    searchHint = R.string.offline_search_anime,
    emptyTitle = R.string.offline_empty_anime_title,
    emptyBody = R.string.offline_empty_anime_body,
    settingsPage = SettingsDialogFragment.Companion.PageType.OfflineANIME,
) {
    override fun downloads() = downloadManager.animeDownloadedTypes
}
