package ani.dantotsu.desktop

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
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
    val Help by icon("ic_round_help_24")
    val Info by icon("ic_round_info_24")
    val Link by icon("format_link_24")
    val Browser by icon("ic_round_open_in_new_24")
    val Episodes by icon("ic_round_video_library_24")
    val Time by icon("ic_round_timer_24")
    val Person by icon("ic_round_person_24")
    val Anilist by icon("ic_anilist")
    val Mal by icon("ic_myanimelist")
    val Sync by icon("ic_round_sync_24")
    val Swap by icon("ic_round_swap_horiz_24")
    val Incognito by icon("ic_incognito_24")
    val Offline by icon("ic_round_cloud_off_24")
    val Logout by icon("ic_round_logout_24")
    val Home by icon("ic_round_home_24")
    val AnimeList by icon("ic_round_playlist_play_24")
    val Upvote by icon("ic_round_arrow_upward_24")
    val Downvote by icon("ic_round_arrow_downward_24")
    val Reply by icon("ic_round_reply_24")
    val Send by icon("ic_round_send_24")
    val Report by lazy {
        ImageVector.Builder("report", 24.dp, 24.dp, 24f, 24f).apply {
            addPath(addPathNodes("M5,3h9l1,2h6v11h-7l-1,-2H7v7H5z"), fill = SolidColor(Color.Black))
        }.build()
    }
    val Spoiler by icon("format_spoiler_24")
    val Feed by icon("ic_round_comment_24")
    val News by icon("ic_round_article_24")
    val Alerts by icon("ic_round_notifications_24")
    val BellActive by icon("ic_round_notifications_active_24")
    val BellNone by icon("ic_round_notifications_none_24")
    val Subscriptions by icon("ic_round_subscriptions_24")
    val PlaylistAdd by icon("ic_round_playlist_add_24")
    val Discord by icon("ic_discord")
    val Mail by icon("ic_round_mail_24")
    val Edit by icon("ic_round_edit_note_24")
    val Add by icon("ic_round_add_circle_24")
    val Plus by icon("ic_add")
    val Minus by icon("ic_minus")
    val Delete by icon("ic_round_delete_24")
    val Lock by icon("ic_round_lock_24")
    val Unlock by icon("ic_round_lock_open_24")
    val BellOn by icon("ic_round_notifications_active_24")
    val BellOff by icon("ic_round_notifications_none_24")
    val Pin by icon("ic_pin")
    val Font by icon("ic_round_font_size_24")
    val Picture by icon("ic_round_photo_size_select_actual_24")
    val Unseen by icon("ic_round_visibility_off_24")
    val Nsfw by icon("ic_round_nsfw_24")
    val Grip by icon("ic_round_drag_handle_24")
    val Download by icon("ic_download_24")
    val Folder by icon("ic_round_folder_24")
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
    val Menu by icon("ic_round_sort_24")
    val Settings by icon("ic_round_settings_24")
    val Extension by icon("ic_extension")
    val Source by icon("ic_round_source_24")
    val Magnet by icon("ic_round_magnet_24")
    val Server by icon("ic_round_dns_24")
    val Network by icon("lan_24")
    val Refresh by icon("ic_round_refresh_24")
    val Sort by icon("ic_round_sort_24", "sort")
    val MangaList by icon("ic_round_view_list_24")

    val TwoPages by icon("ic_round_menu_book_24")
    val Tiles by icon("ic_round_grid_view_24")
    val Seen by icon("ic_round_remove_red_eye_24")
    val Scroll by icon("ic_round_swipe_vertical_24")
    val Previous by icon("ic_round_skip_previous_24")
    val Shuffle by icon("ic_shuffle_24")
    val Next by icon("ic_round_skip_next_24")
    val Forward by icon("ic_round_fast_forward_24")
    val Subtitles by icon("ic_round_subtitles_24")
    val NoSubtitles by icon("ic_round_subtitles_off_24")
    val Sound by icon("ic_round_audiotrack_24")
    val Aloud by icon("ic_round_volume_up_24")
    val Screenshot by icon("ic_round_screenshot_24")
    val SkipsNothing by icon("ic_auto_skip_off_24")
    val Float by icon("ic_round_picture_in_picture_alt_24")
    val Scaling by icon("ic_round_crop_24")
    val Loud by icon("ic_round_volume_up_24")
    val Silent by icon("ic_round_volume_off_24")
    val Full by icon("ic_round_fullscreen_24")

    /** A phone's player is always full, so there is no icon for leaving that. */
    val Small by lazy {
        ImageVector.Builder("fullscreen_exit", 24.dp, 24.dp, 24f, 24f).apply {
            addPath(addPathNodes("M6,16h2v2a1,1 0,0 0,2 0v-3a1,1 0,0 0,-1 -1H6a1,1 0,0 0,0 2zM8,8H6a1,1 0,0 0,0 2h3a1,1 0,0 0,1 -1V6a1,1 0,0 0,-2 0zM15,19a1,1 0,0 0,1 -1v-2h2a1,1 0,0 0,0 -2h-3a1,1 0,0 0,-1 1v3a1,1 0,0 0,1 1zM16,8V6a1,1 0,0 0,-2 0v3a1,1 0,0 0,1 1h3a1,1 0,0 0,0 -2z"), fill = SolidColor(Color.Black))
        }.build()
    }

    /** The app on the phone has no panel at the side, so this one is drawn here. */
    val SidePanel by lazy {
        ImageVector.Builder("side_panel", 24.dp, 24.dp, 24f, 24f).apply {
            addPath(addPathNodes("M5,4h14a3,3 0,0 1,3 3v10a3,3 0,0 1,-3 3H5a3,3 0,0 1,-3 -3V7a3,3 0,0 1,3 -3zM5,6a1,1 0,0 0,-1 1v10a1,1 0,0 0,1 1h9V6z"), PathFillType.EvenOdd, fill = SolidColor(Color.Black))
        }.build()
    }

    private val named = HashMap<String, ImageVector>()

    /** The one that a setting of the Android app names by its number. */
    fun of(number: Int): ImageVector? = ani.dantotsu.R.ICONS[number]?.let { file -> named.getOrPut(file) { icon(file).value } }

    /** With the same drawing and [name], two icons would be the same one, also where a system has a drawing of its own for each. */
    private fun icon(file: String, name: String = file) = lazy {
        val own = drawing(file)
        // Another one's drawing, turned.
        val turned = own.tagName == "rotate"
        val drawing = if (turned) drawing(own.getAttribute("android:drawable").substringAfter('/')) else own
        fun size(name: String) = drawing.getAttribute("android:viewport$name").toFloat()
        val paths = drawing.getElementsByTagName("path")
        ImageVector.Builder(name, 24.dp, 24.dp, size("Width"), size("Height")).apply {
            addGroup(rotate = if (turned) own.getAttribute("android:fromDegrees").toFloat() else 0f, pivotX = size("Width") / 2, pivotY = size("Height") / 2)
            repeat(paths.length) {
                val path = paths.item(it) as Element
                val line = path.getAttribute("android:strokeWidth").toFloatOrNull() ?: 0f
                addPath(
                    addPathNodes(path.getAttribute("android:pathData")),
                    if (path.getAttribute("android:fillType") == "evenOdd") PathFillType.EvenOdd else PathFillType.NonZero,
                    // Some are drawn as lines.
                    fill = if (line > 0 && !path.hasAttribute("android:fillColor")) null else SolidColor(Color.Black),
                    stroke = SolidColor(Color.Black).takeIf { line > 0 }, strokeLineWidth = line, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
                )
            }
            clearGroup()
        }.build()
    }

    private fun drawing(file: String) = Icons::class.java.getResourceAsStream("/drawable/$file.xml").use {
        DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(checkNotNull(it) { "No icon $file" }).documentElement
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
        Tab.SONGS -> Icons.Sound
        Tab.SEARCH -> Icons.Search
    }

/** The name of its moving drawing in MovingIcons.swift. */
val Tab.drawing: String
    get() = when (this) {
        Tab.HOME -> "house"
        Tab.ANIME_LIST -> "cards"
        Tab.MANGA_LIST -> "shelf"
        Tab.FEED -> "bubbles"
        Tab.ALERTS -> "bell"
        Tab.ANIME -> "clapper"
        Tab.MANGA -> "book"
        Tab.CALENDAR -> "calendar"
        Tab.SONGS -> "note"
        Tab.SEARCH -> ""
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
        Tab.SONGS -> "music.note"
        Tab.SEARCH -> "magnifyingglass"
    }
