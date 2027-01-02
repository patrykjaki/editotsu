package ani.dantotsu.desktop

import android.app.Activity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.desktop.player.InstalledMpv
import ani.dantotsu.desktop.player.MPV_PLACE
import ani.dantotsu.settings.data.AUTO_BACKUP_COPIES
import ani.dantotsu.settings.data.AUTO_BACKUP_INTERVALS
import ani.dantotsu.settings.data.BackupFile
import ani.dantotsu.settings.data.formatStorageSize
import ani.dantotsu.settings.data.label
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.SettingsScreen
import ani.dantotsu.settings.rows.actionRow
import ani.dantotsu.settings.rows.choiceRow
import ani.dantotsu.settings.rows.stepsRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.internal.BackupSection
import ani.dantotsu.settings.saving.internal.BackupSections
import ani.dantotsu.settings.saving.internal.PreferencePackager
import ani.dantotsu.util.Logger
import coil3.PlatformContext
import coil3.SingletonImageLoader
import eu.kanade.tachiyomi.network.NetworkHelper
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

private const val BACKUP = "backup_now"
internal const val RESTORE = "restore_backup"
private const val CLEAR = "clear_cache"

/** The Android app's rows for what is saved, where there is something behind them here. */
object DataHere : SettingsScreen("data", R.string.label_data_storage, R.drawable.ic_round_folder_24, R.string.settings_data_desc) {
    override val activity get() = Activity::class.java

    override fun sections() = listOf(
        Section(R.string.settings_section_backups, listOf(
            actionRow(BACKUP, R.string.backup_now, icon = R.drawable.ic_round_save_24, keywords = listOf(R.string.export_settings_keyword), onClick = { _, _ -> }),
            actionRow(RESTORE, R.string.restore_backup, icon = R.drawable.backup_restore, keywords = listOf(R.string.import_settings_keyword), onClick = { _, _ -> }),
            choiceRow(
                PrefName.AutoBackupInterval, R.string.auto_backup, R.drawable.ic_round_sync_24, labels = { c -> AUTO_BACKUP_INTERVALS.map { c.getString(it) } }, refresh = true,
                note = { c ->
                    PrefManager.getVal<Long>(PrefName.LastAutoBackupTimestamp).takeIf { it > 0 }
                        ?.let { c.getString(R.string.last_auto_backup, java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).run { "${format(java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM))}, ${format(clockTime)}" }) }
                },
            ),
            stepsRow(
                "AutoBackupMaxCopies", R.string.auto_backup_max_copies, AUTO_BACKUP_COPIES.size, label = { _, i -> AUTO_BACKUP_COPIES[i].toString() },
                get = { AUTO_BACKUP_COPIES.indexOf(PrefManager.getVal<Int>(PrefName.AutoBackupMaxCopies)).let { if (it < 0) 2 else it } },
                icon = R.drawable.stacks, keys = listOf(PrefName.AutoBackupMaxCopies), visible = { PrefManager.getVal<Int>(PrefName.AutoBackupInterval) != 0 },
            ) { _, which -> PrefManager.setVal(PrefName.AutoBackupMaxCopies, AUTO_BACKUP_COPIES[which]) },
        )),
        Section(R.string.settings_section_storage, listOf(
            actionRow(CLEAR, R.string.clear_cache, icon = R.drawable.ic_round_delete_24, onClick = { _, _ -> }),
        )),
    )
}

/** Rows that do something, and the word on their button. */
internal val DOES = mapOf(
    BACKUP to R.string.button_backup, RESTORE to R.string.restore, CLEAR to R.string.clear,
    PLAY_OWN to R.string.add, OWN_REPOSITORIES to R.string.open_github, USER_AGENT to R.string.edit, PROXY to R.string.edit,
    LIST_SYNC to R.string.list_sync, MPV_PLACE to R.string.desktop_choose,
)

@Composable
internal fun Does(id: String, word: Int) {
    var open by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<File?>(null) }
    val scope = rememberCoroutineScope()
    val state = LocalApp.current
    val browser = LocalUriHandler.current
    Capsule(text(word), true) {
        when (id) {
            RESTORE -> scope.launch { chosen = windowSystem.chooseFiles(".ani", ".sani", ".json").firstOrNull() }
            MPV_PLACE -> scope.launch { windowSystem.chooseFiles(".exe").firstOrNull()?.let(InstalledMpv::choose) }
            PLAY_OWN -> state?.ownTorrent = AsksForOwnTorrent()
            OWN_REPOSITORIES -> browser.openUri(SourcesHere.ownRepositories)
            LIST_SYNC -> state?.listSyncOpen = true
            else -> open = true
        }
    }
    if (open && id == BACKUP) BackupSheet { open = false }
    if (open && id == CLEAR) ClearSheet { open = false }
    if (open && id == USER_AGENT) UserAgentSheet { open = false }
    if (open && id == PROXY) ProxySheet { open = false }
    chosen?.let { file -> RestoreSheet(file) { chosen = null } }
}

@Composable
fun SheetTitle(title: String, words: String? = null) = Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(title, style = MaterialTheme.typography.titleLarge)
    words?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
fun SheetButtons(word: Int, enabled: Boolean, cancel: (() -> Unit)?, go: () -> Unit) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End)) {
    cancel?.let { Capsule(text(R.string.cancel), true, onClick = it) }
    val colors = MaterialTheme.colorScheme
    Capsule(text(word), enabled, if (enabled) colors.primary else colors.onSurface.copy(alpha = 0.08f), if (enabled) colors.onPrimary else colors.onSurface.copy(alpha = 0.38f), onClick = go)
}

@Composable
private fun Problem(words: Int?) {
    if (words != null) Text(text(words), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

/** What goes into the file. Logins only with a password, asked for right there. */
@Composable
internal fun BackupSheet(close: () -> Unit) {
    val sheet = rememberSheet(close)
    val scope = rememberCoroutineScope()
    val on = remember { mutableStateListOf(BackupSection.Settings, BackupSection.Extensions, BackupSection.History) }
    var password by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<Int?>(null) }
    val secret = BackupSection.Logins in on
    Sheet(sheet, {}) {
        SheetTitle(text(R.string.backup_now))
        Group {
            Line(text(R.string.backup_section_settings)) { Icon(Icons.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
            listOf(BackupSection.Extensions to R.string.backup_section_extensions, BackupSection.History to R.string.backup_section_history, BackupSection.Logins to R.string.backup_section_logins).forEach { (section, name) ->
                Divider()
                Line(text(name)) { Toggle(section in on) { if (it) on += section else on -= section; problem = null } }
            }
        }
        if (secret) Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text(R.string.backup_password_hint), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            SmallField(password, text(R.string.label_password), icon = Icons.Lock, hidden = true) { password = it; problem = null }
            SmallField(again, text(R.string.password_repeat), icon = Icons.Lock, hidden = true) { again = it; problem = null }
        }
        Problem(problem)
        SheetButtons(R.string.button_backup, true, sheet::leave) {
            problem = when {
                !secret -> null
                password.isBlank() -> R.string.password_empty
                password.trim() != again.trim() -> R.string.password_different
                else -> null
            }
            if (problem == null) scope.launch {
                val file = windowSystem.saveFile("Editotsu_${Backups.stamp()}.${if (secret) "sani" else "ani"}") ?: return@launch
                val key = if (secret) BackupFile.password(password.trim()) else null
                val saved = withContext(Dispatchers.IO) { runCatching { Backups.write(file, BackupFile.create(on.toSet(), key)) }.onFailure { Logger.log("Backup not saved: $it") }.isSuccess }
                key?.fill('0')
                if (saved) { tell(R.string.backup_saved, file.name); sheet.leave() } else problem = R.string.error
            }
        }
    }
}

/** First what the file would replace, then it is written, and the app starts anew with it. */
@Composable
internal fun RestoreSheet(file: File, close: () -> Unit) {
    val sheet = rememberSheet(close)
    val scope = rememberCoroutineScope()
    val secret = BackupFile.isEncrypted(file.name)
    var json by remember { mutableStateOf(if (secret) null else runCatching { file.readText() }.getOrNull().orEmpty()) }
    var password by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<Int?>(null) }
    var missing by remember { mutableStateOf<List<String>?>(null) }
    val replaces = remember(json) { json?.let { PreferencePackager.preview(it)?.let(BackupSections::replacedBy).orEmpty() } }

    fun write(words: String) = scope.launch {
        val done = withContext(Dispatchers.IO) { runCatching { PreferencePackager.unpack(words) }.onFailure { Logger.log("Backup restore failed: ${it.message}") }.getOrDefault(false) }
        if (!done) { problem = R.string.backup_invalid_file; return@launch }
        PrefManager.setVal(PrefName.OnboardingDone, true)
        val gone = PreferencePackager.lastMissingExtensions
        if (gone.isEmpty()) restartApp() else missing = gone
    }

    // Once it is written there is no way back to the old settings, only on into the new ones.
    Sheet(if (missing == null) sheet else rememberSheet { restartApp() }, {}) {
        val gone = missing
        when {
            gone != null -> {
                SheetTitle(text(R.string.backup_missing_extensions_title), text(R.string.backup_missing_extensions_message))
                Dotted(gone)
                SheetButtons(R.string.ok, true, null, ::restartApp)
            }
            replaces == null -> {
                SheetTitle(text(R.string.backup_password_restore_title), text(R.string.backup_password_restore_hint))
                fun open() {
                    if (password.isBlank()) { problem = R.string.password_empty; return }
                    scope.launch {
                        val key = BackupFile.password(password.trim())
                        val bytes = withContext(Dispatchers.IO) { runCatching { file.readBytes() }.getOrNull() }
                        if (bytes == null || !BackupFile.canDecrypt(bytes)) { problem = R.string.backup_invalid_file; return@launch }
                        val words = withContext(Dispatchers.Default) { runCatching { BackupFile.decrypt(bytes, key) }.getOrNull() }
                        key.fill('0')
                        if (words == null) problem = R.string.backup_wrong_password else { problem = null; json = words }
                    }
                }
                SmallField(password, text(R.string.label_password), icon = Icons.Lock, enter = ::open, hidden = true) { password = it; problem = null }
                Problem(problem)
                SheetButtons(R.string.ok, true, sheet::leave, ::open)
            }
            replaces.isEmpty() -> {
                SheetTitle(text(R.string.restore_backup), text(R.string.backup_invalid_file))
                SheetButtons(R.string.ok, true, null, sheet::leave)
            }
            else -> {
                SheetTitle(text(R.string.restore_confirm_title, file.name), text(R.string.restore_confirm_message))
                Dotted(replaces.map { text(it.label) })
                Problem(problem)
                SheetButtons(R.string.restore, problem == null, sheet::leave) { json?.let(::write) }
            }
        }
    }
}

@Composable
private fun Dotted(lines: List<String>) = Group {
    lines.forEachIndexed { at, line ->
        if (at > 0) Divider()
        Box(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) { Text(line, style = MaterialTheme.typography.bodyMedium) }
    }
}

/** Pictures and answers of the sites that were loaded before. */
@Composable
internal fun ClearSheet(close: () -> Unit) {
    val sheet = rememberSheet(close)
    val scope = rememberCoroutineScope()
    Sheet(sheet, {}) {
        SheetTitle(text(R.string.clear_cache), text(R.string.clear_cache_confirm))
        SheetButtons(R.string.clear, true, sheet::leave) {
            scope.launch {
                val images = SingletonImageLoader.get(PlatformContext.INSTANCE)
                val answers = Injekt.get<NetworkHelper>().client.cache
                val size = withContext(Dispatchers.IO) {
                    val size = (images.diskCache?.size ?: 0L) + (answers?.size() ?: 0L)
                    images.diskCache?.clear()
                    answers?.evictAll()
                    size
                }
                images.memoryCache?.clear()
                tell(R.string.cache_cleared, formatStorageSize(size))
                sheet.leave()
            }
        }
    }
}
