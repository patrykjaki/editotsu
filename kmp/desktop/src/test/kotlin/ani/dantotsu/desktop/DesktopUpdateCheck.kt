package ani.dantotsu.desktop

internal fun checkDesktopUpdate() {
    fun release(tag: String, name: String) = """{"tag_name":"$tag","assets":[{"name":"Editotsu-$name"}]}"""
    val releases = listOf(
        release("v1.0.0", "mac.dmg"), release("v3.0.0", "google.apk"), release("v2.1.0", "linux-x64.tar.gz"),
        release("v2.0.1", "mac-arm64.dmg"), release("v2.0.8", "mac-x64.dmg"), release("v2.10.0", "windows.zip"),
        release("v2.9.0", "windows.msi"), release("v4.0.0", "windows-test.zip"), release("v3.0.0-beta01", "mac.dmg"),
    ).joinToString(",", "[", "]")
    fun latest(os: String, arch: String, current: String = "2.0.0") = desktopUpdate(current, releases, os, arch)?.first
    check(latest("Mac OS X", "aarch64") == "v2.0.1")
    check(latest("Mac OS X", "aarch64", "2.0.1+local") == null)
    check(latest("Mac OS X", "x86_64") == "v2.0.8")
    check(latest("Windows 11", "amd64") == "v2.10.0")
    check(latest("Linux", "aarch64") == null)
    check(latest("Linux", "amd64", "2.1.0-rc02") == "v2.1.0")
    println("Desktop update checks passed")
}
