package ani.dantotsu.parsers

import android.annotation.SuppressLint
import android.content.Context
import android.view.View
import android.widget.TextView
import androidx.core.view.isVisible
import ani.dantotsu.R
import ani.dantotsu.databinding.ItemExtensionTestBinding
import ani.dantotsu.getThemeColor
import ani.dantotsu.tryWithSuspend
import com.bumptech.glide.Glide
import com.xwray.groupie.viewbinding.BindableItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ExtensionTestItem(
    private var extensionType: String,
    private var testType: String,
    private var extension: BaseParser,
    private var searchString: String
) : BindableItem<ItemExtensionTestBinding>() {
    private lateinit var binding: ItemExtensionTestBinding
    private lateinit var context: Context
    private var job: Job? = null
    private var isRunning = false
    private var pingResult: Triple<Int, Int?, String>? = null
    private var searchResultData: TestResult = TestResult()
    private var episodeResultData: TestResult = TestResult()
    private var serverResultData: TestResult = TestResult()

    override fun bind(viewBinding: ItemExtensionTestBinding, position: Int) {
        binding = viewBinding
        context = binding.root.context
        
        Glide.with(context).clear(binding.extensionIconImageView)
        binding.extensionIconImageView.setImageDrawable(null)
        if (extension.icon != null) {
            binding.extensionIconImageView.setImageDrawable(extension.icon)
        } else if (extension.iconUrl != null) {
            Glide.with(context)
                .load(extension.iconUrl)
                .into(binding.extensionIconImageView)
        }

        binding.extensionNameTextView.text = extension.name
        binding.extensionLoading.isVisible = isRunning
        hideAllResults()

        pingResult()
        searchResult()
        episodeResult()
        serverResult()
    }

    override fun getLayout(): Int {
        return R.layout.item_extension_test
    }

    override fun initializeViewBinding(view: View): ItemExtensionTestBinding {
        return ItemExtensionTestBinding.bind(view)
    }

    private fun hideAllResults() {
        if (::binding.isInitialized.not()) return
        binding.searchResultText.isVisible = false
        binding.episodeResultText.isVisible = false
        binding.serverResultText.isVisible = false
    }

    fun cancelJob() {
        job?.cancel()
        job = null
        if (::binding.isInitialized) binding.extensionLoading.isVisible = false
    }

    fun startTest() {
        pingResult = null
        searchResultData = TestResult()
        episodeResultData = TestResult()
        serverResultData = TestResult()
        isRunning = true
        hideAllResults()
        job?.cancel()
        job = Job()
        CoroutineScope(Dispatchers.IO + job!!).launch {
            when (val parser = extension) {
                is AnimeParser -> runTest(
                    list = { found -> parser.loadEpisodes("", null, found.sAnime!!) },
                    open = { episodes -> parser.loadVideoServers("", null, episodes.first().sEpisode!!).size },
                )

                is MangaParser -> runTest(
                    list = { found -> parser.loadChapters("", null, found.sManga!!) },
                    open = { chapters -> parser.loadImages("", chapters.first().sChapter).size },
                )

                is NovelParser -> runTest(
                    list = { found -> parser.loadBook(found.link, null).links },
                    open = null,
                )
            }
        }
    }

    /** Ping, or search → [list] of the first result → [open] of its first entry, showing each as it comes. */
    private suspend fun <T> runTest(
        list: suspend (ShowResponse) -> List<T>,
        open: (suspend (List<T>) -> Int)?,
    ) {
        if (testType == "ping") {
            pingResult = extension.ping()
            withContext(Dispatchers.Main) { pingResult() }
            return done()
        }
        val found = timed(searchResultData, ::searchResult, { it.size }) { extension.search(searchString) }
        if (found.isNullOrEmpty() || testType == "basic") return done()
        val entries = timed(episodeResultData, ::episodeResult, { it.size }) { list(found.first()) }
        if (entries.isNullOrEmpty() || open == null) return done()
        timed(serverResultData, ::serverResult, { it }) { open(entries) }
        done()
    }

    /** Null when [load] failed, shown like nothing found: a broken source is what this page is for. */
    private suspend fun <R : Any> timed(result: TestResult, show: () -> Unit, size: (R) -> Int, load: suspend () -> R): R? {
        val start = System.currentTimeMillis()
        val loaded = tryWithSuspend(snackbar = false) { load() }
        // 0 stands for not tested yet
        result.time = (System.currentTimeMillis() - start).toInt().coerceAtLeast(1)
        result.size = loaded?.let(size) ?: 0
        withContext(Dispatchers.Main) { show() }
        return loaded
    }

    private suspend fun done() {
        if (::binding.isInitialized.not()) return
        withContext(Dispatchers.Main) {
            binding.extensionLoading.isVisible = false
            isRunning = false
        }
    }

    private fun pingResult() {
        if (::binding.isInitialized.not()) return
        if (pingResult == null) {
            binding.pingResultText.isVisible = false
            return
        } else {
            binding.pingResultText.isVisible = true
        }
        binding.pingResultText.setTextColor(
            context.getThemeColor(androidx.appcompat.R.attr.colorPrimary)
        )
        val (code, time, message) = pingResult!!
        if (code == 200) {
            binding.pingResultText.text = context.getString(R.string.ping_success, time.toString())
            binding.pingResultText.setCompoundDrawablesWithIntrinsicBounds(
                R.drawable.ic_circle_check, 0, 0, 0
            )
            return
        }
        binding.pingResultText.text =
            context.getString(R.string.ping_error, code.toString(), message)
        binding.pingResultText.setCompoundDrawablesWithIntrinsicBounds(
            R.drawable.ic_circle_cancel, 0, 0, 0
        )
        binding.pingResultText.setTextColor(
            context.getThemeColor(androidx.appcompat.R.attr.colorError)
        )
    }

    private fun searchResult() {
        if (::binding.isInitialized) showResult(binding.searchResultText, searchResultData, R.string.title_search_test)
    }

    private fun episodeResult() {
        if (::binding.isInitialized.not()) return
        val title = when (extensionType) {
            "anime" -> R.string.episode_search_test
            "manga" -> R.string.chapter_search_test
            else -> R.string.book_search_test
        }
        showResult(binding.episodeResultText, episodeResultData, title)
    }

    private fun serverResult() {
        if (::binding.isInitialized.not()) return
        // novels have no servers, their result stays empty
        val title = if (extensionType == "anime") R.string.video_search_test else R.string.image_search_test
        showResult(binding.serverResultText, serverResultData, title)
    }

    @SuppressLint("SetTextI18n")
    private fun showResult(view: TextView, result: TestResult, title: Int) {
        view.isVisible = result.time != 0
        if (result.time == 0) return
        val found = result.size > 0
        val count = if (found) context.getString(R.string.results_found, result.size.toString())
        else context.getString(R.string.no_results_found)
        view.text = context.getString(title, count) + if (found) "\n${result.time}ms" else ""
        view.setCompoundDrawablesWithIntrinsicBounds(
            if (found) R.drawable.ic_circle_check else R.drawable.ic_circle_cancel, 0, 0, 0
        )
        view.setTextColor(
            context.getThemeColor(
                if (found) androidx.appcompat.R.attr.colorPrimary else androidx.appcompat.R.attr.colorError
            )
        )
    }

    data class TestResult(
        var size: Int = 0,
        var time: Int = 0,
    )
}