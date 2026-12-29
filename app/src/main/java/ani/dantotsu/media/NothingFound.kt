package ani.dantotsu.media

import android.content.Intent
import androidx.core.view.doOnAttach
import androidx.core.view.isVisible
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemMediaSourceBinding
import ani.dantotsu.databinding.ItemSourceCardBinding
import ani.dantotsu.databinding.ItemSourceEmptyBinding
import ani.dantotsu.settings.ExtensionsActivity
import ani.dantotsu.toPx
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the Watch and Read tabs offer when the picked source has nothing for the title. */
enum class NothingFound(val message: Int, val action: Int? = null, val icon: Int? = null) {
    NO_DOWNLOADS(R.string.download_not_found),
    NO_EXTENSIONS(R.string.no_extensions_yet, R.string.open_extensions, R.drawable.ic_extension),
    TRY_ANOTHER(R.string.source_not_found, R.string.try_another_source, R.drawable.ic_round_source_24),

    /** The source answered with an error, so it may have the title all the same. */
    SEARCH_FAILED(R.string.source_search_failed, R.string.try_another_source, R.drawable.ic_round_source_24);

    companion object {
        private val BUILT_IN = setOf("Local", "Downloaded")

        fun of(sources: List<String>, downloads: Boolean, failed: Boolean = false): NothingFound = when {
            downloads -> NO_DOWNLOADS
            sources.all { it in BUILT_IN } -> NO_EXTENSIONS
            failed -> SEARCH_FAILED
            else -> TRY_ANOTHER
        }
    }
}

fun ItemMediaSourceBinding.showNothingFound(type: MediaType, sources: List<String>, downloads: Boolean, failed: Boolean) {
    val hasSources = sourceEmpty.show(type, sources, downloads, sourceCard, failed)
    // a bell and list options for no list; the button that helps came out behind the tab bar
    sourceListHeader.isVisible = false
    sourceCard.sourceMatchRow.isVisible = hasSources
    // offline neither the source nor its title can be changed
    sourceCard.mediaSourceSearch.isVisible = hasSources && sourceCard.mediaSourceNameContainer.isVisible
}

fun ItemMediaSourceBinding.hideNothingFound() {
    sourceEmpty.root.isVisible = false
    sourceListHeader.isVisible = true
    sourceCard.sourceMatchRow.isVisible = true
    sourceCard.mediaSourceSearch.isVisible = sourceCard.mediaSourceNameContainer.isVisible
}

/** Says why there is nothing to watch or read, with the button that helps. False: there is no extension at all. */
fun ItemSourceEmptyBinding.show(
    type: MediaType,
    sources: List<String>,
    downloads: Boolean,
    card: ItemSourceCardBinding,
    failed: Boolean,
): Boolean {
    val state = NothingFound.of(sources, downloads, failed)
    root.isVisible = true
    sourceNotFound.setText(state.message)
    keepAboveTabs()
    tryAnotherSourceButton.isVisible = state.action != null
    state.action?.let { tryAnotherSourceButton.setText(it) }
    state.icon?.let { tryAnotherSourceButton.setIconResource(it) }
    tryAnotherSourceButton.setOnClickListener {
        if (state == NothingFound.NO_EXTENSIONS) {
            it.context.startActivity(
                Intent(it.context, ExtensionsActivity::class.java)
                    .putExtra(ExtensionsActivity.KEY_PAGE, ani.dantotsu.settings.ExtensionPages.pageOf(type, installed = false)),
            )
        } else {
            card.mediaSourceNameContainer.performClick()
        }
    }
    return state != NothingFound.NO_EXTENSIONS
}

/** The button that helps can end behind the tabs at the bottom: the header makes room for it then. */
private fun ItemSourceEmptyBinding.keepAboveTabs() = root.doOnAttach {
    val page = root.findViewTreeLifecycleOwner() ?: return@doOnAttach
    page.lifecycleScope.launch {
        // another source may be tried right away, and a tab beside this one must not move the page
        delay(500)
        page.withResumed {
            val details = (root.context as? MediaDetailsActivity)?.takeIf { it.bindingReady }?.binding
            if (details != null && root.isShown && details.mediaBottomBar.isShown) {
                val button = IntArray(2).also(faqbutton::getLocationInWindow)
                val tabs = IntArray(2).also(details.mediaBottomBar::getLocationInWindow)
                if (button[1] + faqbutton.height + 8.toPx > tabs[1]) details.mediaAppBar.setExpanded(false, true)
            }
        }
    }
}
