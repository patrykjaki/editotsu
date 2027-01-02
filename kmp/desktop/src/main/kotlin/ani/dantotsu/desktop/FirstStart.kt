package ani.dantotsu.desktop

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.mal.MAL
import ani.dantotsu.extensions.ExtensionStores
import ani.dantotsu.media.MediaType
import ani.dantotsu.settings.saving.PrefName

internal enum class SetupStep(val title: Int) {
    WELCOME(R.string.app_name),
    THEME(R.string.onboarding_theme_title),
    STYLE(R.string.onboarding_style_title),
    PERMISSIONS(R.string.onboarding_permissions_title),
    STORAGE(R.string.onboarding_storage_title),
    ACCOUNT(R.string.onboarding_account_title),
    REPOSITORIES(R.string.onboarding_repo_title),
    DONE(R.string.onboarding_done_title),
}

/** Only its own buttons close it. Escape goes back a step, like the phone's back gesture. */
@Composable
internal fun FirstStartSheet(state: AppState, dismiss: () -> Unit, at: MutableState<SetupStep> = remember { mutableStateOf(SetupStep.WELCOME) }) {
    val motion = rememberSheet(dismiss)
    Sheet(motion, {}, widest = 660.dp, back = { at.value = SetupStep.entries[(at.value.ordinal - 1).coerceAtLeast(0)] }) {
        FirstStart(state, motion::leave, at = at)
    }
}

@Composable
internal fun FirstStart(
    state: AppState, dismiss: () -> Unit, initial: SetupStep = SetupStep.WELCOME, at: MutableState<SetupStep> = remember { mutableStateOf(initial) },
) {
    var step by at
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp)) {
            SetupStep.entries.forEach {
                Spacer(Modifier.weight(1f).height(4.dp).background(if (it <= step) colors.primary else colors.outlineVariant, controlShape))
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
            if (step != SetupStep.WELCOME) Round(Icons.Back, text(R.string.onboarding_back)) { step = SetupStep.entries[step.ordinal - 1] }
            if (step == SetupStep.WELCOME) Image(remember { appIcon(160) }, null, Modifier.size(72.dp))
            Text(text(step.title), Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall)
            Text(text(R.string.onboarding_step, step.ordinal + 1, SetupStep.entries.size), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            if (step != SetupStep.DONE) Round(Icons.Close, text(R.string.close), press = dismiss)
        }
        when (step) {
            SetupStep.WELCOME -> Group {
                Line(text(R.string.onboarding_restore_backup_short), Icons.Folder) { Does(RESTORE, R.string.restore) }
            }
            SetupStep.THEME -> ThemeChoices(state)
            SetupStep.STYLE -> SettingRows(LooksScreen, LooksScreen::sections) {
                it.id in setOf(PrefName.CoverShape.name, PrefName.CoverSize.name, PrefName.CoverTitles.name, PrefName.CoverScore.name)
            }
            SetupStep.PERMISSIONS -> NotificationChoice(state)
            SetupStep.STORAGE -> SettingRows(DataHere, DataHere::sections) {
                it.id == PrefName.AutoBackupInterval.name || it.id == PrefName.AutoBackupMaxCopies.name
            }
            SetupStep.ACCOUNT -> {
                Text(text(R.string.onboarding_account_subtitle), color = colors.onSurfaceVariant)
                val anilistConnected = state.account != null
                val mal = state.malAccount
                val malAvailable = MAL.isLoginAvailable()
                Group {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                        Arrangement.spacedBy(12.dp),
                        Alignment.CenterVertically,
                    ) {
                        SystemIcon(Icons.Anilist, Modifier.padding(end = 4.dp), colors.primary)
                        Column(Modifier.weight(1f)) {
                            Text(text(R.string.anilist), style = MaterialTheme.typography.bodyLarge)
                            Text(
                                state.account?.name?.ifBlank { null } ?: text(R.string.onboarding_account_anilist_desc),
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        if (!anilistConnected) Capsule(text(R.string.account_login), true, colors.primary, colors.onPrimary) { state.signIn() }
                        else Icon(Icons.Check, text(R.string.onboarding_account_connected), tint = colors.primary)
                    }
                    Divider()
                    val malDimmed = mal == null && (!anilistConnected || !malAvailable)
                    Row(
                        Modifier.fillMaxWidth().alpha(if (malDimmed) 0.55f else 1f).padding(horizontal = 16.dp, vertical = 12.dp),
                        Arrangement.spacedBy(12.dp),
                        Alignment.CenterVertically,
                    ) {
                        SystemIcon(Icons.Mal, Modifier.padding(end = 4.dp), colors.primary)
                        Column(Modifier.weight(1f)) {
                            Text(text(R.string.myanimelist), style = MaterialTheme.typography.bodyLarge)
                            val malDesc = when {
                                !malAvailable -> text(R.string.mal_login_unavailable)
                                mal != null -> mal.name.ifBlank { text(R.string.onboarding_account_connected) }
                                !anilistConnected -> text(R.string.onboarding_account_mal_locked)
                                else -> text(R.string.onboarding_account_mal_desc)
                            }
                            Text(malDesc, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        }
                        when {
                            mal != null -> Icon(Icons.Check, text(R.string.onboarding_account_connected), tint = colors.primary)
                            malAvailable && anilistConnected -> Capsule(text(R.string.account_login), true, colors.primary, colors.onPrimary) { state.signInMal() }
                        }
                    }
                }
            }
            SetupStep.REPOSITORIES -> SetupRepositories()
            SetupStep.DONE -> Group {
                listOf(Part.HOME, Part.PLAYER, Part.READER, Part.SOURCES, Part.FAQ).forEachIndexed { index, part ->
                    if (index > 0) Divider()
                    Line(text(part.label), part.icon) {
                        Round(Icons.Settings, text(part.label)) { dismiss(); state.openSettings(part) }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End), Alignment.CenterVertically) {
            val done = step == SetupStep.DONE
            val word = when (step) {
                SetupStep.WELCOME -> R.string.onboarding_get_started
                SetupStep.DONE -> R.string.onboarding_open_app
                else -> R.string.onboarding_next
            }
            Capsule(text(word), true, colors.primary, colors.onPrimary) {
                if (done) dismiss() else step = SetupStep.entries[step.ordinal + 1]
            }
        }
    }
}

@Composable
private fun SetupRepositories() {
    val stores by ExtensionStores.state.collectAsState()
    var adding by remember { mutableStateOf<MediaType?>(null) }
    Group {
        listOf(MediaType.ANIME to R.string.extensions_type_anime, MediaType.MANGA to R.string.extensions_type_manga,
            MediaType.NOVEL to R.string.extensions_type_novel).forEachIndexed { index, (type, label) ->
            if (index > 0) Divider()
            Line(text(label)) {
                if (stores.repositories.any { it.type == type }) Icon(Icons.Check, text(R.string.onboarding_repo_added))
                Round(Icons.Add, text(R.string.onboarding_repo_add)) { adding = type }
            }
        }
    }
    adding?.let { type ->
        Repositories(type, stores.repositories.filter { it.type == type }, null, added = {}, close = { adding = null })
    }
}
