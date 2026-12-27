package ani.dantotsu.guards

import ani.dantotsu.cloudstream.CloudstreamRepositoryManager
import ani.dantotsu.settings.saving.PrefName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Shift-left guardrails for takedown safety, removed legacy dialog libraries,
 * default-empty repo prefs, and F-Droid/Play metadata hygiene.
 */
class ReleaseHygieneGuardTest {

    private fun repoRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        return when {
            File(cwd, "app/src/main/AndroidManifest.xml").exists() -> cwd
            File(cwd, "../app/src/main/AndroidManifest.xml").exists() -> cwd.parentFile
            else -> cwd
        }
    }

    @Test
    fun simpleDialogFragmentsIsCompletelyRemoved() {
        val root = repoRoot()
        val toml = File(root, "gradle/libs.versions.toml").readText()
        val gradle = File(root, "app/build.gradle.kts").readText()
        assertFalse("simpledialogfragments must stay removed from libs.versions.toml", toml.contains("simpledialogfragments"))
        assertFalse("libs.dialogs must stay removed from app/build.gradle.kts", gradle.contains("libs.dialogs"))

        val srcDir = File(root, "app/src/main/java")
        val offending = srcDir.walkTopDown()
            .filter { it.isFile && (it.extension == "kt" || it.extension == "java") }
            .filter { it.readText().contains("eltos.simpledialogfragment") }
            .map { it.relativeTo(root).path }
            .toList()
        assertTrue("Unexpected eltos.simpledialogfragment imports: $offending", offending.isEmpty())
    }

    @Test
    fun allExtensionRepoPrefsDefaultToEmpty() {
        listOf(
            PrefName.AnimeExtensionRepos,
            PrefName.MangaExtensionRepos,
            PrefName.NovelExtensionRepos,
            PrefName.CloudstreamExtensionRepos,
        ).forEach { pref ->
            assertEquals("${pref.name} must default to emptySet()", emptySet<String>(), pref.data.default)
        }
    }

    @Test
    fun cloudstreamResolveUrlRejectsBareShortcodes() {
        listOf("megarepo", "mega", "official", "recloudstream", "keiyoushi", "yuzono").forEach { code ->
            assertNull("Shortcode '$code' must not resolve", CloudstreamRepositoryManager.resolveUrl(code))
        }
    }

    /** The app comes without sources, so its texts never present an extension as its own. */
    @Test
    fun textsNameNoExtensionOfOurs() {
        val texts = File(repoRoot(), "app/src/main/res/values/strings.xml").readText()
        val offending = Regex("""editotsu torrents|\bour(?:s| \w+)? (?:extension|repositor|is on github)""", RegexOption.IGNORE_CASE)
            .findAll(texts).map { it.value }.toList()
        assertEquals(emptyList<String>(), offending)
    }

    @Test
    fun fastlaneMetadataRespectsLimitsAndForbiddenTerms() {
        val metaDir = File(repoRoot(), "fastlane/metadata/android/en-US")
        val title = File(metaDir, "title.txt").readText().trim()
        val shortDesc = File(metaDir, "short_description.txt").readText().trim()
        val fullDesc = File(metaDir, "full_description.txt").readText().trim()

        assertTrue("title exceeds 30 chars", title.length in 1..30)
        assertTrue("short_description exceeds 80 chars", shortDesc.length in 1..80)
        assertTrue("full_description exceeds 4000 chars", fullDesc.length in 1..4000)

        val combined = "$title\n$shortDesc\n$fullDesc".lowercase()
        listOf("torrent", "piracy", "megarepo").forEach { term ->
            assertFalse("Forbidden term '$term' found in fastlane metadata", combined.contains(term))
        }
    }

    @Test
    fun manifestExcludesRestrictedStoragePermissionAndAutoVerify() {
        val manifest = File(repoRoot(), "app/src/main/AndroidManifest.xml").readText()
        assertFalse("MANAGE_EXTERNAL_STORAGE must not be declared", manifest.contains("MANAGE_EXTERNAL_STORAGE"))
        assertFalse("autoVerify must not be declared", manifest.contains("autoVerify=\"true\""))
    }

    @Test
    fun manifestDeclaresBatteryOptimizationPermission() {
        val manifest = File(repoRoot(), "app/src/main/AndroidManifest.xml").readText()
        assertTrue(
            "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS must be declared so onboarding background access works",
            manifest.contains("android.permission.REQUEST_IGNORE_BATTERY_OPTIMIZATIONS"),
        )
    }

    @Test
    fun userFacingStringsContainNoEmDashes() {
        val root = repoRoot()
        val valuesDir = File(root, "app/src/main/res/values")
        val fastlaneDir = File(root, "fastlane/metadata/android/en-US")
        val files = buildList {
            valuesDir.listFiles { f -> f.isFile && f.name.startsWith("strings") && f.extension == "xml" }
                ?.let(::addAll)
            fastlaneDir.listFiles { f -> f.isFile && f.extension == "txt" }
                ?.let(::addAll)
        }
        val offending = files
            .filter { it.readText().contains('\u2014') }
            .map { it.relativeTo(root).path }
        assertTrue("Em dashes found in user-facing copy: $offending", offending.isEmpty())
    }
}
