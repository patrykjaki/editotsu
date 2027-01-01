package ani.dantotsu.extensions

import ani.dantotsu.R
import ani.dantotsu.currContext
import ani.dantotsu.getAppString
import ani.dantotsu.media.MediaType
import ani.dantotsu.parsers.ExtensionRepoMeta
import ani.dantotsu.parsers.ExtensionRepoMetaHelper
import ani.dantotsu.parsers.novel.LnReaderPluginItem
import ani.dantotsu.settings.ExtensionRowText
import ani.dantotsu.settings.RepositoryAddress
import ani.dantotsu.settings.paging.AvailableExtensionMeta
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.util.Logger
import eu.kanade.tachiyomi.extension.api.ExtensionGithubApi
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** The repositories that the person added, what they offer, and putting it in. Follows the Android app's extension managers. */
object ExtensionStores {
    /** An extension that a repository offers. */
    data class Offer(
        val type: MediaType, val name: String, val packageName: String, val versionName: String, val versionCode: Long, val lib: Double,
        val lang: String, val adult: Boolean, val icon: String, val repository: String, val repositoryName: String?, internal val file: String,
        internal val plugin: LnReaderPluginItem? = null,
    ) {
        val version get() = if (plugin != null) versionName else ExtensionRowText.version(lib, versionName)
    }

    data class Repository(val type: MediaType, val address: String, val about: ExtensionRepoMeta?) {
        val name get() = about?.name?.ifBlank { null } ?: about?.shortName?.ifBlank { null } ?: ExtensionRepoMetaHelper.cleanShownUrl(address)
        val page get() = ExtensionRepoMetaHelper.getRepoPageUrl(address, about)
    }

    /** [asking] while the repositories are asked, [working] the packages on their way in. */
    data class State(
        val repositories: List<Repository> = emptyList(), val offers: List<Offer> = emptyList(), val asking: Boolean = false, val working: Set<String> = emptySet(),
    )

    /** How often in a row a repository may say that it moved. */
    private const val MOVES = 2

    private val now = MutableStateFlow(State())
    val state: StateFlow<State> = now

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var asked: Job? = null
    private val api by lazy { ExtensionGithubApi() }
    private val account by lazy { currContext()?.getString(R.string.repo).orEmpty().substringBefore('/') }

    /** How the lists read an [Offer]. */
    val reading = AvailableExtensionMeta<Offer>(
        pkgName = { it.packageName }, name = { it.name }, lang = { it.lang }, repository = { it.repository }, repoName = { it.repositoryName },
        isNsfw = { it.adult }, iconUrl = { it.icon }, displayVersion = { it.version },
        isRecommended = { it.type == MediaType.ANIME && ExtensionRowText.isFromAccount(it.repository, account) },
    )

    /** Asks every repository again. The one before is given up: it may not know the newest address. */
    @Synchronized
    fun refresh(): Job {
        asked?.cancel()
        now.update { it.copy(asking = true, repositories = kept()) }
        return scope.launch { ask() }.also { asked = it }
    }

    fun has(address: String, type: MediaType) = RepositoryAddress.of(address) in addresses(type)

    /** [address] as typed; [RepositoryAddress.problem] says beforehand whether it can be one. */
    fun add(address: String, type: MediaType) {
        PrefManager.setVal(RepositoryAddress.prefFor(type), addresses(type) + RepositoryAddress.of(address))
        refresh()
    }

    /** What was installed from it stays. */
    fun remove(repository: Repository) {
        PrefManager.setVal(RepositoryAddress.prefFor(repository.type), addresses(repository.type) - repository.address)
        now.update { it.copy(offers = it.offers.filterNot { offer -> offer.type == repository.type && offer.repository == repository.address }) }
        refresh()
    }

    /** Downloads [offer] and puts it in. Throws with a reason when that isn't possible. */
    suspend fun install(offer: Offer) = holding(offer.packageName) { bring(offer) }

    /**
     * What [offers] have that is newer than what is installed, by package: only from the repository it came from, when that is known.
     */
    fun updates(offers: List<Offer>): Map<String, Offer> {
        val installed = Extensions.anime.value.map { Installed(MediaType.ANIME, it.pkgName, it.versionName, it.versionCode, it.libVersion) } +
            Extensions.manga.value.map { Installed(MediaType.MANGA, it.pkgName, it.versionName, it.versionCode, it.libVersion) }
        return installed.mapNotNull { one ->
            ExtensionRepoMetaHelper.selectOriginEntry(
                offers.filter { it.type == one.type }, one.packageName, ExtensionRepoMetaHelper.getInstalledRepo(one.packageName), Offer::packageName, Offer::repository,
            )?.takeIf { ExtensionRepoMetaHelper.isUpdate(one.versionName, one.versionCode, one.lib, it.versionName, it.versionCode, it.lib) }?.let { one.packageName to it }
        }.toMap() + Extensions.novels.value.mapNotNull { one ->
            ExtensionRepoMetaHelper.selectOriginEntry(offers.filter { it.type == MediaType.NOVEL }, one.id, ExtensionRepoMetaHelper.getInstalledRepo(one.id), Offer::packageName, Offer::repository)
                ?.takeIf { it.plugin != null && Extensions.novelPlugins.isNewerVersion(it.versionName, one.version) }?.let { one.id to it }
        }
    }

    /**
     * Updates [packages]. The repositories are asked first: they replace their files with every release, so one from an older list may be
     * gone. Returns what went wrong, by package.
     */
    suspend fun update(packages: Set<String>): Map<String, String> = holding(*packages.toTypedArray()) {
        refresh().join()
        val newer = updates(now.value.offers)
        buildMap {
            packages.mapNotNull(newer::get).forEach {
                try {
                    bring(it)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    put(it.packageName, Extensions.reason(e))
                } catch (e: LinkageError) {
                    put(it.packageName, Extensions.reason(e))
                }
            }
        }
    }

    private class Installed(val type: MediaType, val packageName: String, val versionName: String, val versionCode: Long, val lib: Double)

    private suspend fun <T> holding(vararg packages: String, work: suspend () -> T): T {
        now.update { it.copy(working = it.working + packages) }
        try {
            return work()
        } finally {
            now.update { it.copy(working = it.working - packages.toSet()) }
        }
    }

    private suspend fun bring(offer: Offer) = withContext(Dispatchers.IO) {
        offer.plugin?.let { plugin ->
            if (!Extensions.novelPlugins.installPlugin(plugin)) throw IOException(getAppString(R.string.themes_download_failed))
            return@withContext ExtensionRepoMetaHelper.saveInstalledExtensionRepo(offer.packageName, offer.repository, offer.repositoryName)
        }
        val file = File.createTempFile("extension", ".apk")
        try {
            val answer = Injekt.get<NetworkHelper>().client.newCall(GET(offer.file)).awaitSuccess()
            answer.body.byteStream().use { from -> file.outputStream().use { from.copyTo(it) } }
            Extensions.add(file, offer.packageName)
            ExtensionRepoMetaHelper.saveInstalledExtensionRepo(offer.packageName, offer.repository, offer.repositoryName)
        } catch (e: IOException) {
            // Only what happened: an address could hold a key.
            Logger.log("Extension ${offer.packageName} not installed: ${e.javaClass.simpleName}")
            throw e
        } finally {
            file.delete()
        }
    }

    private suspend fun ask() {
        // One may have moved: then its new address is kept, and what it offers has to carry that one.
        for (again in 0..MOVES) {
            val before = kept().map { it.address }.toSet()
            val offers = coroutineScope {
                listOf(
                    async { api.findAnimeExtensions().map { it.run { Offer(MediaType.ANIME, name, pkgName, versionName, versionCode, libVersion, lang, isNsfw, iconUrl, repository, repoName, api.getAnimeApkUrl(this)) } } },
                    async { api.findMangaExtensions().map { it.run { Offer(MediaType.MANGA, name, pkgName, versionName, versionCode, libVersion, lang, isNsfw, iconUrl, repository, repoName, api.getMangaApkUrl(this)) } } },
                    async { novels() },
                ).awaitAll().flatten()
            }
            // The answers brought the names along.
            val repositories = kept()
            now.update { it.copy(repositories = repositories, offers = offers) }
            if (repositories.map { it.address }.toSet() == before) break
        }
        now.update { it.copy(asking = false) }
    }

    /** One repository after another: a plugin doesn't say which it came from. */
    private suspend fun novels() = addresses(MediaType.NOVEL).flatMap { address ->
        val name = ExtensionRepoMetaHelper.getRepoBadgeName(address)
        Extensions.novelPlugins.findAvailablePlugins(listOf(address)).map { it.run { Offer(MediaType.NOVEL, this.name, id, version, 0, 0.0, lang, false, iconUrl, address, name, url, this) } }
    }

    private fun addresses(type: MediaType) = PrefManager.getVal<Set<String>>(RepositoryAddress.prefFor(type)).toSet()

    private fun kept() = listOf(MediaType.ANIME, MediaType.MANGA, MediaType.NOVEL).flatMap { type ->
        addresses(type).map { Repository(type, it, ExtensionRepoMetaHelper.getCachedMeta(it)) }.sortedBy { it.name.lowercase() }
    }
}
