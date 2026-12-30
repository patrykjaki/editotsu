package ani.dantotsu.animethemes

import android.animation.ObjectAnimator
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.view.marginBottom
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.fragment.app.Fragment
import androidx.fragment.app.activityViewModels
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ani.dantotsu.R
import ani.dantotsu.databinding.FragmentMediaThemesBinding
import ani.dantotsu.databinding.ItemTitleTextBinding
import ani.dantotsu.databinding.ViewThemeFormatBinding
import ani.dantotsu.isOnline
import ani.dantotsu.media.Media
import ani.dantotsu.media.MediaDetailsActivity
import ani.dantotsu.media.MediaDetailsViewModel
import ani.dantotsu.setBaseline
import ani.dantotsu.settings.PlayerSettingsActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import io.noties.markwon.Markwon
import io.noties.markwon.SoftBreakAddsNewLinePlugin
import com.google.android.material.appbar.AppBarLayout
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.net.URLEncoder

/**
 * The Themes tab on anime details: AnimeThemes' openings and endings for the show.
 * While AnimeThemes answers (it can take 20-40 s) a spinner shows; when it does not
 * answer, a retry button; when it has nothing, AniList's opening/ending text.
 */
class MediaThemesFragment : Fragment(), ani.dantotsu.others.TabScrollable {
    override fun scrollToTop() {
        _binding?.themesScroll?.let { if (it.scrollY > 0) it.smoothScrollTo(0, 0) }
    }
    private var _binding: FragmentMediaThemesBinding? = null
    private val binding get() = _binding!!
    private val model: MediaDetailsViewModel by activityViewModels()
    private var job: Job? = null
    private var shownFor: Int? = null
    private var list: AnimeThemesList? = null
    private var downloads: ThemeDownloadControls? = null
    /** Video preferences the shown list was built with; see [onResume]. */
    private var shownPrefs: ThemePlaybackPreferences? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMediaThemesBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val activity = requireActivity() as MediaDetailsActivity
        val anchor = activity.binding.mediaBottomBarContainer ?: activity.binding.commentMessageContainer
        binding.themesScroll.setBaseline(anchor, includeSystemNavBar = anchor != activity.binding.mediaBottomBarContainer)
        val density = resources.displayMetrics.density
        val extraMiniPad = (84 * density).toInt()
        // The space from the bottom up to the navigation pill. The comment box above the pill comes and
        // goes in the same container, so the container's own height doesn't tell.
        val placeMiniBar = {
            // Posted: the page may be gone by the time this runs, so nothing here asks the fragment.
            _binding?.themeMiniBar?.root?.let { bar ->
                // on wide screens the pill stands at the side, outside this container
                val pillTop = activity.navBar.takeIf { it.parent === anchor }?.top ?: 0
                val space = anchor.height - pillTop + (8 * density).toInt()
                if (bar.marginBottom != space) {
                    bar.updateLayoutParams<ViewGroup.MarginLayoutParams> { bottomMargin = space }
                }
            }
        }
        val pillMoved = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> anchor.post { placeMiniBar() } }
        anchor.addOnLayoutChangeListener(pillMoved)
        anchor.post { placeMiniBar() }
        // This tab reaches below the screen by as much of the header as is still open, so the bar
        // moves up by that much: it stays above the navigation pill at every scroll position.
        val appBar = activity.binding.mediaAppBar
        val keepOnScreen = AppBarLayout.OnOffsetChangedListener { bar, offset ->
            _binding?.themeMiniBar?.root?.translationY = -(bar.totalScrollRange + offset).toFloat()
        }
        appBar.addOnOffsetChangedListener(keepOnScreen)
        viewLifecycleOwner.lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onDestroy(owner: LifecycleOwner) {
                appBar.removeOnOffsetChangedListener(keepOnScreen)
                anchor.removeOnLayoutChangeListener(pillMoved)
            }
        })
        ThemeMiniPlayerBar.bind(viewLifecycleOwner, binding.themeMiniBar) { visible ->
            val b = _binding ?: return@bind
            b.themesContent.updatePadding(
                bottom = if (visible) extraMiniPad else 0,
            )
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    ThemeFavourites.flow.collect { list?.refreshFavourites() }
                }
                launch {
                    ThemeAudioSession.state.collect { list?.updatePlayingState(it) }
                }
            }
        }
        model.scrolledToTop.observe(viewLifecycleOwner) { if (it) binding.themesScroll.scrollTo(0, 0) }
        model.getMedia().observe(viewLifecycleOwner) { media ->
            if (media?.anime != null && shownFor != media.id) {
                shownFor = media.id
                load(media, force = false)
            }
        }
    }

    private fun load(media: Media, force: Boolean) {
        job?.cancel()
        binding.themesLoading.isVisible = true
        binding.themesFailed.isVisible = false
        binding.themesContent.removeAllViews()
        list = null
        shownPrefs = null
        val offline = PrefManager.getVal<Boolean>(PrefName.OfflineMode) || !isOnline(requireContext())
        job = viewLifecycleOwner.lifecycleScope.launch {
            // The lookup runs in the repository's scope; leaving the tab only stops this wait.
            val result = AnimeThemes.repository.lookupShared(media.id, media.idMAL, forceRefresh = force).await()
            if (_binding == null) return@launch
            binding.themesLoading.isVisible = false
            val prefs = themePrefs()
            shownPrefs = prefs
            when (result) {
                is ThemesLookup.Found -> {
                    val choices = ThemeQueue.choices(result.data, prefs)
                        .map { ThemeQueue.withShow(it, media.id, media.userPreferredName, media.cover) }
                    if (choices.isEmpty()) showAniListText(media) else showList(media, choices)
                }
                ThemesLookup.NoMatch -> showAniListText(media)
                ThemesLookup.Failed -> {
                    binding.themesFailed.isVisible = true
                    binding.themesRetry.isVisible = true
                    binding.themesFailedText.setText(if (offline) R.string.anime_themes_offline else R.string.anime_themes_failed)
                    binding.themesRetry.setOnClickListener { load(media, force = true) }
                    // Something to read while AnimeThemes is down.
                    showAniListText(media)
                }
            }
        }
    }

    private fun showList(media: Media, choices: List<ThemeChoice>) {
        val shieldOn: Boolean = PrefManager.getVal(PrefName.HideEpisodeSpoilers)
        val shielded = { t: ThemeTrack -> ThemeQueue.shielded(shieldOn, t.episodes, media.userProgress) }
        val controls = ThemeDownloadControls(requireActivity() as androidx.appcompat.app.AppCompatActivity) { list?.refreshDownloads() }
        downloads = controls
        val themes = AnimeThemesList.inflate(
                binding.themesContent, choices, shielded,
                onPlay = { tapped, shown ->
                    val queue = ThemeQueue.playQueue(shown, tapped, shielded)
                    val startIdx = queue.indexOfFirst { it.themeId == tapped.themeId }.coerceAtLeast(0)
                    openThemesQueue(media, queue, startIdx)
                },
                onPlayAll = { queue -> openThemesQueue(media, queue, 0) },
                onSettings = { startActivity(Intent(requireContext(), PlayerSettingsActivity::class.java)) },
                downloads = controls,
            )
        list = themes
        themes.updatePlayingState(ThemeAudioSession.state.value)
        binding.themesContent.addView(themes.root)
        controls.refresh(themes.shownTracks())
    }

    private fun openThemesQueue(media: Media, queue: List<ThemeTrack>, startIndex: Int) {
        ThemeAudioSession.openQueue(
            context = requireContext(),
            tracks = queue,
            startIndex = startIndex,
            title = media.userPreferredName,
            sessionActivityIntent = Intent(requireContext(), MediaDetailsActivity::class.java)
                .putExtra("mediaId", media.id),
        )
    }

    /** AniList's own opening/ending lines, each linked to a YouTube search. */
    private suspend fun showAniListText(media: Media) {
        // these lines come from MyAnimeList, which may still be answering
        model.malInfo?.join()
        if (_binding == null) return
        val anime = media.anime ?: return
        val markwon = Markwon.builder(requireContext()).usePlugin(SoftBreakAddsNewLinePlugin.create()).build()

        fun makeLink(a: String): String {
            val first = a.indexOf('"').let { if (it != -1) it else return a } + 1
            val end = a.indexOf('"', first).let { if (it != -1) it else return a }
            val name = a.subSequence(first, end).toString()
            return "${a.subSequence(0, first)}" +
                "[$name](https://www.youtube.com/results?search_query=${URLEncoder.encode(name, "utf-8")})" +
                "${a.subSequence(end, a.length)}"
        }

        fun add(title: Int, lines: List<String>) {
            if (lines.isEmpty()) return
            val bind = ItemTitleTextBinding.inflate(layoutInflater, binding.themesContent, false)
            bind.itemTitle.setText(title)
            val text: TextView = bind.itemText
            text.setOnClickListener {
                ObjectAnimator.ofInt(text, "maxLines", if (text.maxLines == 4) 100 else 4)
                    .setDuration(if (text.maxLines == 4) 950 else 400).start()
            }
            markwon.setMarkdown(text, lines.joinToString("\n") { makeLink(it) })
            binding.themesContent.addView(bind.root)
        }
        val cleanedOp = cleanAniListThemeLines(anime.op)
        val cleanedEd = cleanAniListThemeLines(anime.ed)
        add(R.string.opening, cleanedOp)
        add(R.string.ending, cleanedEd)
        if (cleanedOp.isEmpty() && cleanedEd.isEmpty() && !binding.themesFailed.isVisible) {
            binding.themesFailed.isVisible = true
            binding.themesFailedText.setText(R.string.anime_themes_none)
            binding.themesRetry.isVisible = false
        }
    }

    override fun onResume() {
        super.onResume()
        // Theme video preferences may have changed in player settings: rebuild from the cache.
        val media = model.getMedia().value
        if (shownPrefs != null && shownPrefs != themePrefs() && media?.anime != null && media.id == shownFor) {
            load(media, force = false)
            return
        }
        // Audio only may have changed on the Themes screen.
        _binding?.themesContent?.findViewById<View>(R.id.themesFormat)?.let { ThemeFormatSwitch.show(ViewThemeFormatBinding.bind(it)) }
        // Downloads may have finished or been deleted on the Themes screen.
        list?.let { downloads?.refresh(it.shownTracks()) }
    }

    override fun onPause() {
        downloads?.stop()
        super.onPause()
    }

    override fun onDestroyView() {
        job?.cancel()
        downloads?.stop()
        list = null
        downloads = null
        shownPrefs = null
        // the next view is empty: the media observer must build it again
        shownFor = null
        _binding = null
        super.onDestroyView()
    }

    companion object {
        private val STREAMING_JUNK = Regex(
            """^(?:spotify|apple music|amazon music|youtube music|deezer|tidal|soundcloud|none|n/a|no (?:opening|ending) themes.*)(?:[\s,|/·•-]*(?:spotify|apple music|amazon music|youtube music|deezer|tidal|soundcloud))*$""",
            RegexOption.IGNORE_CASE,
        )

        /** Drops empty entries and scraped MAL streaming-service link noise ("Spotify Apple Music"). */
        internal fun cleanAniListThemeLines(lines: List<String>): List<String> =
            lines.map { it.trim() }.filter { line ->
                line.isNotEmpty() && !STREAMING_JUNK.matches(line)
            }

        fun themePrefs() = ThemePlaybackPreferences(
            resolution = ResolutionPref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredResolution)),
            source = SourcePref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredSource)),
            credits = CreditsPref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredCredits)),
            subtitles = SubtitlesPref.fromInt(PrefManager.getVal(PrefName.AnimeThemesPreferredSubtitles)),
        )
    }
}
