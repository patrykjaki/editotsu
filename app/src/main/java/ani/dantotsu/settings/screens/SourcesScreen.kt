package ani.dantotsu.settings.screens

import ani.dantotsu.settings.rows.ChoiceSheet
import ani.dantotsu.settings.rows.ChoiceOption
import android.content.Intent
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.lifecycle.lifecycleScope
import ani.dantotsu.R
import ani.dantotsu.copyToClipboard
import ani.dantotsu.currContext
import ani.dantotsu.databinding.DialogUserAgentBinding
import ani.dantotsu.databinding.ItemRepositoryBinding
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.ParserTestActivity
import ani.dantotsu.settings.AddRepositoryBottomSheet
import ani.dantotsu.settings.RepositoryAddress
import ani.dantotsu.settings.ProxyDialogFragment
import ani.dantotsu.settings.SettingsGroupActivity
import ani.dantotsu.settings.data.ProcessRestart
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.RowView
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.SettingsScreenActivity
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.toast
import ani.dantotsu.util.customAlertDialog
import eu.kanade.domain.base.BasePreferences
import tachiyomi.core.util.lang.launchIO
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Settings > Sources: extensions and repositories, torrents, network. */
object SourcesScreen : SettingsScreen("sources", R.string.settings_sources, R.drawable.ic_extension, R.string.settings_sources_desc) {

    override val activity get() = SettingsGroupActivity::class.java

    private val shared = ConnectionRows(object : ConnectionRows.Steps {
        override fun ownRepositoryAdded() = currContext()?.let { AddRepositoryBottomSheet.ownRepositoryAdded(it) } ?: false

        override fun openOwnRepositories(host: SettingsHost) = AddRepositoryBottomSheet.openOwnRepositories(host.activity)

        override fun turnTorrents(host: SettingsHost, on: Boolean) {
            host.activity.lifecycleScope.launchIO { ani.dantotsu.torrent.TorrentSwitch.set(on) }
            // Turning torrents on alone finds nothing, a source is needed too.
            if (on && !ownRepositoryAdded()) host.activity.customAlertDialog().apply {
                setTitle(R.string.torrents_on_title)
                setMessage(R.string.torrents_on_message)
                setPosButton(R.string.open_github) { openOwnRepositories(host) }
                setNegButton(R.string.not_now)
                show()
            }
        }

        override fun playMagnet(host: SettingsHost) =
            ani.dantotsu.torrent.ManualTorrentBottomSheet.newInstance().show(host.activity.supportFragmentManager, "ManualTorrentBottomSheet")

        override fun editNumber(host: SettingsHost, row: RowView, number: ConnectionRows.Number) {
            SourcesScreen.editNumber(host, row, number)
        }

        override fun editUserAgent(host: SettingsHost) {
            SourcesScreen.editUserAgent(host)
        }

        override fun setUpProxy(host: SettingsHost) = ProxyDialogFragment().show(host.activity.supportFragmentManager, "dialog")

        override fun restart(host: SettingsHost) = restartProcess(host)
    })

    override fun sections() = listOf(
        Section(R.string.settings_section_extensions, listOf(
            repoRow(MediaType.ANIME, R.string.anime_add_repository),
            repoRow(MediaType.MANGA, R.string.manga_add_repository),
            repoRow(MediaType.NOVEL, R.string.novel_add_repository),
            switchRow(PrefName.NSFWExtension, R.string.NSFWExtention, R.string.NSFWExtention_desc, R.drawable.ic_round_nsfw_24),
            switchRow(PrefName.SkipExtensionIcons, R.string.skip_loading_extension_icons,
                null, R.drawable.ic_round_no_icon_24),
            switchRow(PrefName.SearchSources, R.string.search_source_list, R.string.search_source_list_desc,
                R.drawable.ic_round_search_sources_24),
            actionRow("extension_installer", R.string.extension_installer, icon = R.drawable.ic_round_new_releases_24,
                advanced = true,
                current = { Injekt.get<BasePreferences>().extensionInstaller().get().titleResId },
                onClick = { host, _ -> pickInstaller(host) }),
            actionRow("extension_test", R.string.extension_test, null,
                R.drawable.ic_round_search_sources_24, opensScreen = true, advanced = true,
                onClick = { host, _ ->
                    host.activity.startActivity(Intent(host.activity, ParserTestActivity::class.java))
                }),
        )),
        shared.torrents(),
        shared.network(),
    )

    /** DNS and proxy are read once when the HTTP client is built, so the process restarts. */
    private fun restartProcess(host: SettingsHost) =
        ProcessRestart.restart(host.activity, (host.activity as? SettingsScreenActivity)?.reopenIntent())

    private fun repoPref(type: MediaType) = RepositoryAddress.prefFor(type)

    private fun showRepos(list: ViewGroup, type: MediaType) {
        list.removeAllViews()
        PrefManager.getVal<Set<String>>(repoPref(type)).forEach { item ->
            val view = ItemRepositoryBinding.inflate(LayoutInflater.from(list.context), list, true)
            view.repositoryItem.text = item.removePrefix("https://raw.githubusercontent.com/")
            view.repositoryItem.setOnLongClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                copyToClipboard(item, true)
                true
            }
        }
        list.visibility = if (list.childCount > 0) android.view.View.VISIBLE else android.view.View.GONE
    }

    private fun repoRow(type: MediaType, title: Int): Row = actionRow(
        id = repoPref(type).name, title = title, icon = R.drawable.ic_github,
        keys = listOf(repoPref(type)),
        extra = { _, list -> showRepos(list, type) },
        onClick = { host, _ ->
            AddRepositoryBottomSheet.newInstance(type).show(host.activity.supportFragmentManager, "add_repo")
        },
    )

    private fun pickInstaller(host: SettingsHost) = with(host.activity) {
        val installer = Injekt.get<BasePreferences>().extensionInstaller()
        val entries = installer.entries
        ChoiceSheet.single(
            this, getString(R.string.extension_installer),
            entries.map { ChoiceOption(it.titleResId, getString(installerDetail(it))) },
            entries.indexOf(installer.get()),
        ) { which ->
            installer.set(entries[which])
            host.refresh()
        }
    }

    private fun installerDetail(installer: BasePreferences.ExtensionInstaller) = when (installer) {
        BasePreferences.ExtensionInstaller.LEGACY -> R.string.installer_legacy_desc
        BasePreferences.ExtensionInstaller.PACKAGEINSTALLER -> R.string.installer_package_desc
        BasePreferences.ExtensionInstaller.SHIZUKU -> R.string.installer_shizuku_desc
        BasePreferences.ExtensionInstaller.PRIVATE -> R.string.installer_private_desc
    }

    private fun editUserAgent(host: SettingsHost) = with(host.activity) {
        val dialogView = DialogUserAgentBinding.inflate(layoutInflater)
        dialogView.userAgentInputLayout.isHintEnabled = false
        val editText = dialogView.userAgentTextBox
        editText.setText(PrefManager.getVal<String>(PrefName.DefaultUserAgent))
        customAlertDialog().apply {
            setTitle(R.string.user_agent)
            setCustomView(dialogView.root)
            setPosButton(R.string.ok) {
                PrefManager.setVal(PrefName.DefaultUserAgent, editText.text.toString())
            }
            setNeutralButton(R.string.reset) {
                PrefManager.removeVal(PrefName.DefaultUserAgent)
                editText.setText("")
            }
            setNegButton(R.string.cancel)
        }.show()
    }

    private fun editNumber(host: SettingsHost, row: RowView, number: ConnectionRows.Number) = with(host.activity) {
        val input = android.widget.EditText(this).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            setText(PrefManager.getVal<Int>(number.key).toString())
            setSelection(text.length)
        }
        val margin = (24 * resources.displayMetrics.density).toInt()
        val container = android.widget.FrameLayout(this).apply {
            addView(input, android.widget.FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { leftMargin = margin; rightMargin = margin; topMargin = margin / 3; bottomMargin = margin / 3 })
        }
        customAlertDialog().apply {
            setTitle(getString(number.title))
            setCustomView(container)
            setPosButton(R.string.yes, onClick = {
                val value = ConnectionRows.parseNumber(input.text.toString(), number.range)
                if (value == null) {
                    toast(getString(R.string.number_out_of_range, number.range.first, number.range.last))
                } else {
                    number.set(value)
                    row.setValue(number.label(this@with, value))
                }
            })
            setNegButton(R.string.no)
            show()
        }
    }
}
