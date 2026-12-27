package ani.dantotsu.settings.paging

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.onEach

class AvailableExtensionsViewModel<T : Any>(
    available: Flow<List<T>>,
    meta: AvailableExtensionMeta<T>,
) : ViewModel() {
    private val searchQuery = MutableStateFlow("")

    /** How many extensions are left to install, whatever the search and the language filter hide. */
    var notInstalled = 0
        private set
    private var currentPagingSource: AvailableExtensionPagingSource<T>? = null

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun invalidatePager() {
        currentPagingSource?.invalidate()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    val pagerFlow: Flow<PagingData<T>> = available.onEach { notInstalled = it.size }.combine(searchQuery, ::Pair)
        .flatMapLatest { (extensions, query) ->
            Pager(PagingConfig(pageSize = 15, initialLoadSize = 15, prefetchDistance = 15)) {
                AvailableExtensionPagingSource(extensions, query, meta).also { currentPagingSource = it }
            }.flow
        }.cachedIn(viewModelScope)
}

/** These without the ones that [same] finds in [installed]. */
fun <T, I> Flow<List<T>>.withoutInstalled(installed: Flow<List<I>>, same: (T, I) -> Boolean): Flow<List<T>> =
    combine(installed) { all, have -> all.filterNot { new -> have.any { same(new, it) } } }
