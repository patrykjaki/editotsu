package ani.dantotsu.settings.data

import ani.dantotsu.home.HomeBanner
import ani.dantotsu.Mapper
import ani.dantotsu.cloudstream.CloudstreamInstalledPlugin
import ani.dantotsu.parsers.novel.LnReaderInstalledPlugin
import kotlinx.serialization.builtins.ListSerializer
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Extensions and plugins that live inside the app's own files, for the beta-to-stable move.
 * They are not separate Android packages, so the settings backup can only name them and removing
 * the beta deletes them. The beta streams them as a zip; stable unpacks it to a staging folder
 * and puts the files in place once the restore is accepted.
 */
internal object BetaMigrationFiles {

    private const val PRIVATE_EXTENSIONS = "exts"
    private const val CLOUDSTREAM_PLUGINS = "Cloudstream/Extensions"
    private const val NOVEL_PLUGINS = "lnreader_plugins"
    private const val CLOUDSTREAM_RECORDS = "cloudstream_installed.json"

    private val CARRIED = listOf(
        Regex("$PRIVATE_EXTENSIONS/[^/]+\\.ext"),
        Regex("$CLOUDSTREAM_PLUGINS/[^/]+/[^/]+\\.cs3"),
        Regex("$NOVEL_PLUGINS/[^/]+/[^/]+"),
        Regex("${HomeBanner.FOLDER}/\\d+\\.jpg"),
    )
    private val records = ListSerializer(CloudstreamInstalledPlugin.serializer())

    /** True for a relative path that may be carried over; anything that could leave the folder is refused. */
    fun isCarried(path: String): Boolean =
        '\\' !in path && path.split('/').none { it.isBlank() || it == "." || it == ".." } &&
            CARRIED.any { it.matches(path) }

    fun export(filesDir: File, cloudstreamRecords: String, out: OutputStream) {
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(CLOUDSTREAM_RECORDS))
            zip.write(cloudstreamRecords.toByteArray())
            zip.closeEntry()
            listOf(PRIVATE_EXTENSIONS, CLOUDSTREAM_PLUGINS, NOVEL_PLUGINS, HomeBanner.FOLDER)
                .flatMap { File(filesDir, it).walkTopDown().filter(File::isFile) }
                .forEach { file ->
                    val path = file.relativeTo(filesDir).invariantSeparatorsPath
                    if (!isCarried(path)) return@forEach
                    zip.putNextEntry(ZipEntry(path))
                    file.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
        }
    }

    /** Unpacks an [export] into an empty [staging] folder. */
    fun stage(input: InputStream, staging: File) {
        staging.deleteRecursively()
        staging.mkdirs()
        ZipInputStream(input).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || entry.name != CLOUDSTREAM_RECORDS && !isCarried(entry.name)) continue
                val target = File(staging, entry.name)
                target.parentFile?.mkdirs()
                target.outputStream().use { zip.copyTo(it) }
            }
        }
    }

    /** Private extensions (package names), CloudStream plugins (keys) and novel plugins (ids) in [staging]: a restore must not call them missing. */
    fun stagedPackages(staging: File): Set<String> =
        File(staging, PRIVATE_EXTENSIONS).listFiles().orEmpty().map { it.nameWithoutExtension }.toSet() +
            parse(stagedRecords(staging)).map { it.key } +
            File(staging, NOVEL_PLUGINS).listFiles().orEmpty().mapNotNull { dir ->
                runCatching {
                    Mapper.json.decodeFromString<LnReaderInstalledPlugin>(File(dir, "meta.json").readText()).id
                }.getOrNull()
            }

    private fun stagedRecords(staging: File): String =
        File(staging, CLOUDSTREAM_RECORDS).takeIf(File::isFile)?.readText().orEmpty()

    /**
     * Moves the staged files into [filesDir] and returns the Cloudstream records to store.
     * Files and records this install already has win over the staged ones.
     */
    fun install(staging: File, filesDir: File, currentRecords: String): String {
        staging.walkTopDown().filter(File::isFile).toList().forEach { file ->
            val path = file.relativeTo(staging).invariantSeparatorsPath
            if (!isCarried(path)) return@forEach
            val target = File(filesDir, path)
            if (target.exists()) return@forEach
            target.parentFile?.mkdirs()
            if (!file.renameTo(target)) file.copyTo(target)
            // Android 14+ does not load code from a writable file.
            if (!path.startsWith(NOVEL_PLUGINS)) target.setReadOnly()
        }
        val current = parse(currentRecords)
        val carried = parse(stagedRecords(staging))
            .mapNotNull { plugin ->
                // Records hold the beta's absolute path.
                val name = plugin.filePath.substringAfter("/$CLOUDSTREAM_PLUGINS/", "")
                File(filesDir, "$CLOUDSTREAM_PLUGINS/$name").takeIf { name.isNotEmpty() && it.isFile }
                    ?.let { plugin.copy(filePath = it.absolutePath) }
            }
        staging.deleteRecursively()
        val merged = (current + carried).distinctBy { it.repositoryUrl to it.internalName }
        return Mapper.json.encodeToString(records, merged)
    }

    private fun parse(json: String): List<CloudstreamInstalledPlugin> =
        CloudstreamInstalledPlugin.parseList(json)
}
