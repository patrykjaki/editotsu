package ani.dantotsu.desktop

import ani.dantotsu.settings.screens.SettingsScreens

/** Every setting of the lists is known here, once, and none is known that isn't there. */
fun main(args: Array<String>) {
    startApp(java.io.File(args[0]))
    val rows = SettingsScreens.all.flatMap { it.rows() }.map { it.id }
    val known = listOf(WORK_HERE, ONLY_ON_PHONES, STILL_MISSING)
    val wrong = rows.filter { id -> known.count { id in it } != 1 }.map { "$it is in ${known.count { one -> it in one }} lists" } +
        known.flatten().filter { it !in rows }.map { "$it isn't a setting" } +
        SettingsScreens.all.flatMap { it.rows() }.filter { it.icon != null && Icons.of(it.icon!!) == null }.map { "${it.id} has no icon" }
    println("${rows.size} settings: ${WORK_HERE.size} work, ${ONLY_ON_PHONES.size} only on phones, ${STILL_MISSING.size} missing")
    wrong.forEach(::println)
    kotlin.system.exitProcess(if (wrong.isEmpty()) 0 else 1)
}
