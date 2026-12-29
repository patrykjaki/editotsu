package ani.dantotsu.settings.data

import ani.dantotsu.Mapper
import ani.dantotsu.cloudstream.CloudstreamInstalledPlugin
import kotlinx.serialization.builtins.ListSerializer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BetaMigrationFilesTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val serializer = ListSerializer(CloudstreamInstalledPlugin.serializer())

    private fun plugin(root: File, name: String, repo: String = "repo") = CloudstreamInstalledPlugin(
        internalName = name, name = name, version = 1, repositoryUrl = repo,
        filePath = File(root, "Cloudstream/Extensions/$repo/$name.cs3").absolutePath,
    )

    private fun write(root: File, path: String, text: String) =
        File(root, path).apply { parentFile!!.mkdirs() }.writeText(text)

    private fun records(json: String) = Mapper.json.decodeFromString(serializer, json)

    private fun move(beta: File, stable: File, betaRecords: String, stableRecords: String = "[]"): String {
        val out = ByteArrayOutputStream()
        BetaMigrationFiles.export(beta, betaRecords, out)
        val staging = tmp.newFolder()
        BetaMigrationFiles.stage(out.toByteArray().inputStream(), staging)
        return BetaMigrationFiles.install(staging, stable, stableRecords)
    }

    @Test
    fun theHomePictureMovesAlong() {
        val beta = tmp.newFolder("beta-picture")
        val stable = tmp.newFolder("stable-picture")
        write(beta, "home_banner/1766450000000.jpg", "picture")
        write(beta, "home_banner/new.part", "half a picture")
        move(beta, stable, "[]")
        assertEquals("picture", File(stable, "home_banner/1766450000000.jpg").readText())
        assertFalse(File(stable, "home_banner/new.part").exists())
    }

    @Test
    fun privateExtensionsAndPluginsArriveWithTheirRecordsPointingAtTheNewInstall() {
        val beta = tmp.newFolder("beta")
        val stable = tmp.newFolder("stable")
        write(beta, "exts/ext.one.ext", "apk")
        write(beta, "Cloudstream/Extensions/repo/One.cs3", "dex")
        write(beta, "lnreader_plugins/novel/index.js", "js")
        write(beta, "lnreader_plugins/novel/meta.json", "{}")
        write(beta, "animethemes_downloads.json", "not carried")

        val merged = records(move(beta, stable, Mapper.json.encodeToString(serializer, listOf(plugin(beta, "One")))))

        assertEquals("apk", File(stable, "exts/ext.one.ext").readText())
        assertFalse(File(stable, "exts/ext.one.ext").canWrite())
        assertEquals("js", File(stable, "lnreader_plugins/novel/index.js").readText())
        assertFalse(File(stable, "animethemes_downloads.json").exists())
        assertEquals(listOf(plugin(stable, "One")), merged)
        assertTrue(File(merged.single().filePath).isFile)
    }

    @Test
    fun whatIsAlreadyInstalledIsKept() {
        val beta = tmp.newFolder("beta")
        val stable = tmp.newFolder("stable")
        write(beta, "exts/ext.one.ext", "old")
        write(stable, "exts/ext.one.ext", "new")
        val existing = plugin(stable, "One").copy(version = 5)
        write(beta, "Cloudstream/Extensions/repo/One.cs3", "old")
        write(stable, "Cloudstream/Extensions/repo/One.cs3", "new")

        val merged = records(
            move(
                beta, stable,
                Mapper.json.encodeToString(serializer, listOf(plugin(beta, "One"))),
                Mapper.json.encodeToString(serializer, listOf(existing)),
            )
        )

        assertEquals("new", File(stable, "exts/ext.one.ext").readText())
        assertEquals(listOf(existing), merged)
    }

    @Test
    fun recordsWithoutTheirFileAreDropped() {
        val beta = tmp.newFolder("beta")
        val json = Mapper.json.encodeToString(serializer, listOf(plugin(beta, "Gone")))
        assertEquals(emptyList<CloudstreamInstalledPlugin>(), records(move(beta, tmp.newFolder("stable"), json)))
    }

    @Test
    fun pathsThatLeaveTheFolderAreRefused() {
        assertTrue(BetaMigrationFiles.isCarried("exts/a.b.ext"))
        listOf(
            "../exts/a.ext", "exts/../../a.ext", "lnreader_plugins/../shared", "/exts/a.ext",
            "lnreader_plugins/a/..", "exts/a.apk", "databases/app.db", "lnreader_plugins/a\\..\\b/c",
        ).forEach { assertFalse(it, BetaMigrationFiles.isCarried(it)) }

        val zip = ByteArrayOutputStream()
        ZipOutputStream(zip).use {
            it.putNextEntry(ZipEntry("lnreader_plugins/../../escaped"))
            it.write(1)
            it.closeEntry()
        }
        val parent = tmp.newFolder("parent")
        BetaMigrationFiles.stage(zip.toByteArray().inputStream(), File(parent, "staging"))
        assertFalse(parent.walkTopDown().any { it.name == "escaped" })
    }

    @Test
    fun stagedExtensionsCountAsArriving() {
        val staging = tmp.newFolder()
        write(staging, "exts/ext.one.ext", "apk")
        write(
            staging, "lnreader_plugins/novel_one/meta.json",
            """{"id":"novel one","name":"Novel","site":"","lang":"en","version":"1.0","iconUrl":"","jsFilePath":""}""",
        )
        write(staging, "lnreader_plugins/broken/meta.json", "{}")
        assertEquals(setOf("ext.one", "novel one"), BetaMigrationFiles.stagedPackages(staging))
    }
}
