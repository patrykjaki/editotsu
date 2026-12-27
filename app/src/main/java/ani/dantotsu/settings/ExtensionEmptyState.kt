package ani.dantotsu.settings

import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.paging.CombinedLoadStates
import androidx.paging.LoadState
import ani.dantotsu.R
import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.util.findActivity
import com.google.android.material.button.MaterialButton

/** Icon, copy, loading skeleton and action shown in place of an empty extension list. */
object ExtensionEmptyState {
    enum class Kind { NONE, NO_MATCH, NO_INSTALLED, NO_REPOS, NO_AVAILABLE, ALL_INSTALLED }

    fun kind(
        itemCount: Int,
        query: String,
        installedPage: Boolean,
        hasRepos: Boolean,
        allInstalled: Boolean = false,
    ): Kind =
        when {
            itemCount > 0 -> Kind.NONE
            query.isNotBlank() -> Kind.NO_MATCH
            installedPage -> Kind.NO_INSTALLED
            !hasRepos -> Kind.NO_REPOS
            allInstalled -> Kind.ALL_INSTALLED
            else -> Kind.NO_AVAILABLE
        }

    fun repositories(type: MediaType): Set<String> = PrefManager.getVal(AddRepositoryBottomSheet.prefFor(type))

    private fun MaterialButton.setAction(icon: Int, label: Int, onClick: () -> Unit) {
        setIconResource(icon)
        setText(label)
        setOnClickListener { onClick() }
    }

    class Views(
        val root: View,
        val icon: ImageView,
        val text: TextView,
        val subtitle: TextView,
        val action: MaterialButton,
        val loading: View? = null,
    )

    /** Paging lists: show skeleton while initial refresh loads; empty state once finished. */
    fun onLoadStates(
        views: Views,
        states: CombinedLoadStates,
        itemCount: Int,
        type: MediaType,
        query: String,
        allInstalled: Boolean,
    ) {
        if (states.refresh is LoadState.Loading) {
            views.loading?.isVisible = itemCount == 0
            views.root.isVisible = false
            return
        }
        views.loading?.isVisible = false
        render(views, type, query, kind(itemCount, query, false, repositories(type).isNotEmpty(), allInstalled))
    }

    fun onInstalledList(views: Views, itemCount: Int, type: MediaType, query: String) {
        views.loading?.isVisible = false
        render(views, type, query, kind(itemCount, query, true, true))
    }

    fun onCloudstreamList(views: Views, itemCount: Int, query: String, installedPage: Boolean, hasRepos: Boolean) {
        views.loading?.isVisible = false
        render(views, MediaType.ANIME, query, kind(itemCount, query, installedPage, hasRepos), cloudstream = true)
    }

    private fun render(views: Views, type: MediaType, query: String, kind: Kind, cloudstream: Boolean = false) {
        views.root.isVisible = kind != Kind.NONE
        if (kind == Kind.NONE) return
        val context = views.root.context
        views.icon.setImageResource(
            when (kind) {
                Kind.NO_MATCH -> R.drawable.ic_round_search_24
                Kind.NO_REPOS -> R.drawable.ic_round_source_24
                else -> R.drawable.ic_extension
            }
        )
        views.text.text = when (kind) {
            Kind.NO_MATCH -> context.getString(R.string.extensions_empty_search, query.trim())
            Kind.NO_INSTALLED -> context.getString(
                if (cloudstream) R.string.cloudstream_no_installed
                else when (type) {
                    MediaType.ANIME -> R.string.extensions_empty_installed_anime
                    MediaType.MANGA -> R.string.extensions_empty_installed_manga
                    MediaType.NOVEL -> R.string.extensions_empty_installed_novel
                }
            )
            Kind.NO_REPOS -> context.getString(
                if (cloudstream) R.string.cloudstream_no_repositories
                else when (type) {
                    MediaType.ANIME -> R.string.extensions_empty_repos_anime
                    MediaType.MANGA -> R.string.extensions_empty_repos_manga
                    MediaType.NOVEL -> R.string.extensions_empty_repos_novel
                }
            )
            Kind.ALL_INSTALLED -> context.getString(R.string.extensions_empty_all_installed)
            else -> context.getString(R.string.extensions_empty_available)
        }
        views.subtitle.text = context.getString(
            when (kind) {
                Kind.NO_MATCH -> R.string.extensions_empty_search_subtitle
                Kind.NO_INSTALLED -> R.string.extensions_empty_installed_subtitle
                Kind.NO_REPOS -> R.string.extensions_empty_repos_subtitle
                Kind.ALL_INSTALLED -> R.string.extensions_empty_all_installed_subtitle
                else -> R.string.extensions_empty_available_subtitle
            }
        )
        val activity = context.findActivity<ExtensionsActivity>()
        when (kind) {
            Kind.NO_INSTALLED -> views.action.setAction(
                R.drawable.ic_download_24, R.string.extensions_empty_show_available
            ) { activity?.showAvailable() }
            Kind.NO_REPOS -> views.action.setAction(
                R.drawable.ic_add, R.string.extensions_empty_add_repository
            ) { activity?.openRepositories(type) }
            Kind.NO_AVAILABLE, Kind.ALL_INSTALLED -> views.action.setAction(
                R.drawable.ic_round_source_24, R.string.extensions_menu_repositories
            ) { activity?.openRepositories(type) }
            else -> views.action.setOnClickListener(null)
        }
        views.action.isVisible = activity != null &&
            kind != Kind.NO_MATCH
    }
}
