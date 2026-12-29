package ani.dantotsu.settings

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import ani.dantotsu.scrollUnderNavBar
import ani.dantotsu.R
import ani.dantotsu.cloudstream.CloudstreamExtensionManager
import ani.dantotsu.cloudstream.CloudstreamInstalledPlugin
import ani.dantotsu.cloudstream.CloudstreamPluginEntry
import ani.dantotsu.cloudstream.CloudstreamRepositoryManager
import ani.dantotsu.cloudstream.CloudstreamRow
import ani.dantotsu.databinding.FragmentExtensionsBinding
import ani.dantotsu.databinding.ItemExtensionBinding
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.snackString
import ani.dantotsu.util.customAlertDialog
import com.bumptech.glide.Glide
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Locale

/** Available Cloudstream plugins of the added repositories. */
class CloudstreamExtensionsFragment : Fragment(), SearchQueryHandler {

    private var _binding: FragmentExtensionsBinding? = null
    private val binding get() = _binding!!

    private var entries: List<CloudstreamPluginEntry> = emptyList()
    private var query = ""
    private val installing = HashSet<String>()
    private val adapter = AvailableAdapter()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentExtensionsBinding.inflate(inflater, container, false)
        binding.allExtensionsRecyclerView.scrollUnderNavBar()
        binding.allExtensionsRecyclerView.layoutManager = SafeLinearLayoutManager(requireContext())
        binding.allExtensionsRecyclerView.addItemDecoration(ExtensionCardDecoration())
        binding.allExtensionsRecyclerView.adapter = adapter
        adapter.onInstall = ::install
        load()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                CloudstreamExtensionManager.refreshTicks.collect { load() }
            }
        }
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                CloudstreamExtensionManager.installed.collect { applyFilter() }
            }
        }
        return binding.root
    }

    private fun load() {
        viewLifecycleOwner.lifecycleScope.launch {
            val loaded = runCatching { CloudstreamExtensionManager.available() }
                .getOrElse {
                    if (it is CancellationException) throw it
                    snackString(requireContext().getString(R.string.cloudstream_repository_failed))
                    emptyList()
                }
            entries = loaded
            applyFilter()
        }
    }

    private fun applyFilter() {
        if (_binding == null) return
        val text = query.lowercase(Locale.ROOT)
        val installed = CloudstreamExtensionManager.installed.value
        val filtered = entries.filter { entry -> installed.none(entry::isFor) }.filter {
            text.isEmpty() || it.plugin.name.lowercase(Locale.ROOT).contains(text) ||
                it.repositoryName.lowercase(Locale.ROOT).contains(text)
        }
        adapter.submitList(filtered)
        ExtensionEmptyState.onCloudstreamList(
            views = ExtensionEmptyState.Views(
                root = binding.extensionsEmpty,
                icon = binding.extensionsEmptyIcon,
                text = binding.extensionsEmptyText,
                subtitle = binding.extensionsEmptySubtitle,
                action = binding.extensionsEmptyAction,
            ),
            itemCount = filtered.size,
            query = query,
            installedPage = false,
            hasRepos = CloudstreamRepositoryManager.repositories().isNotEmpty(),
        )
    }

    private fun install(entry: CloudstreamPluginEntry) {
        val context = context ?: return
        if (!installing.add(entry.key)) return
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { CloudstreamExtensionManager.install(entry) }
                .also { installing -= entry.key }
                .onSuccess {
                    snackString(context.getString(R.string.cloudstream_installed_success, CloudstreamRow.name(it.name)))
                    adapter.notifyDataSetChanged()
                    CloudstreamExtensionManager.requestRefresh()
                }
                .onFailure {
                    if (it is CancellationException) throw it
                    snackString(CloudstreamRow.installFailed(context, entry.plugin.name, it))
                }
        }
    }

    override fun updateContentBasedOnQuery(query: String?) {
        this.query = query?.trim().orEmpty()
        applyFilter()
    }

    override fun notifyDataChanged() {
        load()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private inner class AvailableAdapter :
        ListAdapter<CloudstreamPluginEntry, AvailableAdapter.Holder>(DIFF) {

        var onInstall: ((CloudstreamPluginEntry) -> Unit)? = null

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemExtensionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val entry = getItem(position)
            val plugin = entry.plugin
            holder.b.showPlugin(plugin.name, plugin.version, plugin.language, plugin.iconUrl)
            holder.b.deleteTextView.isVisible = false
            holder.b.settingsImageView.isVisible = false
            holder.b.updateTextView.isVisible = true
            holder.b.updateTextView.setImageResource(R.drawable.ic_download_24)
            holder.b.updateTextView.setOnClickListener { onInstall?.invoke(entry) }
        }

        inner class Holder(val b: ItemExtensionBinding) :
            RecyclerView.ViewHolder(b.root)
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<CloudstreamPluginEntry>() {
            override fun areItemsTheSame(a: CloudstreamPluginEntry, b: CloudstreamPluginEntry) =
                a.key == b.key

            override fun areContentsTheSame(a: CloudstreamPluginEntry, b: CloudstreamPluginEntry) =
                a == b
        }
    }
}

/** The Cloudstream plugins installed on this device. */
class CloudstreamInstalledFragment : Fragment(), SearchQueryHandler {

    private var _binding: FragmentExtensionsBinding? = null
    private val binding get() = _binding!!

    private var installed: List<CloudstreamInstalledPlugin> = emptyList()
    private var query = ""
    private val adapter = InstalledAdapter()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentExtensionsBinding.inflate(inflater, container, false)
        binding.allExtensionsRecyclerView.scrollUnderNavBar()
        binding.allExtensionsRecyclerView.layoutManager = SafeLinearLayoutManager(requireContext())
        binding.allExtensionsRecyclerView.addItemDecoration(ExtensionCardDecoration())
        binding.allExtensionsRecyclerView.adapter = adapter
        adapter.onRemove = ::remove
        adapter.onUpdate = ::update
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                CloudstreamExtensionManager.installed
                    .combine(CloudstreamExtensionManager.available) { list, offered ->
                        list to list.filter { plugin -> offered.any { it.updates(plugin) } }.map { it.key }.toSet()
                    }
                    .collect { (list, updates) ->
                        installed = list
                        adapter.updates = updates
                        applyFilter()
                        (activity as? ExtensionsActivity)?.showCloudstreamInstalled(list.size)
                    }
            }
        }
        return binding.root
    }

    private fun applyFilter() {
        if (_binding == null) return
        val text = query.lowercase(Locale.ROOT)
        val filtered = if (text.isEmpty()) installed else installed.filter {
            it.name.lowercase(Locale.ROOT).contains(text)
        }
        adapter.submitList(filtered)
        ExtensionEmptyState.onCloudstreamList(
            views = ExtensionEmptyState.Views(
                root = binding.extensionsEmpty,
                icon = binding.extensionsEmptyIcon,
                text = binding.extensionsEmptyText,
                subtitle = binding.extensionsEmptySubtitle,
                action = binding.extensionsEmptyAction,
            ),
            itemCount = filtered.size,
            query = query,
            installedPage = true,
            hasRepos = true,
        )
    }

    private fun remove(plugin: CloudstreamInstalledPlugin) {
        requireContext().customAlertDialog().apply {
            setTitle(CloudstreamRow.name(plugin.name))
            setMessage(requireContext().getString(R.string.cloudstream_uninstall_confirm, CloudstreamRow.name(plugin.name)))
            setPosButton(R.string.cloudstream_uninstall) {
                viewLifecycleOwner.lifecycleScope.launch {
                    runCatching { CloudstreamExtensionManager.uninstall(plugin) }
                        .onSuccess {
                            snackString(
                                requireContext().getString(
                                    R.string.cloudstream_uninstalled_success, CloudstreamRow.name(plugin.name),
                                ),
                            )
                        }
                }
            }
            setNegButton(R.string.cancel)
            show()
        }
    }

    private fun update(plugin: CloudstreamInstalledPlugin) {
        viewLifecycleOwner.lifecycleScope.launch {
            runCatching { CloudstreamExtensionManager.update(plugin) }
                .onSuccess {
                    snackString(requireContext().getString(R.string.cloudstream_installed_success, CloudstreamRow.name(it.name)))
                }
                .onFailure {
                    if (it is CancellationException) throw it
                    snackString(CloudstreamRow.installFailed(requireContext(), plugin.name, it))
                }
        }
    }

    override fun updateContentBasedOnQuery(query: String?) {
        this.query = query?.trim().orEmpty()
        applyFilter()
    }

    override fun notifyDataChanged() {
        applyFilter()
    }

    override fun onDestroyView() {
        super.onDestroyView()
        _binding = null
    }

    private inner class InstalledAdapter :
        ListAdapter<CloudstreamInstalledPlugin, InstalledAdapter.Holder>(DIFF) {

        var onRemove: ((CloudstreamInstalledPlugin) -> Unit)? = null
        var onUpdate: ((CloudstreamInstalledPlugin) -> Unit)? = null

        /** Keys of the plugins whose repository offers something newer. */
        var updates: Set<String> = emptySet()
            set(value) {
                if (field == value) return
                field = value
                notifyDataSetChanged()
            }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder =
            Holder(ItemExtensionBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val plugin = getItem(position)
            holder.b.showPlugin(plugin.name, plugin.version, plugin.language, plugin.iconUrl)
            holder.b.settingsImageView.isVisible = false
            holder.b.updateTextView.isVisible = plugin.key in updates
            holder.b.updateTextView.setOnClickListener { onUpdate?.invoke(plugin) }
            holder.b.deleteTextView.isVisible = true
            holder.b.deleteTextView.setOnClickListener { onRemove?.invoke(plugin) }
        }

        inner class Holder(val b: ItemExtensionBinding) :
            RecyclerView.ViewHolder(b.root)
    }

    private companion object {
        val DIFF = object : DiffUtil.ItemCallback<CloudstreamInstalledPlugin>() {
            override fun areItemsTheSame(
                a: CloudstreamInstalledPlugin,
                b: CloudstreamInstalledPlugin,
            ) = a.filePath == b.filePath

            override fun areContentsTheSame(
                a: CloudstreamInstalledPlugin,
                b: CloudstreamInstalledPlugin,
            ) = a == b
        }
    }
}

private fun ItemExtensionBinding.showPlugin(name: String, version: Int, language: String?, iconUrl: String?) {
    extensionNameTextView.text = CloudstreamRow.name(name)
    extensionVersionTextView.text = ExtensionRowText.versionLine(
        lang = language?.takeIf { it.isNotBlank() }?.let(LanguageMapper::getLanguageName).orEmpty(),
        version = "v$version", nsfw = false, repo = null,
    )
    Glide.with(extensionIconImageView).load(CloudstreamRow.iconUrl(iconUrl))
        .placeholder(R.drawable.ic_extension).error(R.drawable.ic_extension).into(extensionIconImageView)
}
