package ani.dantotsu.others

import ani.dantotsu.profile.notification.NotificationsPage
import ani.dantotsu.profile.activity.FeedPage
import ani.dantotsu.animethemes.ThemesPage
import ani.dantotsu.media.CalendarPage
import ani.dantotsu.settings.DownloadsPage
import androidx.fragment.app.Fragment
import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import ani.dantotsu.R
import ani.dantotsu.animethemes.ThemesActivity
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.media.CalendarActivity
import ani.dantotsu.media.SearchActivity
import ani.dantotsu.profile.activity.FeedActivity
import ani.dantotsu.profile.notification.NotificationActivity
import ani.dantotsu.settings.DownloadQueueActivity
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.snackString

/**
 * What the navigation bar can hold next to the profile; each is a page of the main screen.
 * [id] is what gets saved, so it never changes.
 */
enum class NavTab(
    val id: String,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
    /** Index in the main screen's pager. */
    val page: Int,
    /** For the bar, where a tab is only 58dp wide. */
    @param:StringRes val shortLabel: Int = label,
    /** How the page is made; the main screen makes the first four itself. */
    val newPage: (() -> Fragment)? = null,
    /** The same page as a screen of its own, for when it isn't in the bar. */
    private val screen: Class<*>? = null,
    val needsInternet: Boolean = false,
    private val needsAnilist: Boolean = false,
    private val needsAccount: Boolean = false,
) {
    ANIME("anime", R.string.anime, R.drawable.ic_round_movie_filter_24, page = 0),
    MANGA("manga", R.string.manga, R.drawable.ic_round_import_contacts_24, page = 2),
    HOME("home", R.string.home, R.drawable.ic_round_home_24, page = 1),
    SEARCH(
        "search", R.string.search, R.drawable.ic_round_search_24, page = 3,
        screen = SearchActivity::class.java, needsInternet = true,
    ),
    DOWNLOADS(
        "downloads", R.string.downloads, R.drawable.ic_download_24, page = 4, shortLabel = R.string.nav_downloads,
        newPage = ::DownloadsPage, screen = DownloadQueueActivity::class.java,
    ),
    CALENDAR(
        "calendar", R.string.release_calendar, R.drawable.ic_round_calendar_today_24, page = 5,
        newPage = ::CalendarPage, screen = CalendarActivity::class.java, needsInternet = true,
    ),
    THEMES(
        "themes", R.string.anime_themes_title, R.drawable.ic_round_audiotrack_24, page = 6, shortLabel = R.string.nav_themes,
        newPage = ::ThemesPage, screen = ThemesActivity::class.java,
    ),
    FEED(
        "feed", R.string.activities, R.drawable.inbox_empty, page = 7, shortLabel = R.string.nav_feed,
        newPage = ::FeedPage, screen = FeedActivity::class.java, needsInternet = true, needsAnilist = true,
    ),
    NOTIFICATIONS(
        "notifications", R.string.notifications, R.drawable.ic_round_notifications_none_24, page = 8,
        shortLabel = R.string.nav_notifications, newPage = ::NotificationsPage, screen = NotificationActivity::class.java,
        needsInternet = true, needsAnilist = true, needsAccount = true,
    );

    fun intent(context: Context): Intent = Intent(context, screen).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP).apply {
        if (this@NavTab == SEARCH) putExtra("type", "ALL")
    }

    /** Whether the account in use has it: nothing from AniList in rescue mode, some only when signed in. */
    internal fun works(signedIn: Boolean, rescue: Boolean): Boolean =
        !needsAnilist || !rescue && (signedIn || !needsAccount)

    /** The saved login counts, so this is right before the account is loaded too. */
    fun works(): Boolean = works(
        signedIn = !PrefManager.getVal(PrefName.AnilistToken, null as String?).isNullOrEmpty(),
        rescue = PrefManager.getVal(PrefName.RescueMode),
    )

    /** Whether its page has anything to show right now. */
    fun opens(offline: Boolean): Boolean = !(offline && needsInternet) && works()

    /** What to do about the account before it can be used, or null. */
    @StringRes
    fun accountProblem(): Int? = when {
        needsAnilist && PrefManager.getVal(PrefName.RescueMode) -> R.string.rescue_mode_active
        needsAccount && Anilist.token == null -> R.string.login_to_anilist_first
        else -> null
    }

    /** False, with a short message, when it can't be shown right now. */
    fun available(context: Context): Boolean {
        val problem = if (needsInternet && PrefManager.getVal(PrefName.OfflineMode)) R.string.offline_mode
        else accountProblem() ?: return true
        snackString(context.getString(problem))
        return false
    }

    /** Opens it as a screen of its own; false when it can't be shown right now. */
    fun open(context: Context): Boolean = available(context).also { if (it) context.startActivity(intent(context)) }

    companion object {
        /** Without the profile, which is always last. More than five don't fit on a small phone. */
        const val MAX = 4
        val DEFAULT = listOf(ANIME, MANGA, HOME, SEARCH)

        /** Pages of the main screen's pager, in the bar or not. */
        val PAGES = entries.size

        /** What can be put in or taken out; home always stays. */
        val OPTIONAL = entries - HOME

        /** What the button at the top of Home can be, by the saved number; null opens the settings. */
        val TOP_BUTTONS = listOf(NOTIFICATIONS, SEARCH, CALENDAR, null)

        fun shown(): List<NavTab> = read(PrefManager.getVal(PrefName.NavTabs))

        fun save(tabs: List<NavTab>) = PrefManager.setVal(PrefName.NavTabs, tabs.map { it.id })

        /** What the app can open on: the tabs in the bar that work with the account in use. */
        fun startTabs(bar: List<NavTab> = shown(), works: (NavTab) -> Boolean = { it.works() }): List<NavTab> = bar.filter(works)

        /** The page the app opens on; Home while the chosen one isn't in the bar. */
        fun startPage(): Int = startPage(PrefManager.getVal(PrefName.DefaultStartUpTab), shown())

        internal fun startPage(chosen: Int, bar: List<NavTab>, works: (NavTab) -> Boolean = { it.works() }): Int =
            (startTabs(bar, works).firstOrNull { it.page == chosen } ?: HOME).page

        fun ofPage(page: Int): NavTab = entries.firstOrNull { it.page == page } ?: HOME

        /** A pager page other than those the main and the offline screen make themselves. */
        fun newPage(page: Int, offline: Boolean): Fragment {
            val tab = ofPage(page)
            return if (tab.newPage == null || offline && tab.needsInternet) Fragment() else TabPage.of(page)
        }

        /** Whatever was saved, maybe by a newer version: known tabs once, home among them, and not too many. */
        internal fun read(saved: List<String>): List<NavTab> {
            val known = saved.mapNotNull { id -> entries.firstOrNull { it.id == id } }.distinct()
            if (known.isEmpty()) return DEFAULT
            val kept = known.filter { it != HOME }.take(MAX - 1)
            return if (HOME in known) known.filter { it == HOME || it in kept } else listOf(HOME) + kept
        }

        /** [bar] without [tab], or with it at [place]; unchanged when there is no room. */
        internal fun toggled(bar: List<NavTab>, tab: NavTab, place: Int = bar.size): List<NavTab> = when {
            tab in bar -> bar - tab
            bar.size >= MAX -> bar
            else -> bar.toMutableList().apply { add(place.coerceIn(0, size), tab) }
        }

        /** [bar] with [tab] moved or added at [place]; in a full bar it replaces the tab there, or the one beside Home. */
        internal fun placed(bar: List<NavTab>, tab: NavTab, place: Int): List<NavTab> {
            if (tab in bar || bar.size < MAX) {
                val others = bar - tab
                return others.toMutableList().apply { add(place.coerceIn(0, others.size), tab) }
            }
            val at = place.coerceIn(bar.indices)
            val taken = if (bar[at] != HOME) at else if (at < bar.lastIndex) at + 1 else at - 1
            return bar.mapIndexed { index, old -> if (index == taken) tab else old }
        }

        /** The chosen button, or the next one that isn't in the bar already; null (settings) when it doesn't work now. */
        internal fun topButton(choice: Int, bar: List<NavTab>, works: (NavTab) -> Boolean = { it.works() }): NavTab? {
            val chosen = TOP_BUTTONS.getOrElse(choice) { NOTIFICATIONS } ?: return null
            return (listOf(chosen) + TOP_BUTTONS.filterNotNull()).firstOrNull { it !in bar }?.takeIf(works)
        }

        fun topButton(): NavTab? = topButton(PrefManager.getVal(PrefName.HomeTopButton), shown())

        /** The number to save so that [bar] can change without the button at the top changing with it. */
        internal fun settledTop(choice: Int, bar: List<NavTab>): Int = TOP_BUTTONS.indexOf(topButton(choice, bar) { true })

        /** Keeps the button Home shows now as the chosen one, and returns it; null for the settings. */
        fun settleTop(): NavTab? {
            val choice = PrefManager.getVal<Int>(PrefName.HomeTopButton)
            val settled = settledTop(choice, shown())
            if (settled != choice) PrefManager.setVal(PrefName.HomeTopButton, settled)
            return TOP_BUTTONS[settled]
        }

        /** What has no other way in while it isn't in the bar; the profile sheet lists it. */
        internal fun homeless(bar: List<NavTab>, top: NavTab?, works: (NavTab) -> Boolean = { it.works() }): List<NavTab> =
            listOf(ANIME, MANGA, SEARCH, NOTIFICATIONS).filter { it !in bar && it != top && works(it) }
    }
}
