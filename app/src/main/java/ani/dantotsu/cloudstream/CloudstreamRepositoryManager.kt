package ani.dantotsu.cloudstream

import android.content.Context
import ani.dantotsu.Mapper
import ani.dantotsu.okHttpClient
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.security.MessageDigest

/**
 * Cloudstream repository handling, independent of the Aniyomi repositories.
 *
 * A repository is a repo.json file that points at one or more plugins.json lists (the official
 * Cloudstream format). Only the URLs the user adds are stored; nothing is added by default.
 * The manifests are fetched again when the extension lists are refreshed.
 */
object CloudstreamRepositoryManager {

    private const val MAX_RESPONSE_BYTES = 2 * 1024 * 1024
    private const val BUILDS = "builds"
    private val USER_REPO = Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+")

    // SHA-256 digests of the two legacy seeded repository URLs removed before 1.0.
    private val LEGACY_SEEDED_SHA256 = setOf(
        "ea4f0ec71b2e56dbb28f2b410c31cfe9e7c4096ea76a206eef87e0e9b4b51979",
        "867ef258e534230c6fecbcd7d8d689527cb9c657b00a0df2fd006d9aadfd951c",
    )

    /** The repository URLs the user added, in the order they were added. */
    fun repositories(): List<String> {
        val stored: Set<String> = PrefManager.getVal(PrefName.CloudstreamExtensionRepos)
        return stored.toList()
    }

    /** True when a URL [input] can stand for is already saved. */
    fun hasRepository(input: String): Boolean {
        val saved = repositories()
        return candidates(input).any { it in saved }
    }

    /**
     * Older builds added two default repositories on first start. Users must add
     * their own repositories, so remove that pair once when the user did not change the list.
     */
    fun removeSeededDefaults() {
        if (PrefManager.getVal<Boolean>(PrefName.CloudstreamReposSeeded)) return
        val current: Set<String> = PrefManager.getVal(PrefName.CloudstreamExtensionRepos)
        if (current.map(::sha256Hex).toSet() == LEGACY_SEEDED_SHA256) {
            PrefManager.setVal(PrefName.CloudstreamExtensionRepos, emptySet<String>())
        }
        PrefManager.setVal(PrefName.CloudstreamReposSeeded, true)
    }

    private fun sha256Hex(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /**
     * Turns user input into a repo.json URL. Accepts a full link, a github.com link, or a
     * `user/repo` path.
     */
    fun resolveUrl(input: String): String? {
        val text = input.trim()
        if (text.isEmpty()) return null
        val candidate = when {
            text.startsWith("http://", true) || text.startsWith("https://", true) -> text
            text.startsWith("cloudstreamrepo://", true) -> {
                val rest = text.substring("cloudstreamrepo://".length)
                if (rest.startsWith("http://", true) || rest.startsWith("https://", true)) rest
                else "https://$rest"
            }
            text.startsWith("github.com/", true) -> "https://$text"
            USER_REPO.matches(text) -> "https://raw.githubusercontent.com/$text/$BUILDS/repo.json"
            else -> return null
        }
        return normalizeGithubBlob(candidate).removeSuffix("/")
    }

    /** Where to look for [input]: a `user/repo` path keeps its list on the builds branch, or else on the default one. */
    internal fun candidates(input: String): List<String> {
        val url = resolveUrl(input) ?: return emptyList()
        val isPath = USER_REPO.matches(input.trim())
        return if (isPath) listOf(url, url.replace("/$BUILDS/repo.json", "/HEAD/repo.json")) else listOf(url)
    }

    private fun normalizeGithubBlob(url: String): String {
        val uri = runCatching { URI(url) }.getOrNull() ?: return url
        val host = uri.host ?: return url
        val path = uri.rawPath ?: return url
        return if (host.equals("github.com", true) && path.contains("/blob/")) {
            val rawPath = path.replaceFirst("/blob/", "/")
            URI(uri.scheme ?: "https", uri.userInfo, "raw.githubusercontent.com", uri.port, rawPath, uri.rawQuery, uri.rawFragment).toString()
        } else {
            url
        }
    }

    /**
     * Adds a repository. Returns null when the link does not resolve, does not read as a
     * repository manifest, or contains no plugin lists.
     */
    suspend fun addRepository(input: String): CloudstreamRepository? {
        val (url, repo) = candidates(input).firstNotNullOfOrNull { url -> readRepository(url)?.let { url to it } } ?: return null
        val current = repositories().toMutableList()
        if (!current.contains(url)) current.add(url)
        PrefManager.setVal(PrefName.CloudstreamExtensionRepos, current.toSet())
        return repo
    }

    private suspend fun readRepository(url: String): CloudstreamRepository? = try {
        parseRepository(url).takeIf { it.pluginLists.isNotEmpty() }
            .also { if (it == null) Logger.log("Cloudstream: manifest at $url has no pluginLists") }
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Logger.log("Cloudstream: cannot read $url: ${t.message}")
        null
    }

    /** Removes a repository and the plugins that came from it. */
    suspend fun removeRepository(url: String) {
        val current = repositories().toMutableList()
        current.remove(url)
        PrefManager.setVal(PrefName.CloudstreamExtensionRepos, current.toSet())
        CloudstreamExtensionManager.removePluginsOfRepository(url)
    }

    suspend fun parseRepository(url: String): CloudstreamRepository {
        val text = fetchText(url)
        return Mapper.json.decodeFromString(CloudstreamRepository.serializer(), text)
    }

    /** Reads every plugin of every added repository. */
    suspend fun fetchPlugins(): List<CloudstreamPluginEntry> {
        val entries = mutableListOf<CloudstreamPluginEntry>()
        for (repoUrl in repositories()) {
            try {
                val repo = parseRepository(repoUrl)
                val repoName = repo.name?.takeIf { it.isNotBlank() } ?: repoUrl
                for (listUrl in repo.pluginLists) {
                    val absolute = resolve(repoUrl, listUrl)
                    val plugins = try {
                        val text = fetchText(absolute)
                        Mapper.json.decodeFromString(
                            ListSerializer(CloudstreamPlugin.serializer()), text,
                        )
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Logger.log("Cloudstream: cannot read $absolute: ${t.message}")
                        emptyList()
                    }
                    plugins.forEach { plugin ->
                        entries += CloudstreamPluginEntry(
                            plugin = plugin,
                            repositoryUrl = repoUrl,
                            repositoryName = repoName,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Logger.log("Cloudstream: cannot read repository $repoUrl: ${t.message}")
            }
        }
        return entries.distinctBy { it.key }
    }

    /** Where downloaded plugins of this repository live. */
    fun pluginDirectory(context: Context): File =
        File(context.filesDir, "Cloudstream/Extensions")

    internal fun resolve(base: String, reference: String): String =
        runCatching { URI(base).resolve(reference).toString() }.getOrDefault(reference)

    private const val MAX_NAME = 80

    internal fun sanitize(name: String): String {
        val cleaned = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        // Two long addresses may differ only at the end, so a cut name also says which one it was.
        return if (cleaned.length <= MAX_NAME) cleaned.ifBlank { "repo" }
        else cleaned.take(MAX_NAME - 9) + "_" + "%08x".format(name.hashCode())
    }

    internal suspend fun fetchText(url: String): String = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Editotsu")
            .build()
        okHttpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val stream = response.body.byteStream()
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read == -1) break
                total += read
                if (total > MAX_RESPONSE_BYTES) throw IOException("Response too large")
                out.write(buffer, 0, read)
            }
            out.toString(Charsets.UTF_8.name())
        }
    }
}
