package ani.dantotsu.media

import android.content.Intent
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.EditorInfo
import androidx.core.view.isVisible
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.others.imagesearch.ImageSearchActivity

/**
 * Controller for mixed "All" search (Home) as well as character, staff, studio and user search:
 * pinned search bar, type chip (no Filters button), recents, plus image search & browse-by-genre in All.
 */
class SupportingSearchAdapter(private val host: SearchHost, private val type: SearchType) :
    HeaderInterface(host.binding) {

    private var currentSearchText: String?
        get() = when (type) {
            SearchType.ALL -> host.mixedResult.search
            SearchType.CHARACTER -> host.characterResult.search
            SearchType.STUDIO -> host.studioResult.search
            SearchType.STAFF -> host.staffResult.search
            SearchType.USER -> host.userResult.search
            else -> throw IllegalArgumentException("Invalid search type")
        }
        set(value) {
            when (type) {
                SearchType.ALL -> host.mixedResult.search = value
                SearchType.CHARACTER -> host.characterResult.search = value
                SearchType.STUDIO -> host.studioResult.search = value
                SearchType.STAFF -> host.staffResult.search = value
                SearchType.USER -> host.userResult.search = value
                else -> throw IllegalArgumentException("Invalid search type")
            }
        }

    private fun searchTitle(debounceMs: Long) {
        val searchText = binding.searchBarText.text?.toString()?.takeIf { it.isNotEmpty() }
        currentSearchText = searchText
        host.search(debounceMs)
    }

    override fun bind() {
        if (host.searchType == SearchType.MANGA || host.searchType == SearchType.ANIME) {
            throw IllegalArgumentException("Invalid search type (wrong adapter)")
        }
        val isAll = type == SearchType.ALL
        showsGenres = isAll

        bindChrome(host, type) { picked ->
            setQueryText(picked)
            hideKeyboard(host)
            addHistory()
            searchTitle(debounceMs = 0L)
        }

        binding.searchByImage.isVisible = isAll
        if (isAll) {
            binding.searchByImage.setOnClickListener {
                val activity = host.hostActivity
                activity.startActivity(Intent(activity, ImageSearchActivity::class.java))
            }
        }
        if (isAll) {
            bindGenres(host) { genre ->
                hideKeyboard(host)
                host.switchToType(
                    nextType = SearchType.ANIME,
                    genre = genre,
                    sortBy = Anilist.sortBy[2],
                    autoSearch = true,
                )
            }
        } else {
            binding.searchGenreHeader.visibility = View.GONE
            binding.searchGenreList.visibility = View.GONE
        }

        bindChips(host, type, null) {}

        binding.searchBarText.removeTextChangedListener(textWatcher)
        setQueryText(currentSearchText)
        updateIdleSections()

        textWatcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable) {}

            override fun beforeTextChanged(s: CharSequence, start: Int, count: Int, after: Int) {}

            override fun onTextChanged(s: CharSequence, start: Int, before: Int, count: Int) {
                if (programmaticTextChange) return
                if (s.toString().isBlank()) {
                    currentSearchText = null
                    host.showIdle()
                } else {
                    searchTitle(debounceMs = 400L)
                }
            }
        }
        binding.searchBarText.addTextChangedListener(textWatcher)

        binding.searchBarText.setOnEditorActionListener { _, actionId, _ ->
            when (actionId) {
                EditorInfo.IME_ACTION_SEARCH -> {
                    addHistory()
                    if (binding.searchBarText.text.toString().isNotBlank()) {
                        searchTitle(debounceMs = 0L)
                    }
                    hideKeyboard(host)
                    true
                }

                else -> false
            }
        }

        search = { debounceMs -> searchTitle(debounceMs) }
        requestFocus = Runnable { binding.searchBarText.requestFocus() }
    }
}
