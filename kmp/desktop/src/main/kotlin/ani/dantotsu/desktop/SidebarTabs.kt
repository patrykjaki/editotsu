package ani.dantotsu.desktop

import ani.dantotsu.sections.RowList
import ani.dantotsu.sections.SectionOrder
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName

/** The pages in the sidebar. Searching has its own field, and Home always stays. One that comes with a newer version is shown behind the one it follows. */
object SidebarTabs {
    private const val ORDER = "desktop_sidebar_order"
    private const val HIDDEN = "desktop_sidebar_hidden"
    private val all get() = Tab.entries - Tab.SEARCH

    fun load(): RowList<Tab> {
        fun read(key: String) = SectionOrder.read(PrefManager.getCustomVal(key, "")).mapNotNull { name -> all.find { it.name == name } }
        return RowList(SectionOrder.complete(read(ORDER), all), read(HIDDEN) - Tab.HOME, keepsPlace = true)
    }

    fun save(tabs: RowList<Tab>) {
        PrefManager.setCustomVal(ORDER, SectionOrder.write(tabs.order.map { it.name }))
        PrefManager.setCustomVal(HIDDEN, SectionOrder.write(tabs.hidden.map { it.name }))
    }

    /** As [shown] is, in that order; those that aren't in it are hidden. */
    fun save(shown: List<Tab>) = save(load().apply {
        all.forEach { set(it, it in shown || it == Tab.HOME) }
        shown.forEachIndexed { index, tab -> move(this.shown.indexOf(tab), index) }
    })

    fun reset() = save(RowList(all, emptyList(), keepsPlace = true))

    /** The phone's numbers for the pages it has as well, so that a backup opens the same one on both. */
    private val numbers = mapOf(
        Tab.ANIME to 0, Tab.HOME to 1, Tab.MANGA to 2, Tab.CALENDAR to 5, Tab.SONGS to 6, Tab.FEED to 7, Tab.ALERTS to 8, Tab.ANIME_LIST to 101, Tab.MANGA_LIST to 102,
    )

    /** The page the app opens on; Home while the chosen one isn't in the sidebar. */
    var start: Tab
        get() = PrefManager.getVal<Int>(PrefName.DefaultStartUpTab).let { saved -> load().shown.find { numbers[it] == saved } ?: Tab.HOME }
        set(tab) = PrefManager.setVal(PrefName.DefaultStartUpTab, numbers.getValue(tab))
}
