package ani.dantotsu.cloudstream

import kotlinx.serialization.builtins.ListSerializer
import ani.dantotsu.Mapper
import android.content.Context
import ani.dantotsu.R
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * The repository manifest of the Cloudstream ecosystem (repo.json).
 *
 * This is the same shape the official app reads, so existing repositories work unchanged.
 */
@Serializable
data class CloudstreamRepository(
    @SerialName("iconUrl") val iconUrl: String? = null,
    @SerialName("name") val name: String? = null,
    @SerialName("description") val description: String? = null,
    @SerialName("manifestVersion") val manifestVersion: Int = 1,
    @SerialName("pluginLists") val pluginLists: List<String> = emptyList(),
)

/** One entry of a plugins.json list, i.e. one installable .cs3 plugin. */
@Serializable
data class CloudstreamPlugin(
    @SerialName("url") val url: String,
    @SerialName("name") val name: String,
    @SerialName("internalName") val internalName: String,
    @SerialName("version") val version: Int = 0,
    @SerialName("apiVersion") val apiVersion: Int = 1,
    @SerialName("status") val status: Int = 1,
    @SerialName("authors") val authors: List<String> = emptyList(),
    @SerialName("description") val description: String? = null,
    @SerialName("language") val language: String? = null,
    @SerialName("iconUrl") val iconUrl: String? = null,
    @SerialName("repositoryUrl") val repositoryUrl: String? = null,
    @SerialName("tvTypes") val tvTypes: List<String> = emptyList(),
    @SerialName("fileHash") val fileHash: String? = null,
    @SerialName("fileSize") val fileSize: Long? = null,
)

/** A plugin that is downloaded and loaded from this device. */
@Serializable
data class CloudstreamInstalledPlugin(
    val internalName: String,
    val name: String,
    val version: Int,
    val repositoryUrl: String,
    val pluginUrl: String? = null,
    val iconUrl: String? = null,
    val language: String? = null,
    val description: String? = null,
    val filePath: String,
    val fileHash: String? = null,
) {
    val key: String get() = "$repositoryUrl|$internalName"

    companion object {
        fun parseList(json: String): List<CloudstreamInstalledPlugin> =
            runCatching { Mapper.json.decodeFromString(ListSerializer(serializer()), json) }.getOrDefault(emptyList())
    }
}

/** A plugin of a repository, together with the repository that offers it. */
data class CloudstreamPluginEntry(
    val plugin: CloudstreamPlugin,
    val repositoryUrl: String,
    val repositoryName: String,
) {
    val key: String get() = "$repositoryUrl|${plugin.internalName}"

    fun isFor(installed: CloudstreamInstalledPlugin): Boolean = key == installed.key

    /** A higher version, or the same version with another file (some repositories never count up). */
    fun updates(installed: CloudstreamInstalledPlugin): Boolean = isFor(installed) &&
        (plugin.version > installed.version || plugin.version == installed.version &&
            !plugin.fileHash.isNullOrBlank() && !installed.fileHash.isNullOrBlank() &&
            plugin.fileHash != installed.fileHash)
}

/** What a plugin row shows. Lists name plugins like "SomeSiteProvider" and leave the icon size open. */
object CloudstreamRow {
    fun name(name: String): String = name.removeSuffix("Provider").ifBlank { name }

    fun installFailed(context: Context, name: String, error: Throwable): String = context.getString(
        if (needsCloudstreamApp(error)) R.string.cloudstream_app_only else R.string.cloudstream_install_failed, name(name),
    )

    /** The plugin uses parts of the Cloudstream app that its library, and so this app, doesn't have. */
    internal fun needsCloudstreamApp(error: Throwable): Boolean =
        generateSequence(error) { it.cause }.take(8).any { it is LinkageError }

    fun iconUrl(url: String?): String? = url?.takeIf { it.isNotBlank() }
        ?.replace("%size%", ICON_SIZE)?.replace("%exact_size%", ICON_SIZE)

    private const val ICON_SIZE = "128"
}

/** The two extension ecosystems the Extensions screen can show. */
enum class ExtensionPlatform(val id: String) {
    ANIYOMI("aniyomi"),
    CLOUDSTREAM("cloudstream");

    companion object {
        fun fromId(id: String?): ExtensionPlatform =
            entries.firstOrNull { it.id == id } ?: ANIYOMI
    }
}
