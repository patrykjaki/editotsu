package ani.dantotsu.desktop

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.extensions.ExtensionStores
import ani.dantotsu.extensions.Extensions
import ani.dantotsu.media.MediaType
import ani.dantotsu.others.LanguageMapper
import ani.dantotsu.parsers.ExtensionRepoMetaHelper
import ani.dantotsu.settings.ExtensionRowText
import ani.dantotsu.settings.RepoLink
import ani.dantotsu.settings.RepositoryAddress
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import coil3.compose.AsyncImage
import java.net.URLDecoder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val SURE_MS = 4_000L

/** A repository that a link on a web page wants to add. */
class OfferedRepository(val address: String, val type: MediaType)

/** What [link] wants to add, or null when it is about something else or about what the computer can't use. */
fun repositoryIn(link: String): OfferedRepository? {
    val scheme = link.substringBefore("://", "")
    val rest = link.substringAfter("://", "")
    if (!RepoLink.matches(scheme, rest.substringBefore('?').trimEnd('/'))) return null
    val given = rest.substringAfter('?', "").substringBefore('#').split('&').associate { it.substringBefore('=') to it.substringAfter('=', "") }
    return try {
        val address = URLDecoder.decode(given["url"].orEmpty(), Charsets.UTF_8)
        val type = RepoLink.mediaType(scheme, given["type"]) ?: return null
        OfferedRepository(address, type).takeIf { RepositoryAddress.problem(address, type) == null }
    } catch (_: IllegalArgumentException) {
        null
    }
}

/** What the page calls extensions of one kind. */
private enum class ExtensionWords(val type: MediaType, val label: Int, val search: Int, val noneInstalled: Int, val noRepositories: Int, val repositories: Int) {
    ANIME(MediaType.ANIME, R.string.extensions_type_anime, R.string.extensions_search_anime, R.string.extensions_empty_installed_anime, R.string.extensions_empty_repos_anime, R.string.anime_add_repository),
    MANGA(MediaType.MANGA, R.string.extensions_type_manga, R.string.extensions_search_manga, R.string.extensions_empty_installed_manga, R.string.extensions_empty_repos_manga, R.string.manga_add_repository),
    NOVEL(MediaType.NOVEL, R.string.extensions_type_novel, R.string.extensions_search_novel, R.string.extensions_empty_installed_novel, R.string.extensions_empty_repos_novel, R.string.novel_add_repository);

    companion object { fun of(type: MediaType) = entries.first { it.type == type } }
}

/** One line of the lists, installed or not. */
private class ListedExtension(val packageName: String, val name: String, val about: String, val icon: String?, val offer: ExtensionStores.Offer?, val installed: Boolean)

/** What gives episodes and chapters, as on the phone: what is installed, and what the person's own repositories offer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExtensionsPart(state: AppState, modifier: Modifier = Modifier, heading: @Composable () -> Unit) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val anime by Extensions.anime.collectAsState()
    val manga by Extensions.manga.collectAsState()
    val novels by Extensions.novels.collectAsState()
    val stores by ExtensionStores.state.collectAsState()
    var type by remember { mutableStateOf(MediaType.ANIME) }
    val called = ExtensionWords.of(type)
    var browsing by remember { mutableStateOf(anime.isEmpty() && manga.isEmpty() && novels.isEmpty() && stores.repositories.isNotEmpty()) }
    var words by remember { mutableStateOf("") }
    var language by remember { mutableStateOf(PrefManager.getVal<String>(PrefName.LangSort)) }
    var managing by remember { mutableStateOf(false) }
    var reading by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    val problems = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(state.offeredRepository) { state.offeredRepository?.let { type = it.type; managing = true } }

    val updates = remember(stores.offers, anime, manga, novels) { ExtensionStores.updates(stores.offers) }
    val installed = remember(type, anime, manga, novels, stores.offers, updates) {
        val offered = stores.offers.associateBy { it.packageName }
        fun entry(name: String, packageName: String, lang: String, version: String, adult: Boolean) = ListedExtension(
            packageName, name,
            ExtensionRowText.versionLine(
                LanguageMapper.getLanguageName(lang), version, adult,
                ExtensionRepoMetaHelper.installedBadge(ExtensionRepoMetaHelper.getInstalledRepo(packageName), ExtensionRepoMetaHelper.getInstalledRepoName(packageName)),
            ),
            offered[packageName]?.icon, updates[packageName], installed = true,
        )
        when (called) {
            ExtensionWords.ANIME -> anime.map { entry(it.name, it.pkgName, it.lang, ExtensionRowText.version(it.libVersion, it.versionName), it.isNsfw) }
            ExtensionWords.MANGA -> manga.map { entry(it.name, it.pkgName, it.lang, ExtensionRowText.version(it.libVersion, it.versionName), it.isNsfw) }
            ExtensionWords.NOVEL -> novels.map { entry(it.name, it.id, it.lang, it.version, false) }
        }
    }
    val adult = PrefManager.getVal<Boolean>(PrefName.NSFWExtension)
    val others = remember(type, stores.offers, installed, adult) { installed.map { it.packageName }.toSet().let { here -> stores.offers.filter { it.type == type && it.packageName !in here && (adult || !it.adult) } } }
    val shown = remember(browsing, installed, others, words, language) {
        if (!browsing) installed.filter { it.name.contains(words.trim(), ignoreCase = true) }.sortedByDescending { it.offer != null }
        else ExtensionStores.reading.run {
            shown(others, words.trim(), language, adult).distinctBy { it.packageName to it.repository }.map {
                val about = ExtensionRowText.versionLine(LanguageMapper.getLanguageName(it.lang), it.version, it.adult, it.repositoryName)
                ListedExtension(it.packageName, it.name, if (isRecommended(it)) text(R.string.recommended) + ExtensionRowText.SEPARATOR + about else about, it.icon, it, installed = false)
            }
        }
    }
    val repositories = stores.repositories.filter { it.type == type }

    fun bringIn(entry: ListedExtension) {
        problems -= entry.packageName
        scope.launch {
            try {
                if (entry.installed) ExtensionStores.update(setOf(entry.packageName)).let(problems::putAll) else ExtensionStores.install(checkNotNull(entry.offer))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problems[entry.packageName] = Extensions.reason(e)
            } catch (e: LinkageError) {
                problems[entry.packageName] = Extensions.reason(e)
            }
        }
    }

    LazyColumn(modifier, contentPadding = PaddingValues(top = PAGE_TOP, bottom = 24.dp)) {
        item("heading") { Box(Modifier.padding(bottom = 16.dp)) { heading() } }
        item("controls") {
            Column(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
                FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                    Capsule(text(R.string.extensions_menu_repositories), true, colors.primary, colors.onPrimary, Icons.Source) { managing = true }
                    Capsule("Add from file", !reading, icon = Icons.Add) {
                        scope.launch {
                            val files = windowSystem.chooseFiles(".apk")
                            if (files.isEmpty()) return@launch
                            reading = true
                            problem = null
                            val failed = withContext(Dispatchers.IO) {
                                files.mapNotNull { file ->
                                    try {
                                        Extensions.add(file)
                                        null
                                    } catch (e: Exception) {
                                        "${file.name}: ${Extensions.reason(e)}"
                                    } catch (e: LinkageError) {
                                        "${file.name}: ${Extensions.reason(e)}"
                                    }
                                }
                            }
                            problem = failed.joinToString("\n").ifEmpty { null }
                            reading = false
                        }
                    }
                    if (stores.asking || reading) Box(Modifier.size(36.dp), Alignment.Center) { Working(32.dp) }
                    else if (stores.repositories.isNotEmpty()) Round(Icons.Refresh, text(R.string.extensions_menu_refresh)) { ExtensionStores.refresh() }
                    if (updates.size > 1) Capsule(text(R.string.extensions_update_all), updates.keys.none { it in stores.working }) {
                        problems.clear()
                        scope.launch { problems.putAll(ExtensionStores.update(updates.keys)) }
                    }
                }
                problem?.let { Text(text(R.string.installation_failed, it), color = colors.error) }
                FlowRow(Modifier.fillMaxWidth(), Arrangement.spacedBy(24.dp), Arrangement.spacedBy(8.dp)) {
                    Pills(ExtensionWords.entries.map { text(it.label) to null }, called.ordinal) { type = ExtensionWords.entries[it].type }
                    Pills(listOf(text(R.string.extensions_filter_installed) to installed.size, text(R.string.extensions_filter_available) to others.size), if (browsing) 1 else 0) { browsing = it == 1 }
                }
                if (if (browsing) others.isNotEmpty() else installed.size > 8) Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    SmallField(words, text(called.search), Modifier.weight(1f)) { words = it }
                    val languages = LanguageMapper.Companion.Language.entries
                    if (browsing) Picker(
                        languages.map { if (it == LanguageMapper.Companion.Language.ALL) text(R.string.extensions_language_all) else LanguageMapper.getLanguageName(it.code) },
                        languages.indexOfFirst { it.code == language }.coerceAtLeast(0),
                    ) {
                        language = languages[it].code
                        PrefManager.setVal(PrefName.LangSort, language)
                    }
                }
            }
        }
        if (shown.isEmpty() && !(browsing && stores.asking && repositories.isNotEmpty())) item("empty") {
            val (said, more) = when {
                words.isNotBlank() -> text(R.string.extensions_empty_search, words.trim()) to text(R.string.extensions_empty_search_subtitle)
                !browsing -> text(called.noneInstalled) to text(R.string.extensions_empty_installed_subtitle)
                repositories.isEmpty() -> text(called.noRepositories) to text(R.string.extensions_empty_repos_subtitle)
                others.isEmpty() && installed.isNotEmpty() && stores.offers.any { it.type == type } -> text(R.string.extensions_empty_all_installed) to text(R.string.extensions_empty_all_installed_subtitle)
                else -> text(R.string.extensions_empty_available) to "Check the language and your repositories."
            }
            Column(Modifier.padding(vertical = 8.dp), Arrangement.spacedBy(4.dp)) {
                Text(said, style = MaterialTheme.typography.titleMedium)
                Text(more, color = colors.onSurfaceVariant)
                if (words.isBlank()) Box(Modifier.padding(top = 8.dp)) {
                    if (repositories.isEmpty()) Capsule(text(R.string.extensions_empty_add_repository), true, icon = Icons.Add) { managing = true }
                    else if (!browsing) Capsule(text(R.string.extensions_empty_show_available), true) { browsing = true }
                }
            }
        }
        items(shown, { "${it.packageName} ${it.offer?.repository}" }) { ExtensionRow(it, it.packageName in stores.working, problems[it.packageName], { if (called == ExtensionWords.NOVEL) Extensions.novelPlugins.uninstallPlugin(it.packageName) else Extensions.remove(it.packageName) }) { bringIn(it) } }
    }
    if (managing) Repositories(type, repositories, state.offeredRepository?.takeIf { it.type == type }, added = { browsing = true; words = "" }) {
        managing = false
        state.offeredRepository = null
    }
}

@Composable
private fun ExtensionRow(entry: ListedExtension, working: Boolean, problem: String?, remove: () -> Unit, bringIn: () -> Unit) {
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(vertical = 8.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            Box(Modifier.size(40.dp), Alignment.Center) {
                var drawn by remember(entry.icon) { mutableStateOf(false) }
                if (!drawn) Icon(Icons.Extension, contentDescription = null, Modifier.size(24.dp), tint = colors.primary)
                if (entry.icon != null && !PrefManager.getVal<Boolean>(PrefName.SkipExtensionIcons)) {
                    AsyncImage(picture(entry.icon, 96, 96), null, Modifier.fillMaxSize().clip(RoundedCornerShape(9.dp)), onSuccess = { drawn = true })
                }
            }
            Column(Modifier.weight(1f)) {
                Text(entry.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(entry.about, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                problem?.let { Text(text(R.string.installation_failed, it), color = colors.error, style = MaterialTheme.typography.bodySmall) }
            }
            when {
                working -> Box(Modifier.size(36.dp), Alignment.Center) { Working(32.dp) }
                !entry.installed -> Capsule(text(R.string.extensions_row_install), true, onClick = bringIn)
                else -> {
                    if (entry.offer != null) Capsule(text(R.string.extensions_row_update), true, colors.primary, colors.onPrimary, onClick = bringIn)
                    Twice(text(R.string.extensions_row_uninstall), text(R.string.extensions_uninstall_title, entry.name), entry.packageName) { scope.launch(Dispatchers.IO) { remove() } }
                }
            }
        }
        Divider()
    }
}

/** Does it only when it is pressed again: what it takes away may not be easy to get back. */
@Composable
private fun Twice(name: String, question: String, of: Any, act: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var asked by remember(of) { mutableStateOf(false) }
    LaunchedEffect(asked) { if (asked) { delay(SURE_MS); asked = false } }
    if (asked) Capsule(question, true, colors.error, colors.onError) { asked = false; act() }
    else Capsule(name, true, front = colors.error) { asked = true }
}

/** The repositories of one kind, and adding one: what it can do is said before it is added. */
@Composable
internal fun Repositories(type: MediaType, all: List<ExtensionStores.Repository>, offered: OfferedRepository?, added: () -> Unit, close: () -> Unit) {
    val sheet = rememberSheet(close)
    val colors = MaterialTheme.colorScheme
    val browser = LocalUriHandler.current
    var typed by remember { mutableStateOf(offered?.address.orEmpty()) }
    var problem by remember { mutableStateOf<String?>(null) }
    var asked by remember { mutableStateOf(offered?.address) }
    fun ask() {
        problem = RepositoryAddress.problem(typed, type) ?: text(R.string.onboarding_repo_already_added).takeIf { ExtensionStores.has(typed, type) }
        if (problem == null) asked = typed
    }
    Sheet(sheet, {}) {
        val address = asked
        if (address != null) {
            Text(text(R.string.add_repository_question), style = MaterialTheme.typography.titleLarge)
            Text(RepositoryAddress.of(address), color = colors.primary)
            Text(text(R.string.add_repository_warning), color = colors.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp, Alignment.End)) {
                Capsule(text(R.string.cancel), true) { asked = null }
                Capsule(text(R.string.add), true, colors.primary, colors.onPrimary) {
                    ExtensionStores.add(address, type)
                    added()
                    sheet.leave()
                }
            }
            return@Sheet
        }
        Text(text(ExtensionWords.of(type).repositories), style = MaterialTheme.typography.titleLarge)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SmallField(typed, text(R.string.add_repository_hint), Modifier.weight(1f), Icons.Source, enter = ::ask) { typed = it; problem = null }
                Capsule(text(R.string.add), typed.isNotBlank(), colors.primary, colors.onPrimary, onClick = ::ask)
            }
            Text(problem ?: text(R.string.add_repository_desc), color = if (problem != null) colors.error else colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (all.isEmpty()) Text(text(R.string.repositories_empty), color = colors.onSurfaceVariant)
        else Group {
            all.forEachIndexed { index, one ->
                if (index > 0) Divider()
                Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(one.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        ExtensionRepoMetaHelper.cleanShownUrl(one.address).takeIf { it != one.name }?.let { Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                    one.page?.let { page ->
                        Box(Modifier.size(36.dp).clip(controlShape).clickable(role = Role.Button) { browser.openUri(page) }, Alignment.Center) {
                            Icon(Icons.Browser, text(R.string.repo_open_website), Modifier.size(18.dp), tint = colors.onSurfaceVariant)
                        }
                    }
                    Twice(text(R.string.remove), text(R.string.rem_repository), one.address) { ExtensionStores.remove(one) }
                }
            }
        }
    }
}
