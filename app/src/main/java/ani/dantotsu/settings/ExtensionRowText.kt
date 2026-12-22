package ani.dantotsu.settings

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Second line of an extension row: "English · 16.10 · 18+ · Yūzōnō". */
object ExtensionRowText {
    const val SEPARATOR = " · "

    /** "14.5": the extension library's version comes first, added when the name lacks it. */
    fun version(libVersion: Double, versionName: String): String {
        val major = libVersion.toLong()
        val lib = if (libVersion == major.toDouble()) "$major" else "$libVersion"
        val hasLib = versionName == "$major" || versionName.startsWith("$major.") || versionName.startsWith(lib)
        return if (hasLib) versionName else "$lib.$versionName"
    }

    /** Whether [repository] is a GitHub repository of [account]; its name alone could be anyone's. */
    fun isFromAccount(repository: String, account: String): Boolean {
        val url = repository.toHttpUrlOrNull() ?: return false
        return account.isNotEmpty() && url.isHttps && url.host in GITHUB_HOSTS &&
            url.pathSegments.first().equals(account, ignoreCase = true)
    }

    private val GITHUB_HOSTS = setOf("github.com", "raw.githubusercontent.com")

    fun versionLine(lang: String, version: String, nsfw: Boolean, repo: String?): String =
        listOf(lang, version, if (nsfw) "18+" else "", repo.orEmpty())
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(SEPARATOR)
}
