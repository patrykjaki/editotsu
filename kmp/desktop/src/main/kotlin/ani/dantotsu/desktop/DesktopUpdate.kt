package ani.dantotsu.desktop

import ani.dantotsu.others.AppUpdatePolicy
import kotlinx.serialization.json.*

/** A release must have a package for this platform. The link opens its release notes. */
internal fun desktopUpdate(
    current: String, response: String, os: String = System.getProperty("os.name"), arch: String = System.getProperty("os.arch"),
): Pair<String, String>? {
    val installed = requireNotNull(AppUpdatePolicy.parseVersion(current))
    val candidates = Json.parseToJsonElement(response).jsonArray.mapNotNull { item ->
        val release = item.jsonObject
        if (release["draft"]?.jsonPrimitive?.boolean == true || release["prerelease"]?.jsonPrimitive?.boolean == true) return@mapNotNull null
        val tag = release["tag_name"]?.jsonPrimitive?.content ?: return@mapNotNull null
        val version = runCatching { AppUpdatePolicy.parseVersion(tag) }.getOrNull() ?: return@mapNotNull null
        if (version <= installed || version.qualifierRank != 3) return@mapNotNull null
        val packages = release["assets"]?.jsonArray.orEmpty()
        if (packages.none { asset -> matchesPackage(asset.jsonObject["name"]?.jsonPrimitive?.content.orEmpty(), os, arch) }) return@mapNotNull null
        version to tag
    }
    val tag = candidates.maxByOrNull { it.first }?.second ?: return null
    return tag to "https://github.com/patrykjaki/editotsu/releases/tag/$tag"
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
