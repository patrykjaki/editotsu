package ani.dantotsu.settings

import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import ani.dantotsu.BottomSheetDialogFragment
import ani.dantotsu.R
import ani.dantotsu.cloudstream.CloudstreamExtensionManager
import ani.dantotsu.cloudstream.CloudstreamRepositoryManager
import ani.dantotsu.cloudstream.ExtensionPlatform
import ani.dantotsu.databinding.BottomSheetAddRepositoryBinding
import ani.dantotsu.databinding.ItemRepoBinding
import ani.dantotsu.parsers.ExtensionRepoMetaHelper
import ani.dantotsu.settings.rows.ChoiceOption
import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.snackString
import com.xwray.groupie.GroupieAdapter
import com.xwray.groupie.viewbinding.BindableItem
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** One repository URL in the Cloudstream repositories sheet. */
class CloudstreamRepoItem(
    val url: String,
    private val scope: CoroutineScope,
    private val onRemove: (String) -> Unit,
) : BindableItem<ItemRepoBinding>() {

    override fun getLayout() = R.layout.item_repo

    override fun initializeViewBinding(view: View): ItemRepoBinding = ItemRepoBinding.bind(view)

    override fun bind(viewBinding: ItemRepoBinding, position: Int) {
        viewBinding.root.tag = url
        val shown = ExtensionRepoMetaHelper.cleanShownUrl(ExtensionRepoMetaHelper.getRepoPageUrl(url) ?: url)
        viewBinding.repoNameTextView.text = shown.substringAfter('/')
        viewBinding.repoUrlTextView.text = shown
        viewBinding.repoMoreImageView.isVisible = false
        viewBinding.repoDeleteImageView.setOnClickListener { onRemove(url) }

        // Show the name the repository gives itself, when the manifest can be read.
        scope.launch {
            val repo = runCatching { CloudstreamRepositoryManager.parseRepository(url) }.getOrNull()
            val name = repo?.name?.takeIf { it.isNotBlank() }
            if (viewBinding.root.isAttachedToWindow && viewBinding.root.tag == url && name != null) {
                viewBinding.repoNameTextView.text = name
            }
        }
    }
}

/**
 * Cloudstream repository management: add a repo.json link or GitHub user/repo path, see the
 * added repositories and remove them. It is separate from the Aniyomi repositories sheet.
 */
class CloudstreamRepositoriesBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetAddRepositoryBinding? = null
    private val binding get() = _binding!!
    private val adapter = GroupieAdapter()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = BottomSheetAddRepositoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        binding.addRepositoryText.setText(R.string.cloudstream_repositories)
        binding.addRepositoryDescription.setText(R.string.cloudstream_repository_desc)
        binding.repositoryInput.hint = getString(R.string.cloudstream_repository_hint)
        // Cloudstream plugins are always private files; there is no package install toggle.
        binding.privateInstallRow.root.isVisible = false
        // None of our own repositories is for Cloudstream.
        binding.ownRepositoriesButton.ownRepositories.isVisible = false

        val baseBottomPadding = binding.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { v, insets ->
            val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars()).bottom
            v.updatePadding(bottom = baseBottomPadding + nav)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)

        binding.repositoriesRecyclerView.layoutManager =
            LinearLayoutManager(context, LinearLayoutManager.VERTICAL, false)
        binding.repositoriesRecyclerView.adapter = adapter
        binding.repositoriesRecyclerView.addItemDecoration(ExtensionCardDecoration())
        binding.repositoriesEmptyText.setText(R.string.cloudstream_no_repositories)

        binding.addButton.setOnClickListener { submit() }
        binding.repositoryInput.setOnEditorActionListener { _, action, _ ->
            if (action == EditorInfo.IME_ACTION_DONE) {
                submit()
                true
            } else {
                false
            }
        }

        loadRepositories()
    }

    private fun submit() {
        val input = binding.repositoryInput.text?.toString()?.trim().orEmpty()
        if (CloudstreamRepositoryManager.resolveUrl(input) == null) {
            binding.repositoryInputLayout.isErrorEnabled = true
            binding.repositoryInputLayout.error = getString(R.string.cloudstream_repository_invalid)
            return
        }
        AddRepositoryBottomSheet.addRepoWarning(binding.root.context) { if (_binding != null) add(input) }
    }

    private fun add(input: String) {
        viewLifecycleOwner.lifecycleScope.launch {
            val repo = CloudstreamRepositoryManager.addRepository(input)
            if (repo == null) {
                binding.repositoryInputLayout.isErrorEnabled = true
                binding.repositoryInputLayout.error = getString(R.string.cloudstream_repository_failed)
                return@launch
            }
            binding.repositoryInputLayout.isErrorEnabled = false
            binding.repositoryInput.setText("")
            snackString(getString(R.string.cloudstream_repository_added))
            loadRepositories()
            CloudstreamExtensionManager.requestRefresh()
        }
    }

    private fun loadRepositories() {
        val urls = CloudstreamRepositoryManager.repositories()
        adapter.clear()
        adapter.addAll(urls.map { CloudstreamRepoItem(it, viewLifecycleOwner.lifecycleScope, ::remove) })
        binding.currentRepositoriesText.isVisible = urls.isNotEmpty()
        binding.repositoriesEmptyText.isVisible = urls.isEmpty()
    }

    private fun remove(url: String) {
        val context = context ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            CloudstreamRepositoryManager.removeRepository(url)
            snackString(context.getString(R.string.cloudstream_repository_removed))
            loadRepositories()
            CloudstreamExtensionManager.requestRefresh()
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }
}

/** The platform switcher that the toolbar logo opens. */
object ExtensionPlatformPicker {

    fun show(context: Context, current: ExtensionPlatform, onPick: (ExtensionPlatform) -> Unit) {
        val options = ExtensionPlatform.entries.map { platform ->
            ChoiceOption(
                label = context.getString(
                    when (platform) {
                        ExtensionPlatform.ANIYOMI -> R.string.extensions_platform_aniyomi
                        ExtensionPlatform.CLOUDSTREAM -> R.string.extensions_platform_cloudstream
                    },
                ),
                icon = ContextCompat.getDrawable(
                    context,
                    when (platform) {
                        ExtensionPlatform.ANIYOMI -> R.drawable.ic_platform_aniyomi
                        ExtensionPlatform.CLOUDSTREAM -> R.drawable.ic_platform_cloudstream
                    },
                ),
            )
        }
        ChoiceSheet.single(
            context,
            context.getString(R.string.extensions_platform_switch),
            options,
            current.ordinal,
        ) { index ->
            ExtensionPlatform.entries.getOrNull(index)?.let(onPick)
        }
    }
}
