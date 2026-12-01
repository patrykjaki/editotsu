package ani.dantotsu.media

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.lifecycle.LifecycleOwner
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AnilistSearch.SearchType
import ani.dantotsu.databinding.ItemSearchHistoryBinding
import ani.dantotsu.settings.rows.SettingsCards
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefManager.asLiveClass
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.SharedPreferenceClassLiveData
import java.io.Serializable

data class SearchHistory(val search: String, val time: Long) : Serializable {
    companion object {
        private const val serialVersionUID = 1L
    }
}

class SearchHistoryAdapter(
    type: SearchType,
    lifecycleOwner: LifecycleOwner? = null,
    private val searchClicked: (String) -> Unit,
) : ListAdapter<String, SearchHistoryAdapter.SearchHistoryViewHolder>(
    DIFF_CALLBACK_INSTALLED
) {
    private var searchHistoryLiveData: SharedPreferenceClassLiveData<List<SearchHistory>>? = null
    private var searchHistory: MutableList<SearchHistory>? = null
    private var historyType: PrefName = when (type) {
        SearchType.ALL -> PrefName.SortedAllSH
        SearchType.ANIME -> PrefName.SortedAnimeSH
        SearchType.MANGA -> PrefName.SortedMangaSH
        SearchType.CHARACTER -> PrefName.SortedCharacterSH
        SearchType.STAFF -> PrefName.SortedStaffSH
        SearchType.STUDIO -> PrefName.SortedStudioSH
        SearchType.USER -> PrefName.SortedUserSH
    }

    private fun MutableList<SearchHistory>?.sorted(): List<String>? =
        this?.sortedByDescending { it.time }?.map { it.search }

    var onListChanged: (() -> Unit)? = null

    override fun onCurrentListChanged(
        previousList: MutableList<String>,
        currentList: MutableList<String>,
    ) {
        // Every row's card shape depends on its position: a search moved to the top leaves the old
        // first row second with its big top corners, so recompute all of them (6 rows at most).
        // The payload redraws only the shape, no rebind or flicker.
        if (currentList.isNotEmpty()) notifyItemRangeChanged(0, currentList.size, SHAPE)
        onListChanged?.invoke()
    }

    // the idle screen shows the latest few; older ones stay saved
    private fun shown(): List<String>? = searchHistory?.sorted()?.take(6)

    init {
        searchHistoryLiveData =
            PrefManager.getLiveVal(historyType, mutableListOf<SearchHistory>()).asLiveClass()
        val observer: (List<SearchHistory>) -> Unit = { data ->
            searchHistory = data.toMutableList()
            submitList(shown())
        }
        if (lifecycleOwner != null) {
            searchHistoryLiveData?.observe(lifecycleOwner, observer)
        } else {
            searchHistoryLiveData?.observeForever(observer)
        }
    }

    fun remove(item: String) {
        searchHistory?.let { list ->
            list.removeAll { it.search == item }
        }
        PrefManager.setVal(historyType, searchHistory)
        submitList(shown())
    }

    fun add(item: String) {
        if (PrefManager.getVal(PrefName.Incognito) || item.isBlank()) return
        val updated = SearchStatePolicy.addHistoryEntry(
            existing = searchHistory.orEmpty(),
            rawQuery = item,
            now = System.currentTimeMillis(),
            maxSize = 25,
        ).toMutableList()
        if (updated == searchHistory) return
        searchHistory = updated
        submitList(shown())
        PrefManager.setVal(historyType, searchHistory)
    }

    fun removeAt(position: Int) {
        if (position in 0 until itemCount) remove(getItem(position))
    }

    fun clearHistory() {
        searchHistory?.clear()
        PrefManager.setVal(historyType, searchHistory)
        submitList(shown())
    }

    override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): SearchHistoryViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(R.layout.item_search_history, parent, false)
        return SearchHistoryViewHolder(view)
    }

    override fun onBindViewHolder(
        holder: SearchHistoryViewHolder,
        position: Int,
        payloads: MutableList<Any>,
    ) {
        if (payloads.isNotEmpty() && payloads.all { it == SHAPE }) {
            applyShape(holder, position)
            return
        }
        onBindViewHolder(holder, position)
    }

    private fun applyShape(holder: SearchHistoryViewHolder, position: Int) =
        SettingsCards.apply(holder.itemView, first = position == 0, last = position == itemCount - 1)

    override fun onBindViewHolder(
        holder: SearchHistoryViewHolder,
        position: Int,
    ) {
        val item = getItem(position)
        holder.binding.searchHistoryTextView.text = item
        holder.binding.closeTextView.contentDescription =
            holder.itemView.context.getString(R.string.remove_recent_search, item)

        applyShape(holder, position)

        holder.binding.closeTextView.setOnClickListener {
            val currentPosition = holder.bindingAdapterPosition
            if (currentPosition >= itemCount || currentPosition < 0) return@setOnClickListener
            remove(getItem(currentPosition))
        }
        holder.itemView.setOnClickListener {
            val currentPosition = holder.bindingAdapterPosition
            if (currentPosition >= itemCount || currentPosition < 0) return@setOnClickListener
            searchClicked(getItem(currentPosition))
        }
    }

    inner class SearchHistoryViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val binding = ItemSearchHistoryBinding.bind(view)
    }

    companion object {
        private const val SHAPE = "shape"

        val DIFF_CALLBACK_INSTALLED = object : DiffUtil.ItemCallback<String>() {
            override fun areItemsTheSame(
                oldItem: String,
                newItem: String,
            ): Boolean = oldItem == newItem

            override fun areContentsTheSame(
                oldItem: String,
                newItem: String,
            ): Boolean = oldItem == newItem
        }
    }
}
