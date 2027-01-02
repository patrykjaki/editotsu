package ani.dantotsu.desktop

import ani.dantotsu.currContext
import ani.dantotsu.okHttpClient
import ani.dantotsu.others.AppUpdatePolicy
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.util.Logger
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.awaitSuccess
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlin.system.exitProcess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*

/** A newer version that has a package for this platform. [notes] are the words of its release, in Markdown. */
internal class DesktopUpdate(val tag: String, val notes: String, val installer: Installer?) {
    val version = tag.removePrefix("v")
    val page = "https://github.com/patrykjaki/editotsu/releases/tag/$tag"

    /** What updates the app by itself, with the size in bytes and the SHA-256 that GitHub gives for it. */
    class Installer(val address: String, val size: Long, val sha256: String)
}

/** A stable version only follows stable ones. Any other follows everything that is newer, as they are all the same program here. */
internal fun desktopUpdate(
    current: String, response: String, os: String = System.getProperty("os.name"), arch: String = System.getProperty("os.arch"),
): DesktopUpdate? {
    val installed = requireNotNull(AppUpdatePolicy.parseVersion(current))
    return Json.parseToJsonElement(response).jsonArray.mapNotNull { item ->
        val release = item.jsonObject
        fun says(what: String) = release[what]?.jsonPrimitive?.booleanOrNull == true
        val tag = release["tag_name"]?.jsonPrimitive?.content ?: return@mapNotNull null
        val version = AppUpdatePolicy.parseVersion(tag) ?: return@mapNotNull null
        if (says("draft") || version <= installed || installed.qualifierRank == STABLE && (says("prerelease") || version.qualifierRank != STABLE)) return@mapNotNull null
        val packages = release["assets"]?.jsonArray.orEmpty().map { it.jsonObject }
            .filter { matchesPackage(it["name"]?.jsonPrimitive?.content.orEmpty(), os, arch) }
        if (packages.isEmpty()) return@mapNotNull null
        version to DesktopUpdate(tag, release["body"]?.jsonPrimitive?.contentOrNull.orEmpty(), packages.firstNotNullOfOrNull(::installer))
    }.maxByOrNull { it.first }?.second
}

private const val STABLE = 3
private val SHA256 = Regex("sha256:([0-9a-f]{64})")

private fun installer(file: JsonObject): DesktopUpdate.Installer? {
    if (file["name"]?.jsonPrimitive?.content?.endsWith("-windows-x64-setup.exe") != true) return null
    val sum = SHA256.matchEntire(file["digest"]?.jsonPrimitive?.contentOrNull.orEmpty())?.groupValues?.get(1) ?: return null
    return DesktopUpdate.Installer(file["browser_download_url"]?.jsonPrimitive?.contentOrNull ?: return null, file["size"]?.jsonPrimitive?.longOrNull ?: return null, sum)
}

private fun matchesPackage(name: String, os: String, arch: String): Boolean {
    val file = name.lowercase()
    val words = file.split(Regex("[^a-z0-9]+"))
    if ("editotsu" !in words || words.any { it in setOf("test", "symbols", "debug", "source", "android") }) return false
    val arm = words.any { it == "arm64" || it == "aarch64" }
    val intel = words.any { it == "amd64" || it == "x64" } || "x86_64" in file
    if (arm && arch !in setOf("arm64", "aarch64") || intel && arch !in setOf("amd64", "x86_64", "x64")) return false
    val archive = file.endsWith(".zip") || file.endsWith(".tar.gz") || file.endsWith(".tar.xz")
    return when {
        os.startsWith("Mac") -> file.endsWith(".dmg") || file.endsWith(".pkg") || archive && words.any { it in setOf("mac", "macos", "darwin") }
        os.startsWith("Windows") -> file.endsWith(".msi") || file.endsWith(".exe") || archive && words.any { it in setOf("win", "windows") }
        os == "Linux" -> file.endsWith(".appimage") || file.endsWith(".flatpak") || archive && "linux" in words
        else -> false
    }
}

/** Looks for a newer version, and where the installer put the app, brings it too. [leave] ends what is open before the app goes. */
class Updates internal constructor(private val scope: CoroutineScope, private val leave: () -> Unit) {
    val current: String = System.getProperty("jpackage.app-version") ?: "2.0.0"
    private val releases = "https://api.github.com/repos/patrykjaki/editotsu/releases?per_page=100"

    /** Where the installer put this copy. Null for any other, which can only be sent to the release's page. */
    private val installed: File? = System.getProperty("editotsu.exe")?.let { File(it).parentFile }?.takeIf { it.resolve("Uninstall.exe").isFile }
    val canInstall get() = installed != null

    /** A Flatpak is brought up to date by the software center. */
    val looks = System.getenv("FLATPAK_ID") == null

    internal var found by mutableStateOf<DesktopUpdate?>(null)
        private set

    /** The sheet about [found] is open. */
    var shown by mutableStateOf(false)
        private set
    var checking by mutableStateOf(false)
        private set

    /** How much of it is here, from 0 to 1. Null while nothing is being downloaded. */
    var part by mutableStateOf<Float?>(null)
        private set
    var failed by mutableStateOf(false)
        private set
    private var job: Job? = null

    /** At the start, as on the phone: only if it is wanted, and not for a version that somebody doesn't want to hear of. */
    fun checkQuietly() {
        folder().deleteRecursively()
        if (!canInstall || !PrefManager.getVal<Boolean>(PrefName.CheckUpdate) || PrefManager.getVal(PrefName.OfflineMode)) return
        check({}) { if (it != null && it.installer != null && !isUnwanted(it)) shown = true }
    }

    internal fun check(failed: () -> Unit, done: (DesktopUpdate?) -> Unit) {
        if (checking || part != null) return
        checking = true
        scope.launch {
            try {
                val newest = withContext(Dispatchers.IO) {
                    desktopUpdate(current, okHttpClient.newCall(GET(releases)).awaitSuccess().use { it.body.string() })
                }
                found = newest
                done(newest)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.log("Updates: $e")
                failed()
            } finally {
                checking = false
            }
        }
    }

    fun show() { failed = false; shown = true }

    fun close() {
        job?.cancel()
        shown = false
    }

    internal fun isUnwanted(update: DesktopUpdate) = PrefManager.getCustomVal(unwanted(update), false)
    internal fun setUnwanted(update: DesktopUpdate, on: Boolean) = PrefManager.setCustomVal(unwanted(update), on)

    /** The same name as on the phone. */
    private fun unwanted(update: DesktopUpdate) = "dont_ask_for_update_${update.version}"

    /** Downloads the installer and leaves the rest to it. It waits for the app's end, and opens the new one. */
    internal fun install(installer: DesktopUpdate.Installer) {
        val folder = installed ?: return
        if (job?.isActive == true) return
        failed = false
        part = 0f
        job = scope.launch {
            try {
                val setup = withContext(Dispatchers.IO) { download(installer) }
                withContext(Dispatchers.IO) {
                    ProcessBuilder(setup.path, "/UPDATE").apply { environment()["EDITOTSU_FOLDER"] = folder.path }.start()
                }
                leave()
                exitProcess(0)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.log("Updates: $e")
                failed = true
            } finally {
                part = null
            }
        }
    }

    private fun folder() = File(checkNotNull(currContext()).cacheDir, "update")

    private suspend fun download(from: DesktopUpdate.Installer): File {
        val setup = folder().apply { mkdirs() }.resolve("Editotsu-setup.exe")
        val sum = MessageDigest.getInstance("SHA-256")
        try {
            okHttpClient.newCall(GET(from.address)).awaitSuccess().use { response ->
                var here = 0L
                setup.outputStream().use { out ->
                    val input = response.body.byteStream()
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val count = input.read(buffer)
                        if (count < 0) break
                        out.write(buffer, 0, count)
                        sum.update(buffer, 0, count)
                        here += count
                        if (here > from.size) throw IOException("More than GitHub has")
                        part = here.toFloat() / from.size
                    }
                }
            }
            if (sum.digest().toHexString() != from.sha256) throw IOException("Not the file that GitHub has")
            return setup
        } catch (e: Exception) {
            setup.delete()
            throw e
        }
    }
}
