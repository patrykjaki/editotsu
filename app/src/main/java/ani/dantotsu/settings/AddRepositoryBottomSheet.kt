package ani.dantotsu.settings

import android.content.Context
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.databinding.BottomSheetAddRepositoryBinding
import ani.dantotsu.databinding.ItemRepoBinding
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.ExtensionRepoMeta
import ani.dantotsu.parsers.ExtensionRepoMetaHelper
import ani.dantotsu.parsers.novel.NovelExtensionManager
import ani.dantotsu.settings.rows.SettingsCards
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.customAlertDialog
import ani.dantotsu.util.menuAt
import com.xwray.groupie.GroupieAdapter
import com.xwray.groupie.viewbinding.BindableItem
import eu.kanade.tachiyomi.extension.anime.AnimeExtensionManager
import eu.kanade.tachiyomi.extension.manga.MangaExtensionManager
import eu.kanade.tachiyomi.util.system.openInBrowser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

class RepoItem(
    val url: String,
    private val mediaType: MediaType,
    val onRemove: (String, MediaType) -> Unit
) : BindableItem<ItemRepoBinding>() {
    override fun getLayout() = R.layout.item_repo

    override fun bind(viewBinding: ItemRepoBinding, position: Int) {
        // Upstream 4b8d09be: show cached meta immediately, refresh in background.
        viewBinding.root.tag = url
        val initialMeta = ExtensionRepoMetaHelper.getCachedMeta(url)
        bindMeta(viewBinding, initialMeta)

        val scope = viewBinding.root.findViewTreeLifecycleOwner()?.lifecycleScope
            ?: CoroutineScope(Dispatchers.Main)
        scope.launch(Dispatchers.Main) {
            val meta = withContext(Dispatchers.IO) {
                ExtensionRepoMetaHelper.getMeta(url)
            }
            if (viewBinding.root.isAttachedToWindow && viewBinding.root.tag == url) {
                bindMeta(viewBinding, meta)
            }
        }

        viewBinding.repoDeleteImageView.setOnClickListener {
            onRemove(url, mediaType)
        }
    }

    private fun bindMeta(viewBinding: ItemRepoBinding, meta: ExtensionRepoMeta?) {
        val context = viewBinding.root.context
        val cleanUrl = ExtensionRepoMetaHelper.cleanShownUrl(url)
        val name = meta?.name?.takeIf { it.isNotBlank() }
            ?: meta?.shortName?.takeIf { it.isNotBlank() }
            ?: cleanUrl

        val repoPageUrl = ExtensionRepoMetaHelper.getRepoPageUrl(url, meta)
        val displayUrl = repoPageUrl?.removePrefix("https://")?.removePrefix("http://") ?: cleanUrl

        viewBinding.repoNameTextView.text = name
        viewBinding.repoUrlTextView.text = displayUrl

        val openRepoPage: (View) -> Unit = {
            val target = repoPageUrl ?: meta?.website?.takeIf { it.isNotBlank() }
            if (target != null) {
                context.openInBrowser(target)
            }
        }

        if (repoPageUrl != null || (meta?.website?.isNotBlank() == true)) {
            viewBinding.repoNameTextView.setOnClickListener(openRepoPage)
            viewBinding.repoUrlTextView.setOnClickListener(openRepoPage)
        } else {
            viewBinding.repoNameTextView.setOnClickListener(null)
            viewBinding.repoUrlTextView.setOnClickListener(null)
        }

        // the links a repository lists about itself, behind one button so the name and
        // address keep the row's width
        val links = mutableListOf<Pair<Int, () -> Unit>>()
        val websiteUrl = meta?.website?.takeIf { it.isNotBlank() }
        if (repoPageUrl != null) {
            // only a GitHub project page is called GitHub; other hosts are "website"
            val label = if (ExtensionRepoMetaHelper.classifyRepoPageUrl(repoPageUrl) ==
                ExtensionRepoMetaHelper.RepoLinkKind.GITHUB
            ) R.string.repo_open_github else R.string.repo_open_website
            links += label to { context.openInBrowser(repoPageUrl) }
        }
        if (websiteUrl != null && websiteUrl != repoPageUrl && websiteUrl != "$repoPageUrl/") {
            links += R.string.repo_open_website to { context.openInBrowser(websiteUrl) }
        }
        meta?.discord?.takeIf { it.isNotBlank() }?.let { discordUrl ->
            links += R.string.repo_open_discord to { context.openInBrowser(discordUrl) }
        }
        links += R.string.repo_copy_link to { copyToClipboard(url, true) }
        viewBinding.repoMoreImageView.setOnClickListener { anchor ->
            menuAt(anchor).apply {
                links.forEachIndexed { i, (label, _) -> menu.add(0, i, i, label) }
                setOnMenuItemClickListener { item -> links[item.itemId].second(); true }
            }.show()
        }
    }

    override fun initializeViewBinding(view: View): ItemRepoBinding {
        return ItemRepoBinding.bind(view)
    }
}

class AddRepositoryBottomSheet : BottomSheetDialogFragment() {
    private var _binding: BottomSheetAddRepositoryBinding? = null
    private val binding get() = _binding!!
    private var mediaType: MediaType = MediaType.ANIME
    private var onRepositoryAdded: ((String, MediaType) -> Unit)? = null
    private var repositories: MutableList<String> = mutableListOf()
    private var onRepositoryRemoved: ((String, MediaType) -> Unit)? = null
    private var adapter: GroupieAdapter = GroupieAdapter()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        _binding = BottomSheetAddRepositoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.addRepositoryText.setText(
            when (mediaType) {
                MediaType.ANIME -> R.string.anime_add_repository
                MediaType.MANGA -> R.string.manga_add_repository
                MediaType.NOVEL -> R.string.novel_add_repository
            }
        )

        val baseBottomPadding = binding.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = baseBottomPadding + nav)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        binding.repositoriesRecyclerView.adapter = adapter
        binding.repositoriesRecyclerView.layoutManager = LinearLayoutManager(
            context,
            LinearLayoutManager.VERTICAL,
            false
        )
        adapter.addAll(repositories.map { RepoItem(it, mediaType, ::onRepositoryRemoved) })
        binding.repositoriesRecyclerView.addItemDecoration(ExtensionCardDecoration())
        updateRepoSectionVisibility()
        setupPrivateInstallToggle()

        binding.repositoryInput.hint = getString(R.string.add_repository_hint)
        binding.repositoryInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                if (binding.repositoryInputLayout.error != null) {
                    binding.repositoryInputLayout.error = null
                    binding.repositoryInputLayout.isErrorEnabled = false
                }
            }
            override fun afterTextChanged(s: Editable?) = Unit
        })

        binding.addButton.setOnClickListener {
            val input = binding.repositoryInput.text?.toString()?.trim().orEmpty()
            val error = isValidUrl(input)
            if (error == null) {
                acceptUrl(input)
            } else {
                binding.repositoryInputLayout.isErrorEnabled = true
                binding.repositoryInputLayout.error = error
            }
        }

        binding.repositoryInput.setOnEditorActionListener { textView, action, keyEvent ->
            if (action == EditorInfo.IME_ACTION_DONE ||
                (keyEvent?.action == KeyEvent.ACTION_UP && keyEvent.keyCode == KeyEvent.KEYCODE_ENTER)
            ) {
                val url = textView.text.toString().trim()
                if (url.isNotBlank()) {
                    val error = isValidUrl(url)
                    if (error == null) {
                        acceptUrl(url)
                        return@setOnEditorActionListener true
                    } else {
                        binding.repositoryInputLayout.isErrorEnabled = true
                        binding.repositoryInputLayout.error = error
                    }
                }
            }
            false
        }
    }

    /**
     * The install-mode switch for anime and manga extensions, drawn with the same row as the
     * "NSFW extensions" setting: same Material switch, type, spacing and animation, on a card
     * like the repository rows. Hidden for novels.
     */
    private fun setupPrivateInstallToggle() {
        val row = binding.privateInstallRow
        val titleRes = when (mediaType) {
            MediaType.ANIME -> R.string.install_anime_extensions_privately
            MediaType.MANGA -> R.string.install_manga_extensions_privately
            MediaType.NOVEL -> null
        }
        val summaryRes = when (mediaType) {
            MediaType.ANIME -> R.string.install_anime_extensions_privately_desc
            MediaType.MANGA -> R.string.install_manga_extensions_privately_desc
            MediaType.NOVEL -> null
        }
        val pref = when (mediaType) {
            MediaType.ANIME -> PrefName.InstallAnimeExtensionsPrivately
            MediaType.MANGA -> PrefName.InstallMangaExtensionsPrivately
            MediaType.NOVEL -> null
        }
        row.root.isVisible = titleRes != null && summaryRes != null && pref != null
        if (titleRes == null || summaryRes == null || pref == null) return

        // Same card and ripple as the settings screens; the sheet already has the side inset.
        SettingsCards.apply(row.root, first = true, last = true, topMarginDp = PRIVATE_TOGGLE_TOP_DP)
        (row.root.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
            params.marginStart = 0
            params.marginEnd = 0
            row.root.layoutParams = params
        }

        row.rowIcon.isVisible = false
        row.rowTitle.setText(titleRes)
        row.rowSummary.text = getString(summaryRes)
        row.rowSwitch.isVisible = true
        row.rowSwitch.isChecked = PrefManager.getVal(pref)
        row.root.setOnClickListener {
            val checked = !row.rowSwitch.isChecked
            row.rowSwitch.isChecked = checked
            PrefManager.setVal(pref, checked)
            row.root.sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_CLICKED)
        }
        ViewCompat.setAccessibilityDelegate(row.root, object : AccessibilityDelegateCompat() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfoCompat) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = android.widget.Switch::class.java.name
                info.isCheckable = true
                info.isChecked = row.rowSwitch.isChecked
            }
        })
    }

    private fun updateRepoSectionVisibility() {
        val hasRepos = repositories.isNotEmpty()
        _binding?.currentRepositoriesText?.isVisible = hasRepos
        _binding?.repositoriesEmptyText?.isVisible = !hasRepos
        _binding?.ownRepositoriesButton?.ownRepositories?.let {
            it.isVisible = !hasRepos && mediaType == MediaType.ANIME
            it.setOnClickListener { _ -> openOwnRepositories(it.context) }
        }
    }

    private fun acceptUrl(url: String) {
        val finalUrl = getRepoUrl(url)
        context?.let { context ->
            addRepoWarning(context) {
                onRepositoryAdded?.invoke(finalUrl, mediaType)
                dismiss()
            }
        }
    }

    private fun isValidUrl(input: String): String? = Companion.isValidUrl(input, mediaType)

    private fun getRepoUrl(input: String): String = Companion.getRepoUrl(input)

    private fun onRepositoryRemoved(url: String, mediaType: MediaType) {
        onRepositoryRemoved?.invoke(url, mediaType)
        repositories.remove(url)
        adapter.update(repositories.map { RepoItem(it, mediaType, ::onRepositoryRemoved) })
        updateRepoSectionVisibility()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    companion object {
        private const val PRIVATE_TOGGLE_TOP_DP = 16

        /** The GitHub account Editotsu is published from. */
        fun ownAccount(context: Context): String = context.getString(R.string.repo).substringBefore('/')

        fun ownRepositoryAdded(context: Context): Boolean {
            val account = ownAccount(context)
            return PrefManager.getVal<Set<String>>(PrefName.AnimeExtensionRepos)
                .any { ExtensionRowText.isFromAccount(it, account) }
        }

        fun openOwnRepositories(context: Context) =
            context.openInBrowser("https://github.com/${ownAccount(context)}?tab=repositories")

        fun isValidUrl(input: String, mediaType: MediaType): String? {
            val trimmed = input.trim()
            if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
                if (mediaType == MediaType.NOVEL) {
                    if (!trimmed.removeSuffix("/").endsWith(".json", ignoreCase = true)) {
                        return "URL must end with a .json file"
                    }
                } else {
                    val clean = trimmed.removeSuffix("/")
                    if (!clean.endsWith("index.min.json", ignoreCase = true) &&
                        !clean.endsWith("repo.json", ignoreCase = true) &&
                        !clean.endsWith("index.json", ignoreCase = true) &&
                        !clean.endsWith("index.pb", ignoreCase = true)
                    ) {
                        return "URL must end with repo.json or index.json or index.min.json or index.pb"
                    }
                }
                return null
            }

            val parts = trimmed.split("/")
            if (parts.size !in 2..3) {
                return "Must be a full URL or in format: username/repo[/branch]"
            }

            val username = parts[0]
            val repo = parts[1]
            val branch = if (parts.size == 3) parts[2] else "repo"

            if (username.isBlank() || repo.isBlank()) {
                return "Username and repository name cannot be empty"
            }
            if (parts.size == 3 && branch.isBlank()) {
                return "Branch name cannot be empty"
            }
            if (parts.any { p -> p.any { it.isWhitespace() } }) {
                return "Repository path cannot contain spaces"
            }

            return null
        }

        fun getRepoUrl(input: String): String {
            val trimmed = input.trim()
            if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
                val cleaned = trimmed.removeSuffix("/")
                return if (cleaned.contains("github.com", ignoreCase = true) && cleaned.contains("/blob/")) {
                    cleaned.replace(Regex("(?i)github\\.com"), "raw.githubusercontent.com")
                        .replaceFirst("/blob/", "/")
                } else {
                    cleaned
                }
            }

            val parts = trimmed.split("/")
            val username = parts[0]
            val repo = parts[1]
            val branch = if (parts.size == 3) parts[2] else "repo"

            return "https://raw.githubusercontent.com/$username/$repo/$branch/repo.json"
        }

        /** [address] is shown when it came from a link: then the person hasn't seen it yet. */
        fun addRepoWarning(context: Context, address: String? = null, onRepositoryAdded: () -> Unit) {
            val warning = context.getString(R.string.add_repository_warning)
            context.customAlertDialog()
                .setTitle(R.string.add_repository_question)
                .setMessage(if (address == null) warning else "$address\n\n$warning")
                .setPosButton(R.string.add) {
                    onRepositoryAdded.invoke()
                }
                .setNegButton(R.string.cancel) { }
                .show()
        }

        internal fun prefFor(mediaType: MediaType): PrefName = when (mediaType) {
            MediaType.ANIME -> PrefName.AnimeExtensionRepos
            MediaType.MANGA -> PrefName.MangaExtensionRepos
            MediaType.NOVEL -> PrefName.NovelExtensionRepos
        }

        fun hasRepo(url: String, mediaType: MediaType): Boolean =
            PrefManager.getVal<Set<String>>(prefFor(mediaType)).contains(url)

        fun addRepo(input: String, mediaType: MediaType) {
            val validLink = getRepoUrl(input)
            val pref = prefFor(mediaType)
            val updated = PrefManager.getVal<Set<String>>(pref).plus(validLink)
            PrefManager.setVal(pref, updated)
            CoroutineScope(Dispatchers.IO).launch {
                ExtensionRepoMetaHelper.getMeta(validLink)
                when (mediaType) {
                    MediaType.ANIME -> Injekt.get<AnimeExtensionManager>().findAvailableExtensions()
                    MediaType.MANGA -> Injekt.get<MangaExtensionManager>().findAvailableExtensions()
                    MediaType.NOVEL -> Injekt.get<NovelExtensionManager>().findAvailableExtensions()
                }
            }
        }

        fun removeRepo(input: String, mediaType: MediaType) {
            val pref = prefFor(mediaType)
            val updated = PrefManager.getVal<Set<String>>(pref).minus(input)
            PrefManager.setVal(pref, updated)
            CoroutineScope(Dispatchers.IO).launch {
                when (mediaType) {
                    MediaType.ANIME -> Injekt.get<AnimeExtensionManager>().findAvailableExtensions()
                    MediaType.MANGA -> Injekt.get<MangaExtensionManager>().findAvailableExtensions()
                    MediaType.NOVEL -> Injekt.get<NovelExtensionManager>().findAvailableExtensions()
                }
            }
        }

        fun newInstance(
            mediaType: MediaType,
            repositories: List<String>,
            onRepositoryAdded: (String, MediaType) -> Unit,
            onRepositoryRemoved: (String, MediaType) -> Unit
        ): AddRepositoryBottomSheet {
            return AddRepositoryBottomSheet().apply {
                this.mediaType = mediaType
                this.repositories.addAll(repositories)
                this.onRepositoryAdded = onRepositoryAdded
                this.onRepositoryRemoved = onRepositoryRemoved
            }
        }
    }
}
