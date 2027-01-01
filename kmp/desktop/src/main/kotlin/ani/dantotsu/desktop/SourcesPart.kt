package ani.dantotsu.desktop

import android.app.Activity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.settings.ExtensionRowText
import ani.dantotsu.settings.rows.RowView
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsHost
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.screens.ConnectionRows
import ani.dantotsu.torrent.TorrentSwitch
import kotlin.concurrent.thread

internal const val PLAY_OWN = "play_magnet"
internal const val OWN_REPOSITORIES = "own_repositories"
internal const val USER_AGENT = "DefaultUserAgent"
internal const val PROXY = "proxy_setup"

/** The Android app's rows about where things come from: extensions, torrents, network. */
object SourcesHere : SettingsScreen("sources", R.string.settings_sources, R.drawable.ic_extension, R.string.settings_sources_desc) {
    override val activity get() = Activity::class.java

    /** What a change leads to, asked over the page. */
    enum class Question { RESTART, NEEDS_SOURCE }

    var question by mutableStateOf<Question?>(null)

    private val account get() = text(R.string.repo).substringBefore('/')
    val ownRepositories get() = "https://github.com/$account?tab=repositories"

    /** The number a row is about, for the field that stands in it. */
    private var number: ConnectionRows.Number? = null
    fun numberOf(ask: () -> Unit): ConnectionRows.Number? {
        number = null
        ask()
        return number
    }

    private val shared = ConnectionRows(object : ConnectionRows.Steps {
        override fun ownRepositoryAdded() = PrefManager.getVal<Set<String>>(PrefName.AnimeExtensionRepos).any { ExtensionRowText.isFromAccount(it, account) }
        override fun openOwnRepositories(host: SettingsHost) = Unit
        override fun turnTorrents(host: SettingsHost, on: Boolean) {
            thread(isDaemon = true) { TorrentSwitch.set(on) }
            // Torrents alone find nothing, a source is needed too.
            if (on && !ownRepositoryAdded()) question = Question.NEEDS_SOURCE
        }
        override fun playMagnet(host: SettingsHost) = Unit
        override fun editNumber(host: SettingsHost, row: RowView, number: ConnectionRows.Number) { this@SourcesHere.number = number }
        override fun editUserAgent(host: SettingsHost) = Unit
        override fun setUpProxy(host: SettingsHost) = Unit
        override fun restart(host: SettingsHost) { question = Question.RESTART }
    })

    override fun sections() = listOf(
        Section(R.string.settings_section_extensions, listOf(
            switchRow(PrefName.NSFWExtension, R.string.NSFWExtention, R.string.NSFWExtention_desc, R.drawable.ic_round_nsfw_24),
            switchRow(PrefName.SkipExtensionIcons, R.string.skip_loading_extension_icons, null, R.drawable.ic_round_no_icon_24),
        )),
        shared.torrents(),
        shared.network(),
    )
}

/** Belongs over every page of the settings, as a row can also be changed from the search. */
@Composable
internal fun SourceQuestions() {
    val asked = SourcesHere.question ?: return
    val browser = LocalUriHandler.current
    val sheet = rememberSheet { SourcesHere.question = null }
    Sheet(sheet, {}) {
        when (asked) {
            SourcesHere.Question.RESTART -> {
                SheetTitle(text(R.string.restart_app), text(R.string.restart_app_extra))
                SheetButtons(R.string.yes, true, sheet::leave, ::restartApp)
            }
            SourcesHere.Question.NEEDS_SOURCE -> {
                SheetTitle(text(R.string.torrents_on_title), text(R.string.torrents_on_message))
                SheetButtons(R.string.open_github, true, sheet::leave) { browser.openUri(SourcesHere.ownRepositories); sheet.leave() }
            }
        }
    }
}

/** A number typed right in its row. It is kept with Enter, and when one goes on to something else. */
@Composable
internal fun NumberField(number: ConnectionRows.Number, saved: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val focus = LocalFocusManager.current
    val now = PrefManager.getVal<Int>(number.key)
    var typed by remember(now) { mutableStateOf("$now") }
    var typing by remember { mutableStateOf(false) }
    val value = ConnectionRows.parseNumber(typed, number.range)
    fun keep() {
        if (value != null && value != now) { number.set(value); saved() } else if (value == null) {
            tell(R.string.number_out_of_range, number.range.first, number.range.last)
            typed = "$now"
        }
    }
    val style = MaterialTheme.typography.labelLarge.copy(color = if (value == null) colors.error else colors.onSurface, textAlign = TextAlign.End)
    BasicTextField(
        typed, { new -> typed = new.filter(Char::isDigit).take(10) },
        Modifier.width(132.dp).onFocusChanged { if (typing && !it.isFocused) keep(); typing = it.isFocused }.onPreviewKeyEvent { event ->
            (event.key == Key.Enter || event.key == Key.NumPadEnter).also { if (it && event.type == KeyEventType.KeyDown) focus.clearFocus() }
        },
        singleLine = true, textStyle = style, cursorBrush = SolidColor(colors.primary),
    ) { field ->
        Box(Modifier.height(36.dp).background(colors.onSurface.copy(alpha = 0.08f), controlShape).then(if (typing) Modifier.border(1.5.dp, if (value == null) colors.error else colors.primary, controlShape) else Modifier).padding(horizontal = 16.dp), Alignment.CenterEnd) {
            // What the number means, until somebody types.
            if (typing) field() else {
                Text(number.label(checkNotNull(currContext()), now), style = style, maxLines = 1)
                Box(Modifier.height(0.dp)) { field() }
            }
        }
    }
}

@Composable
internal fun UserAgentSheet(close: () -> Unit) {
    val sheet = rememberSheet(close)
    var words by remember { mutableStateOf(PrefManager.getVal<String>(PrefName.DefaultUserAgent)) }
    val before = remember { words }
    fun keep() {
        if (words.trim() != before) {
            PrefManager.setVal(PrefName.DefaultUserAgent, words.trim())
            SourcesHere.question = SourcesHere.Question.RESTART
        }
        sheet.leave()
    }
    Sheet(sheet, {}) {
        SheetTitle(text(R.string.user_agent))
        SmallField(words, text(R.string.user_agent), icon = Icons.Browser, enter = ::keep) { words = it }
        androidx.compose.foundation.layout.Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Capsule(text(R.string.reset), true) { PrefManager.removeVal(PrefName.DefaultUserAgent); words = PrefManager.getVal(PrefName.DefaultUserAgent) }
            SheetButtons(R.string.ok, words.isNotBlank(), sheet::leave, ::keep)
        }
    }
}

@Composable
internal fun ProxySheet(close: () -> Unit) {
    val sheet = rememberSheet(close)
    var host by remember { mutableStateOf(PrefManager.getVal<String>(PrefName.Socks5ProxyHost)) }
    var port by remember { mutableStateOf(PrefManager.getVal<String>(PrefName.Socks5ProxyPort)) }
    var login by remember { mutableStateOf(PrefManager.getVal<Boolean>(PrefName.ProxyAuthEnabled)) }
    var name by remember { mutableStateOf(PrefManager.getVal<String>(PrefName.Socks5ProxyUsername)) }
    var password by remember { mutableStateOf(PrefManager.getVal<String>(PrefName.Socks5ProxyPassword)) }
    Sheet(sheet, {}) {
        SheetTitle(text(R.string.proxy_setup))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallField(host, text(R.string.host), icon = Icons.Server) { host = it }
            SmallField(port, text(R.string.port), icon = Icons.Network) { port = it.filter(Char::isDigit).take(5) }
        }
        Group { Line(text(R.string.authentication)) { Toggle(login) { login = it } } }
        if (login) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallField(name, text(R.string.username), icon = Icons.Person) { name = it }
            SmallField(password, text(R.string.label_password), icon = Icons.Lock, hidden = true) { password = it }
        }
        SheetButtons(R.string.save, true, sheet::leave) {
            PrefManager.setVal(PrefName.Socks5ProxyHost, host.trim())
            PrefManager.setVal(PrefName.Socks5ProxyPort, port)
            PrefManager.setVal(PrefName.Socks5ProxyUsername, name)
            PrefManager.setVal(PrefName.Socks5ProxyPassword, password)
            PrefManager.setVal(PrefName.ProxyAuthEnabled, login)
            if (PrefManager.getVal(PrefName.EnableSocks5Proxy)) SourcesHere.question = SourcesHere.Question.RESTART
            sheet.leave()
        }
    }
}
