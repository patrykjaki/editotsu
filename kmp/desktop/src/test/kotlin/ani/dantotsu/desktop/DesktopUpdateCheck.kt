package ani.dantotsu.desktop

internal fun checkDesktopUpdate() {
    fun release(tag: String, name: String) = """{"tag_name":"$tag","assets":[{"name":"Editotsu-$name"}]}"""
    val releases = listOf(
        release("v1.0.0", "mac.dmg"), release("v3.0.0", "google.apk"), release("v2.1.0", "linux-x64.tar.gz"),
        release("v2.0.1", "mac-arm64.dmg"), release("v2.0.8", "mac-x64.dmg"), release("v2.10.0", "windows.zip"),
        release("v2.9.0", "windows.msi"), release("v4.0.0", "windows-test.zip"), release("v3.0.0-beta01", "mac.dmg"),
    ).joinToString(",", "[", "]")
    fun latest(os: String, arch: String, current: String = "2.0.0") = desktopUpdate(current, releases, os, arch)?.tag
    check(latest("Mac OS X", "aarch64") == "v2.0.1")
    check(latest("Mac OS X", "aarch64", "2.0.1+local") == null)
    check(latest("Mac OS X", "x86_64") == "v2.0.8")
    check(latest("Windows 11", "amd64") == "v2.10.0")
    check(latest("Linux", "aarch64") == null)
    check(latest("Linux", "amd64", "2.1.0-rc02") == "v2.1.0")
    // A stable version stays with stable ones. Before that, everything newer is offered.
    fun made(tag: String, prerelease: Boolean, digest: String? = "sha256:${"a".repeat(64)}") = buildString {
        append("""{"tag_name":"$tag","prerelease":$prerelease,"body":"# Editotsu\n- **New:**\n  - [Songs](https://example.org)","assets":[{"name":"Editotsu-${tag.drop(1)}-windows-x64-setup.exe","browser_download_url":"https://example.org/$tag.exe","size":7""")
        append(if (digest == null) "}]}" else ""","digest":"$digest"}]}""")
    }
    fun newest(current: String, vararg made: String) = desktopUpdate(current, made.joinToString(",", "[", "]"), "Windows 11", "amd64")
    val two = made("v2.0.0-alpha02", true)
    check(newest("2.0.0", two, made("v2.0.1-rc01", true)) == null)
    check(newest("2.0.0-alpha01", two)?.version == "2.0.0-alpha02")
    check(newest("2.0.0-alpha01", two, made("v2.0.0-beta01", true), made("v2.0.0", false), made("v2.0.0-rc01", true))?.tag == "v2.0.0")
    check(newest("2.0.0-alpha02", two) == null)
    check(newest("2.0.0-alpha01", two)?.installer?.sha256 == "a".repeat(64))
    // Without a sum, or with a strange one, there is only the page.
    check(newest("2.0.0-alpha01", made("v2.0.0-alpha02", true, null)).let { it != null && it.installer == null })
    check(newest("2.0.0-alpha01", made("v2.0.0-alpha02", true, "md5:1"))?.installer == null)
    val lines = changelog(checkNotNull(newest("2.0.0-alpha01", two)).notes)
    check(lines == listOf(ChangelogLine(ChangelogLine.Kind.ITEM, "**New:**"), ChangelogLine(ChangelogLine.Kind.ITEM, "[Songs](https://example.org)", 1)))
    println("Desktop update checks passed")
}
