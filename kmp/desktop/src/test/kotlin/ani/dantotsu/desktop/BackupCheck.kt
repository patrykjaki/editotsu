package ani.dantotsu.desktop

import ani.dantotsu.currContext
import ani.dantotsu.extensions.AndroidLayer
import ani.dantotsu.settings.data.BackupFile
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.saving.internal.BackupParts
import ani.dantotsu.settings.saving.internal.BackupSection
import ani.dantotsu.settings.saving.internal.Location
import ani.dantotsu.settings.saving.internal.PreferencePackager
import java.io.File
import java.util.Properties
import kotlin.system.exitProcess

/** A backup made here has everything in it with the kinds Android needs, and comes back the same. Its folder has to be empty. */
fun main(args: Array<String>) {
    val folder = File(args[0]).apply { deleteRecursively() }
    // As saved by a version that didn't write kinds down.
    File(folder, "settings").mkdirs()
    File(folder, "settings/ani.dantotsu.ui.xml").outputStream().use { Properties().apply { putAll(mapOf("CoverShape" to "2", "CoverTitles" to "false", "AnimationSpeed" to "0.75")) }.storeToXML(it, null) }
    AndroidLayer.start(folder)
    var bad = 0
    fun same(what: String, is_: Any?, should: Any?) {
        if (is_ == should && is_?.javaClass == should?.javaClass) return
        bad++
        println("$what: $is_ (${is_?.javaClass?.simpleName}) instead of $should (${should?.javaClass?.simpleName})")
    }
    val context = currContext()!!
    fun all(location: Location) = context.getSharedPreferences(location.location, 0).all.toMap()

    same("old number", all(Location.UI)["CoverShape"], 2)
    same("old switch", all(Location.UI)["CoverTitles"], false)
    same("old fraction", all(Location.UI)["AnimationSpeed"], 0.75f)

    PrefManager.setVal(PrefName.NewestFirst, true)
    PrefManager.setVal(PrefName.HomeLayoutOrder, listOf(3, 1, 2))
    PrefManager.setCustomVal("a_position", 9_876_543_210L)
    PrefManager.setCustomVal("a_word", "true story")
    PrefManager.setCustomVal("a_digit_word", "42")
    PrefManager.setCustomVal("a_switch", true)
    context.getSharedPreferences("source_7", 0).edit().putStringSet("servers", mutableSetOf("one", "two")).putStringSet("none", mutableSetOf()).putInt("quality", 720).commit()
    BackupParts.logins = { mapOf("AnilistToken" to "made-up") }
    val before = Location.entries.associateWith(::all)
    val source = context.getSharedPreferences("source_7", 0).all.toMap()
    same("set", source["servers"], hashSetOf("one", "two"))
    same("empty set", source["none"], hashSetOf<String>())
    same("kinds stay hidden", before.values.flatMap { it.keys }.any { "kind" in it }, false)

    val plain = BackupFile.create(setOf(BackupSection.Settings, BackupSection.Extensions, BackupSection.History), null).decodeToString()
    same("login in an open file", "made-up" in plain, false)
    val key = BackupFile.password("secret")
    val locked = BackupFile.create(BackupSection.entries.toSet(), key)
    same("readable without password", "AnilistToken" in locked.decodeToString(), false)
    same("wrong password", runCatching { BackupFile.decrypt(locked, BackupFile.password("other")) }.getOrNull()?.startsWith("{") ?: false, false)
    val opened = BackupFile.decrypt(locked, BackupFile.password("secret"))
    same("login in the locked file", "made-up" in opened, true)

    PrefManager.setVal(PrefName.NewestFirst, false)
    PrefManager.setVal(PrefName.CoverShape, 0)
    PrefManager.setCustomVal("a_position", 1L)
    context.getSharedPreferences("source_7", 0).edit().clear().commit()
    same("broken file", PreferencePackager.unpack("{\"format\":"), false)
    same("restored", PreferencePackager.unpack(opened), true)
    for (location in listOf(Location.General, Location.UI, Location.Player, Location.Reader)) before.getValue(location).forEach { (name, value) -> same(name, all(location)[name], value) }
    listOf("a_position", "a_word", "a_digit_word", "a_switch").forEach { same(it, all(Location.Irrelevant)[it], before.getValue(Location.Irrelevant)[it]) }
    source.forEach { (name, value) -> same("source $name", context.getSharedPreferences("source_7", 0).all[name], value) }
    same("login back", all(Location.Protected)["AnilistToken"], "made-up")

    PrefManager.setVal(PrefName.AutoBackupInterval, 0)
    same("off", Backups.isDue(Long.MAX_VALUE / 2), false)
    PrefManager.setVal(PrefName.AutoBackupInterval, 3)
    PrefManager.setVal(PrefName.AutoBackupMaxCopies, 2)
    val kept = folder.resolve("kept").apply { mkdirs() }
    listOf("2026-01-01_00-00", "2026-01-02_00-00").forEachIndexed { at, day -> kept.resolve("editotsu_autobackup_$day.ani").apply { writeText("x"); setLastModified(1_000_000L * (at + 1)) } }
    kept.resolve("mine.ani").writeText("x")
    same("due", Backups.isDue(System.currentTimeMillis()), true)
    Backups.make(kept)
    same("due again at once", Backups.isDue(System.currentTimeMillis()), false)
    same("how many stay", kept.list()!!.sorted().let { it.size to ("mine.ani" in it && "editotsu_autobackup_2026-01-01_00-00.ani" !in it) }, 3 to true)
    same("login in an automatic one", kept.listFiles()!!.any { "made-up" in it.readText() }, false)
    println("backups: $bad bad")
    exitProcess(if (bad == 0) 0 else 1)
}
