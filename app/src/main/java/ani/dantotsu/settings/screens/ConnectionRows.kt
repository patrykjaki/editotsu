package ani.dantotsu.settings.screens

import android.content.Context
import ani.dantotsu.R
import ani.dantotsu.settings.rows.Row
import ani.dantotsu.settings.rows.RowView
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.choiceRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.torrent.TorrentSwitch

/** What can be set about torrents and the network, the same on a phone and on a computer. */
class ConnectionRows(private val steps: Steps) {

    /** What each app does with its own windows. */
    interface Steps {
        fun ownRepositoryAdded(): Boolean
        fun openOwnRepositories(host: SettingsHost)
        fun turnTorrents(host: SettingsHost, on: Boolean)
        fun playMagnet(host: SettingsHost)
        fun editNumber(host: SettingsHost, row: RowView, number: Number)
        fun editUserAgent(host: SettingsHost)
        fun setUpProxy(host: SettingsHost)

        /** DNS and proxy are read once, when the HTTP client is built. */
        fun restart(host: SettingsHost)
    }

    /** A torrent setting that is typed; [label] says what it means. */
    class Number(val key: PrefName, val title: Int, val range: IntRange, val label: (Context, Int) -> String) {
        fun set(value: Int) {
            PrefManager.setVal(key, value)
            TorrentSwitch.settingsChanged()
        }
    }

    private val torrentsOn = { PrefManager.getVal<Boolean>(PrefName.TorrentEnabled) }

    fun torrents() = Section(R.string.settings_section_torrents, listOf(
        switchRow(PrefName.TorrentEnabled, R.string.enable_torrent, R.string.enable_torrent_desc,
            R.drawable.ic_round_dns_24, refresh = true,
            onChange = steps::turnTorrents),
        actionRow("own_repositories", R.string.own_repositories, R.string.torrents_need_extension,
            R.drawable.ic_github, visible = { torrentsOn() && !steps.ownRepositoryAdded() },
            onClick = { host, _ -> steps.openOwnRepositories(host) }),
        actionRow("play_magnet", R.string.play_magnet_or_torrent, R.string.play_magnet_or_torrent_desc,
            R.drawable.ic_round_play_arrow_24, visible = torrentsOn,
            onClick = { host, _ -> steps.playMagnet(host) }),
        switchRow(PrefName.TorrentWifiOnly, R.string.torrent_wifi_only, null,
            R.drawable.lan_24, visible = torrentsOn,
            onChange = { _, _ -> TorrentSwitch.settingsChanged() }),
        switchRow(PrefName.TorrentEncryption, R.string.torrent_encryption, R.string.torrent_encryption_desc,
            R.drawable.ic_shield, visible = torrentsOn,
            onChange = { _, _ -> TorrentSwitch.settingsChanged() }),
        switchRow(PrefName.TorrentBatterySaving, R.string.torrent_battery_saving,
            R.string.torrent_battery_saving_desc, R.drawable.ic_lightbulb_24, visible = torrentsOn),
        numberRow(PrefName.TorrentDownloadSpeedLimit, R.string.torrent_download_speed, R.drawable.ic_download_24) { c, v ->
            if (v > 0) c.getString(R.string.speed_kbps, v) else c.getString(R.string.disabled)
        },
        numberRow(PrefName.TorrentUploadSpeedLimit, R.string.torrent_upload_speed, R.drawable.ic_download_24) { c, v ->
            if (v > 0) c.getString(R.string.speed_kbps, v) else c.getString(R.string.disabled)
        },
        numberRow(PrefName.TorrentMaxConnections, R.string.torrent_max_connections, R.drawable.ic_round_dns_24) { _, v ->
            v.toString()
        },
        // 0 lets libtorrent pick a port.
        numberRow(PrefName.TorrentPort, R.string.torrent_port, R.drawable.network_node_24, range = PORT_RANGE) { c, v ->
            if (v > 0) v.toString() else c.getString(R.string.disabled)
        },
        switchRow(PrefName.TorrentDisableUtp, R.string.torrent_disable_utp, R.string.torrent_disable_utp_desc,
            R.drawable.lan_24, advanced = true, visible = torrentsOn,
            onChange = { _, _ -> TorrentSwitch.settingsChanged() }),
    ))

    fun network() = Section(R.string.settings_section_network, listOf(
        choiceRow(PrefName.DohProvider, R.string.selected_dns, R.drawable.lan_24,
            labels = { DNS_PROVIDERS }, advanced = true,
            onChange = { host, _ -> steps.restart(host) }),
        actionRow("DefaultUserAgent", R.string.user_agent, null,
            R.drawable.ic_round_video_settings_24, advanced = true, keys = listOf(PrefName.DefaultUserAgent),
            onClick = { host, _ -> steps.editUserAgent(host) }),
        switchRow(PrefName.EnableSocks5Proxy, R.string.proxy, R.string.proxy_desc,
            R.drawable.swap_horizontal_circle_24, advanced = true,
            onChange = { host, _ -> steps.restart(host) }),
        actionRow("proxy_setup", R.string.proxy_setup, null, R.drawable.lan_24,
            advanced = true,
            onClick = { host, _ -> steps.setUpProxy(host) }),
    ))

    /** Advanced torrent number, edited in a number dialog; [label] formats the value. */
    private fun numberRow(
        key: PrefName,
        title: Int,
        icon: Int,
        range: IntRange = 0..Int.MAX_VALUE,
        label: (Context, Int) -> String,
    ): Row = actionRow(
        id = key.name, title = title, icon = icon, advanced = true, visible = torrentsOn,
        keys = listOf(key),
        current = { label(it, PrefManager.getVal(key)) },
        onClick = { host, row -> steps.editNumber(host, row, Number(key, title, range, label)) },
    )

    companion object {
        private val DNS_PROVIDERS = listOf(
            "None", "Cloudflare", "Google", "AdGuard", "Quad9", "AliDNS", "DNSPod", "360",
            "Quad101", "Mullvad", "Controld", "Njalla", "Shecan", "Libre",
        )

        private val PORT_RANGE = 0..65535

        /** The typed number when it is in [range]; null for anything else, which is not saved. */
        fun parseNumber(text: String, range: IntRange): Int? =
            text.trim().toIntOrNull()?.takeIf { it in range }
    }
}
