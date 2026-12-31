package ani.dantotsu.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

/** The icons of the Android app, read from its own files. */
object Icons {
    val Anime by icon("ic_round_movie_filter_24")
    val Manga by icon("ic_round_import_contacts_24")
    val Search by icon("ic_round_search_24")
    val Calendar by icon("ic_round_calendar_today_24")
    val Back by icon("ic_round_arrow_back_ios_new_24")
    val Star by icon("ic_round_star_24")
    val Info by icon("ic_round_info_24")
    val Browser by icon("ic_round_open_in_new_24")
    val Episodes by icon("ic_round_video_library_24")
    val Time by icon("ic_round_timer_24")
    val Person by icon("ic_round_person_24")
    val Home by icon("ic_round_home_24")
    val AnimeList by icon("ic_round_playlist_play_24")
    val Feed by icon("ic_round_comment_24")
    val Alerts by icon("ic_round_notifications_24")
    val Edit by icon("ic_round_edit_note_24")
    val Add by icon("ic_round_add_circle_24")
    val Delete by icon("ic_round_delete_24")
    val Heart by icon("ic_round_favorite_24")
    val HeartOutline by icon("ic_round_favorite_border_24")
    val Play by icon("ic_round_play_circle_24")
    val PlayArrow by icon("ic_round_play_arrow_24")
    val Palette by icon("ic_palette")
    val Pause by icon("ic_round_pause_24")
    val Check by icon("ic_round_check_circle_24")
    val Again by icon("ic_round_repeat_24")
    val Down by icon("ic_round_arrow_drop_down_24")
    val Close by icon("ic_round_close_24")
    val Filter by icon("ic_round_tune_24")
    val MangaList by icon("ic_round_view_list_24")

    private fun icon(file: String) = lazy {
        val drawing = Icons::class.java.getResourceAsStream("/drawable/$file.xml").use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(checkNotNull(it) { "No icon $file" }).documentElement
        }
        fun size(name: String) = drawing.getAttribute("android:viewport$name").toFloat()
        val paths = drawing.getElementsByTagName("path")
        ImageVector.Builder(file, 24.dp, 24.dp, size("Width"), size("Height")).apply {
            repeat(paths.length) {
                val path = paths.item(it) as Element
                addPath(
                    addPathNodes(path.getAttribute("android:pathData")),
                    if (path.getAttribute("android:fillType") == "evenOdd") PathFillType.EvenOdd else PathFillType.NonZero,
                    fill = SolidColor(Color.Black),
                )
            }
        }.build()
    }
}

val Tab.icon: ImageVector
    get() = when (this) {
        Tab.HOME -> Icons.Home
        Tab.ANIME_LIST -> Icons.AnimeList
        Tab.MANGA_LIST -> Icons.MangaList
        Tab.FEED -> Icons.Feed
        Tab.ALERTS -> Icons.Alerts
        Tab.ANIME -> Icons.Anime
        Tab.MANGA -> Icons.Manga
        Tab.CALENDAR -> Icons.Calendar
        Tab.SEARCH -> Icons.Search
    }

/** The name of the same icon among Apple's symbols. */
val Tab.symbol: String
    get() = when (this) {
        Tab.HOME -> "house"
        Tab.ANIME_LIST -> "play.square.stack"
        Tab.MANGA_LIST -> "books.vertical"
        Tab.FEED -> "bubble.left.and.text.bubble.right"
        Tab.ALERTS -> "bell"
        Tab.ANIME -> "movieclapper"
        Tab.MANGA -> "book"
        Tab.CALENDAR -> "calendar"
        Tab.SEARCH -> "magnifyingglass"
    }
