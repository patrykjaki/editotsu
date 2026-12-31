package ani.dantotsu.media.manga

import ani.dantotsu.media.MediaType
import ani.dantotsu.media.hideNothingFound
import ani.dantotsu.media.showNothingFound
import ani.dantotsu.media.attachSourceSheets
import ani.dantotsu.media.bindLanguages
import ani.dantotsu.media.showIn
import ani.dantotsu.media.subscribeBell
import ani.dantotsu.media.webViewTarget
import android.content.Intent
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import androidx.core.content.ContextCompat.getString
import androidx.core.content.ContextCompat.startActivity
import androidx.core.view.isGone
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.R
import ani.dantotsu.currActivity
import ani.dantotsu.databinding.ItemMediaSourceBinding
import ani.dantotsu.isOnline
import ani.dantotsu.loadImage
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.MediaNameAdapter
import ani.dantotsu.media.manga.mangareader.readOnce
import ani.dantotsu.media.SourceSearchDialogFragment
import ani.dantotsu.media.anime.handleProgress
import ani.dantotsu.openSettings
import ani.dantotsu.parsers.DynamicMangaParser
import ani.dantotsu.parsers.MangaReadSources
import ani.dantotsu.parsers.MangaSources
import ani.dantotsu.parsers.OfflineMangaParser
import ani.dantotsu.settings.FAQActivity
import ani.dantotsu.others.SkeletonView
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.launch


class MangaReadAdapter(
    private val media: Media,
    private val fragment: MangaReadFragment,
    private val mangaReadSources: MangaReadSources
) : RecyclerView.Adapter<MangaReadAdapter.ViewHolder>() {

    private var autoSelect = true
    var subscribe: MediaDetailsActivity.PopImageButton? = null
    private var _binding: ItemMediaSourceBinding? = null
    val hiddenScanlators = mutableListOf<String>()
    var scanlatorSelectionListener: ScanlatorSelectionListener? = null
    var options = listOf<String>()
        set(value) {
            field = value
            updateScanlatorDropdown()
        }

    private fun clearCustomValsForMedia(mediaId: String, suffix: String) {
        val customVals = PrefManager.getAllCustomValsForMedia("$mediaId$suffix")
        customVals.forEach { (key) ->
            PrefManager.removeCustomVal(key)
            Log.d("PrefManager", "Removed key: $key")
        }
    }


    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val bind =
            ItemMediaSourceBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        return ViewHolder(bind)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val binding = holder.binding
        _binding = binding
        binding.sourceTitle.setText(R.string.chaps)

        // Fuck u launch
        binding.sourceEmpty.faqbutton.setOnClickListener {
            val intent = Intent(fragment.requireContext(), FAQActivity::class.java)
            startActivity(fragment.requireContext(), intent, null)
        }

        // Wrong Title
        binding.sourceCard.mediaSourceSearch.setOnClickListener {
            SourceSearchDialogFragment().show(
                fragment.requireActivity().supportFragmentManager,
                null
            )
        }
        val offline = !isOnline(binding.root.context) || PrefManager.getVal(PrefName.OfflineMode)
        //for removing saved progress
        binding.sourceTitle.setOnLongClickListener {
            confirmClearChapterProgress()
            true
        }

        binding.sourceCard.mediaSourceNameContainer.isGone = offline
        binding.sourceCard.mediaSourceSearch.isGone = offline
        binding.sourceCard.mediaSourceTitle.isGone = offline
        // Source Selection
        var source =
            media.selected!!.sourceIndex.let { if (it >= mangaReadSources.names.size) 0 else it }
        setLanguageList(media.selected!!.langIndex, source)
        updateScanlatorDropdown()
        if (mangaReadSources.names.isNotEmpty() && source in 0 until mangaReadSources.names.size) {
            binding.sourceCard.mediaSource.setText(mangaReadSources.names[source])
            mangaReadSources[source].apply {
                showIn { _binding }
            }
        }
        hiddenScanlators.clear()
        media.selected?.scanlators?.let {
            hiddenScanlators.addAll(it)
        }
        val displayNames = mangaReadSources.names.filter { it != "Local" }
        binding.sourceCard.mediaSource.setAdapter(
            ArrayAdapter(
                fragment.requireContext(),
                R.layout.item_dropdown,
                displayNames
            )
        )
        ani.dantotsu.media.SourcePicker.attach(
            binding.sourceCard.mediaSourceNameContainer,
            binding.sourceCard.mediaSourceIcon,
            binding.sourceCard.mediaSource,
            fragment.getString(R.string.source),
            icon = { i ->
                mangaReadSources.names.indexOf(displayNames.getOrNull(i)).takeIf { it >= 0 }
                    ?.let { (mangaReadSources[it] as? DynamicMangaParser)?.extension?.icon }
            },
            onOpen = { autoSelect = false },
        )
        binding.sourceCard.mediaSourceTitle.isSelected = true
        binding.sourceCard.mediaSource.setOnItemClickListener { _, _, i, _ ->
            val actualIndex = mangaReadSources.names.indexOf(displayNames[i])
            fragment.onSourceChange(actualIndex).apply {
                showIn { _binding }
                source = actualIndex
                setLanguageList(media.selected!!.langIndex, actualIndex)
            }
            subscribeButton(false)
            // Invalidate if it's the last source
            val invalidate = actualIndex == mangaReadSources.names.size - 1
            fragment.loadChapters(actualIndex, invalidate)
        }

        binding.attachSourceSheets()
        binding.mediaSourceLanguage.setOnItemClickListener { _, _, i, _ ->
            // Check if 'extension' and 'selected' properties exist and are accessible
            (mangaReadSources[source] as? DynamicMangaParser)?.let { ext ->
                ext.sourceLanguage = i
                fragment.onLangChange(i, ext.saveName)
                fragment.onSourceChange(media.selected!!.sourceIndex).apply {
                    showIn { _binding }
                    setLanguageList(i, source)
                }
                subscribeButton(false)
                fragment.loadChapters(media.selected!!.sourceIndex, true)
            } ?: run {
            }
        }

        // Settings
        binding.sourceCard.mediaSourceSettings.setOnClickListener {
            (mangaReadSources[source] as? DynamicMangaParser)?.let { ext ->
                fragment.openSettings(ext.extension)
            }
        }

        // Grids
        subscribe = fragment.subscribeBell(binding.mediaSourceSubscribe, fragment.subscribed) {
            fragment.onNotificationPressed(it, binding.sourceCard.mediaSource.text.toString())
        }

        // Torrent button is anime-only (upstream hides it here too).

        binding.mediaNestedButton.setOnClickListener {
            val ctx = fragment.requireContext()
            ani.dantotsu.media.SourcePicker.showSourceOptionsDialog(
                context = ctx,
                inflater = fragment.layoutInflater,
                initialStyle = media.selected!!.recyclerStyle ?: PrefManager.getVal(PrefName.MangaDefaultView),
                initialReversed = media.selected!!.recyclerReversed,
                supportsGrid = false,
                isLocal = media.format == "LOCAL",
                multiDownloadLabel = fragment.getString(R.string.next_chapters),
                multiDownloadTitle = fragment.getString(R.string.download_chapters),
                multiDownloadMessage = fragment.getString(R.string.how_many_chapters),
                resetProgressLabel = getString(ctx, R.string.clear_stored_chapter),
                webViewTarget = {
                    if (mangaReadSources.names.isNotEmpty() && source in 0 until mangaReadSources.names.size) {
                        val sourceAHH = mangaReadSources[source] as? DynamicMangaParser
                        val sourceHttp = sourceAHH?.extension?.sources?.firstOrNull() as? HttpSource
                        sourceHttp?.let { webViewTarget(it.baseUrl) { it.headers } }
                    } else null
                },
                onResetProgress = { confirmClearChapterProgress() },
                onApplyLayout = { style, reversed -> fragment.onIconPressed(style, reversed) },
                onMultiDownload = { count -> fragment.multiDownload(count) },
                onRefresh = { fragment.loadChapters(source, true) },
            )
        }
        // Chapter Handling
        handleChapters()
    }

    fun subscribeButton(enabled: Boolean) {
        subscribe?.enabled(enabled)
    }

    // Chips
    fun updateChips(buckets: List<IntRange>, names: Array<String>, selected: Int = 0) {
        val binding = _binding
        if (binding != null) {
            ani.dantotsu.util.PaginationChipHelper.buildChips(
                context = fragment.requireContext(),
                chipGroup = binding.mediaSourceChipGroup,
                scrollView = binding.mediaWatchChipScroll,
                buckets = buckets,
                names = names,
                selected = selected,
                onChipClicked = { position, start, end ->
                    fragment.onChipClicked(position, start, end)
                }
            )
        }
    }

    fun clearChips() {
        _binding?.mediaSourceChipGroup?.removeAllViews()
    }

    private fun replayLast(chapters: Collection<MangaChapter>) {
        if (!fragment.continueEp || !fragment.resumeAsked) return
        val saved = PrefManager.getNullableCustomVal("${media.id}_current_chp", null, String::class.java)
        val last = MediaNameAdapter.findSaved(saved, chapters, { it.number }, MediaNameAdapter::findChapterNumber) ?: return
        fragment.continueEp = false
        fragment.onMangaChapterClick(last)
    }

    fun handleChapters() {

        val binding = _binding
        if (binding != null) {
            if (media.manga?.chapters != null && media.manga.chapters!!.isNotEmpty()) {
                binding.hideNothingFound()
                val filteredChapters = media.manga.chapters!!.filter { chapter ->
                    if (mangaReadSources[media.selected!!.sourceIndex] is OfflineMangaParser) {
                        true
                    } else {
                        chapter.value.scanlator !in hiddenScanlators
                    }
                }
                val anilistEp = (media.userProgress ?: 0).plus(1)
                val appEp = PrefManager.getNullableCustomVal(
                    "${media.id}_current_chp",
                    null,
                    String::class.java
                )?.let { MediaNameAdapter.findChapterNumber(it)?.toInt() ?: it.toIntOrNull() }
                    ?: PrefManager.getNullableCustomVal("${media.id}_current_chp_num", null, String::class.java)?.toIntOrNull()
                    ?: 1

                val maxAvailableChapter = filteredChapters.values.maxOfOrNull {
                    MediaNameAdapter.findChapterNumber(it.number) ?: 0f
                } ?: filteredChapters.size.toFloat()

                // If user progress already completed all available chapters, hide continue button
                if (media.userProgress != null && media.userProgress!!.toFloat() >= maxAvailableChapter && (media.userProgress ?: 0) >= appEp) {
                    binding.sourceContinue.visibility = View.GONE
                    binding.sourceProgressBar.visibility = View.GONE
                    replayLast(filteredChapters.values)
                    return
                }

                // One version of each chapter, from the group that was read last.
                val saved = PrefManager.getNullableCustomVal("${media.id}_current_chp", null, String::class.java)
                val toRead = filteredChapters.values.toList().let { all ->
                    all.readOnce(MediaNameAdapter.findSaved(saved, all, { it.number }, MediaNameAdapter::findChapterNumber))
                }
                val targetChpNum = (if (anilistEp > appEp) anilistEp else appEp).toFloat()

                var continueChap = toRead.find { ch ->
                    val num = MediaNameAdapter.findChapterNumber(ch.number)
                    num != null && (num == targetChpNum || num.toInt() == targetChpNum.toInt())
                } ?: toRead.elementAtOrNull(targetChpNum.toInt() - 1)

                if (continueChap != null) {
                    handleProgress(
                        binding.itemMediaProgressCont,
                        binding.itemMediaProgress,
                        binding.itemMediaProgressEmpty,
                        media.id,
                        continueChap.number
                    )
                    val progressWeight = (binding.itemMediaProgress.layoutParams as LinearLayout.LayoutParams).weight
                    if (progressWeight > 0.8f) {
                        val currIdx = toRead.indexOf(continueChap)
                        if (currIdx != -1 && currIdx + 1 < toRead.size) {
                            continueChap = toRead[currIdx + 1]
                            handleProgress(
                                binding.itemMediaProgressCont,
                                binding.itemMediaProgress,
                                binding.itemMediaProgressEmpty,
                                media.id,
                                continueChap.number
                            )
                        } else {
                            continueChap = null
                        }
                    }

                    if (continueChap != null) {
                        binding.sourceContinue.visibility = View.VISIBLE
                        binding.itemMediaImage.loadImage(media.banner ?: media.cover)
                        binding.mediaSourceContinueText.text =
                            binding.root.context.getString(
                                R.string.continue_chapter,
                                continueChap.number,
                                // many sources put the whole name in both
                                continueChap.title?.takeIf { it != continueChap.number }.orEmpty()
                            ).trim()
                        binding.sourceContinue.setOnClickListener {
                            fragment.onMangaChapterClick(continueChap)
                        }
                        if (fragment.continueEp) {
                            if ((binding.itemMediaProgress.layoutParams as LinearLayout.LayoutParams).weight < 0.8f) {
                                binding.sourceContinue.performClick()
                                fragment.continueEp = false
                            }
                        }
                    } else {
                        binding.sourceContinue.visibility = View.GONE
                        replayLast(filteredChapters.values)
                    }
                } else {
                    binding.sourceContinue.visibility = View.GONE
                    replayLast(filteredChapters.values)
                }

                binding.sourceProgressBar.visibility = View.GONE

            } else if (media.manga?.chapters != null) {
                // loaded and empty: the source has nothing for this title. Null is "still loading".
                binding.sourceContinue.visibility = View.GONE
                clearChips()
                binding.sourceProgressBar.visibility = View.GONE
                binding.showNothingFound(
                    MediaType.MANGA,
                    mangaReadSources.names,
                    mangaReadSources[media.selected!!.sourceIndex] is OfflineMangaParser,
                    mangaReadSources[media.selected!!.sourceIndex].searchFailed,
                )
                if (PrefManager.getVal(PrefName.SearchSources) && autoSelect) {
                    // indexes into mangaReadSources.names; the dropdown list leaves out "Local"
                    val nextIndex = ani.dantotsu.media.anime.selector.SourceSearchOrder
                        .next(mangaReadSources.names, media.selected!!.sourceIndex)
                    if (nextIndex != null) {
                        binding.sourceCard.mediaSource.setText(mangaReadSources.names[nextIndex], false)
                        fragment.onSourceChange(nextIndex).apply {
                            showIn { _binding }
                            setLanguageList(0, nextIndex)
                        }
                        subscribeButton(false)
                        // Invalidate if it's the last source
                        val invalidate = nextIndex == mangaReadSources.names.size - 1
                        fragment.loadChapters(nextIndex, invalidate)
                    }
                }
            } else {
                binding.sourceContinue.visibility = View.GONE
                binding.hideNothingFound()
                clearChips()
                binding.sourceProgressBar.setMode(
                    SkeletonView.chapters(media.selected!!.recyclerStyle ?: PrefManager.getVal(PrefName.MangaDefaultView))
                )
                binding.sourceProgressBar.visibility = View.VISIBLE
            }
        }
    }

    private fun confirmClearChapterProgress() {
        ani.dantotsu.media.SourcePicker.confirmClearLocalProgress(
            context = fragment.requireContext(),
            name = media.userPreferredName,
        ) {
            clearCustomValsForMedia("${media.id}", "_Chapter")
            clearCustomValsForMedia("${media.id}", "_Vol")
            ani.dantotsu.media.clearStoredProgress(media.id)
            snackString("Progress cleared")
        }
    }

    private fun setLanguageList(lang: Int, source: Int) {
        if (mangaReadSources is MangaSources) {
            val parser = mangaReadSources[source] as? DynamicMangaParser
            if (parser == null) {
                _binding?.bindLanguages(emptyList(), 0)
                return
            }
            parser.sourceLanguage = lang
            _binding?.bindLanguages(parser.extension.sources.map { it.lang to it.name }, lang)
        }
    }

    fun updateScanlatorDropdown() {
        val binding = _binding ?: return
        ani.dantotsu.media.SourcePicker.bindFilterDropdown(
            context = fragment.requireContext(),
            options = options,
            hiddenOptions = hiddenScanlators,
            label = currActivity()?.getString(R.string.scanlator),
            allText = currActivity()?.getString(R.string.all_scanlators) ?: "All scanlators",
            container = binding.mediaSourceScanlatorContainer,
            labelView = binding.mediaSourceScanlatorLabel,
            field = binding.mediaSourceScanlator,
        ) {
            fragment.onScanlatorChange(hiddenScanlators)
            scanlatorSelectionListener?.onScanlatorsSelected()
        }
    }

    override fun getItemCount(): Int = 1

    inner class ViewHolder(val binding: ItemMediaSourceBinding) :
        RecyclerView.ViewHolder(binding.root)
}

interface ScanlatorSelectionListener {
    fun onScanlatorsSelected()
}
