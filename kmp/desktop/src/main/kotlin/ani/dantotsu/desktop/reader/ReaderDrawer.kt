package ani.dantotsu.desktop.reader

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.desktop.AppState
import ani.dantotsu.desktop.ChapterWords
import ani.dantotsu.desktop.Icon
import ani.dantotsu.desktop.Icons
import ani.dantotsu.desktop.Pills
import ani.dantotsu.desktop.Round
import ani.dantotsu.desktop.SettingRows
import ani.dantotsu.desktop.cardShape
import ani.dantotsu.desktop.count
import ani.dantotsu.desktop.fading
import ani.dantotsu.desktop.text
import ani.dantotsu.settings.CurrentReaderSettings
import ani.dantotsu.settings.CurrentReaderSettings.Directions
import ani.dantotsu.settings.CurrentReaderSettings.DualPageModes
import ani.dantotsu.settings.CurrentReaderSettings.ImageQuality
import ani.dantotsu.settings.CurrentReaderSettings.Layouts
import ani.dantotsu.settings.rows.Kind
import ani.dantotsu.settings.rows.Row as Setting
import ani.dantotsu.settings.rows.Section
import ani.dantotsu.settings.rows.Segment
import ani.dantotsu.settings.rows.choiceRow
import ani.dantotsu.settings.rows.sliderRow
import ani.dantotsu.settings.rows.switchRow
import ani.dantotsu.settings.rows.textSegment
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import ani.dantotsu.settings.screens.ReaderScreen
import java.util.Locale
import kotlin.math.roundToInt

/** What the column beside the pages shows. */
enum class Side(val label: Int) { CHAPTERS(R.string.chaps), PAGES(R.string.reader_pages), LAYOUT(R.string.layout) }

@Composable
internal fun ReaderDrawer(state: AppState, reading: Reading, side: Side, choose: (Side) -> Unit, close: () -> Unit) = DrawerFrame(Side.entries.map { it.label }, side.ordinal, { choose(Side.entries[it]) }, close) {
    when (Side.entries[it]) {
        Side.CHAPTERS -> ChapterColumn(state, reading)
        Side.PAGES -> PageColumn(reading)
        Side.LAYOUT -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, bottom = 20.dp), Arrangement.spacedBy(12.dp)) { SettingRows(reading, { rows(reading) }) }
    }
}

/** What a column beside the pages has on top, and under it the one of [sides] that is [shown]. */
@Composable
internal fun DrawerFrame(sides: List<Int>, shown: Int, choose: (Int) -> Unit, close: () -> Unit, content: @Composable (Int) -> Unit) = Column(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxWidth().height(60.dp).padding(start = 8.dp, end = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Pills(sides.map { text(it) to null }, shown, choose = choose)
        Round(Icons.Close, text(R.string.close), press = close)
    }
    AnimatedContent(shown, Modifier.fillMaxSize(), { fadeIn(fading()) togetherWith fadeOut(fading()) }) { content(it) }
}

@Composable
private fun ChapterColumn(state: AppState, reading: Reading) {
    val now by reading.titles.state.collectAsState()
    val all = reading.chapters.let { if (now.from.newestFirst) it.reversed() else it }
    val list = rememberLazyListState(maxOf(0, all.indexOfFirst { it === reading.chapter } - 2))
    val progress = state.mine[reading.media.id]?.progress ?: reading.media.userProgress ?: 0
    LazyColumn(Modifier.fillMaxSize(), list, PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        itemsIndexed(all) { index, chapter ->
            val here = chapter === reading.chapter
            val read = chapter.count <= progress
            PickRow(index == 0, index == all.lastIndex, here, read, { reading.choose(chapter) }) { ChapterWords(chapter, it, Modifier.weight(1f)) }
        }
    }
}

/** A line of a joined list of chapters, with [words] in the colour they get. */
@Composable
internal fun PickRow(first: Boolean, last: Boolean, here: Boolean, read: Boolean, choose: () -> Unit, words: @Composable RowScope.(Color) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val top = if (first) 14.dp else 4.dp
    val end = if (last) 14.dp else 4.dp
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(if (here) cardShape(16.dp) else RoundedCornerShape(top, top, end, end)).background(if (here) colors.secondaryContainer else colors.surfaceContainerHigh).semantics { selected = here }
            .clickable(!here, role = Role.Button, onClick = choose).padding(horizontal = 14.dp, vertical = 8.dp),
        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
    ) {
        words(if (here) colors.onSecondaryContainer else if (read) colors.onSurfaceVariant else colors.onSurface)
        if (read) Icon(Icons.Seen, text(R.string.mark_read), Modifier.size(18.dp), tint = if (here) colors.onSecondaryContainer else colors.onSurfaceVariant)
    }
}

/** All pages of the chapter, small. */
@Composable
private fun PageColumn(reading: Reading) {
    val colors = MaterialTheme.colorScheme
    val images = reading.chapter.images().also { reading.pages }
    val grid = rememberLazyGridState(maxOf(0, reading.page - 3))
    LaunchedEffect(reading.page) { if (grid.layoutInfo.visibleItemsInfo.none { it.index == reading.page }) grid.animateScrollToItem(maxOf(0, reading.page - 3)) }
    LazyVerticalGrid(GridCells.Fixed(3), Modifier.fillMaxSize(), grid, PaddingValues(start = 12.dp, end = 12.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        itemsIndexed(images) { index, image ->
            val here = index in reading.shown
            val page = reading.pictures.of(image)
            LaunchedEffect(image) { reading.pictures.preview(image) }
            Column(Modifier.clip(cardShape(10.dp)).clickable(role = Role.Button) { reading.show(index) }, Arrangement.spacedBy(4.dp), Alignment.CenterHorizontally) {
                Box(Modifier.fillMaxWidth().aspectRatio(0.7f).clip(cardShape(10.dp)).background(colors.surfaceContainerHighest).then(if (here) Modifier.border(2.5.dp, colors.primary, cardShape(10.dp)) else Modifier)) {
                    page.small?.let { Image(it, null, Modifier.fillMaxSize().padding(if (here) 2.5.dp else 0.dp), contentScale = ContentScale.Crop) }
                }
                Text("${index + 1}", Modifier.padding(bottom = 4.dp), color = if (here) colors.primary else colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

/** Only for this title, as in the phone's reader. The choices are those of the settings. */
private fun rows(reading: Reading): List<Section> {
    val now = reading.settings
    fun on(name: Int, icon: Int, summary: Int? = null, visible: Boolean = true, get: (CurrentReaderSettings) -> Boolean, set: (CurrentReaderSettings, Boolean) -> Unit) =
        Setting("reader $name", name, summary, icon, Kind.Switch({ get(reading.settings) }, { _, to -> reading.change { set(it, to) } }), visible = { visible })
    fun one(name: Int, icon: Int, options: List<Segment>, visible: Boolean = true, get: (CurrentReaderSettings) -> Int, set: (CurrentReaderSettings, Int) -> Unit) =
        Setting("reader $name", name, null, icon, Kind.Segmented(options, { get(reading.settings) }, { _, to -> reading.change { set(it, to) } }), visible = { visible })
    fun steps(name: Int, icon: Int, from: Float, to: Float, step: Float = 1f, visible: Boolean = true, words: (Float) -> String, get: (CurrentReaderSettings) -> Float, set: (CurrentReaderSettings, Float) -> Unit) =
        Setting("reader $name", name, null, icon, Kind.Stepper(from, to, step, { get(reading.settings) }, { _, value -> reading.change { set(it, value) } }, { _, value -> words(value) }), visible = { visible })
    val paged = now.layout == Layouts.PAGED
    return listOf(
        Section(R.string.layout, listOf(
            one(R.string.layout, R.drawable.ic_round_view_column_24, ReaderScreen.layouts, get = { it.layout.ordinal }) { to, value -> to.layout = Layouts.entries[value] },
            one(R.string.direction, R.drawable.ic_round_swipe_up_alt_24, ReaderScreen.directions, get = { it.direction.ordinal }) { to, value -> to.direction = Directions.entries[value] },
            one(R.string.dual_page, R.drawable.ic_round_menu_book_24, ReaderScreen.dualPage, get = { it.dualPageMode.ordinal }) { to, value -> to.dualPageMode = DualPageModes.entries[value] },
            Setting("reader shift", R.string.reader_shift_pages, null, R.drawable.ic_round_view_array_24, Kind.Switch({ reading.shifted }, { _, _ -> reading.shift() }), visible = { reading.isDouble }),
            one(R.string.reader_tap_zones, R.drawable.ic_round_touch_app_24, ReaderScreen.tapZones, paged, { it.tapZones }) { to, value -> to.tapZones = value },
            steps(R.string.continuous_side_padding, R.drawable.ic_round_space_bar_24, 0f, 25f, visible = !paged, words = { text(R.string.percent_value, it.roundToInt()) }, get = { it.continuousSidePadding.toFloat() }) { to, value -> to.continuousSidePadding = value.roundToInt() },
            on(R.string.spaced_pages, R.drawable.ic_round_space_bar_24, get = { it.padding }) { to, value -> to.padding = value },
            on(R.string.wrap_images, R.drawable.ic_round_fullscreen_24, R.string.wrap_images_info, now.layout == Layouts.CONTINUOUS_PAGED, { it.wrapImages }) { to, value -> to.wrapImages = value },
            steps(R.string.auto_scroll_speed, R.drawable.ic_round_swipe_vertical_24, 0.5f, 10f, 0.5f, !paged, { String.format(Locale.ROOT, "%.1fx", it) }, { it.autoScrollSpeed }) { to, value -> to.autoScrollSpeed = value },
        )),
        Section(R.string.tab_display, listOf(
            one(R.string.reader_bg_color, R.drawable.ic_round_brightness_4_24, listOf(R.string.reader_bg_auto, R.string.reader_bg_black, R.string.reader_bg_gray, R.string.reader_bg_white).map(::textSegment), get = { it.backgroundColor }) { to, value -> to.backgroundColor = value },
            one(R.string.image_quality, R.drawable.ic_round_high_quality_24, listOf(R.string.image_quality_fast, R.string.image_quality_balanced, R.string.image_quality_lanczos).map(::textSegment), get = { it.imageQuality.ordinal }) { to, value -> to.imageQuality = ImageQuality.entries[value] },
            on(R.string.crop_borders, R.drawable.ic_round_crop_24, get = { it.cropBorders }) { to, value -> to.cropBorders = value },
            steps(R.string.crop_borders_threshold, R.drawable.ic_round_tune_24, 0f, 100f, 5f, now.cropBorders, { "${it.roundToInt()}" }, { it.cropBorderThreshold.toFloat() }) { to, value -> to.cropBorderThreshold = value.roundToInt() },
            on(R.string.hide_page_numbers, R.drawable.ic_page_numbering, get = { it.hidePageNumbers }) { to, value -> to.hidePageNumbers = value },
            on(R.string.hide_scroll_bar, R.drawable.ic_round_no_scroll_bar, get = { it.hideScrollBar }) { to, value -> to.hideScrollBar = value },
            on(R.string.always_show_chapter_transition, R.drawable.ic_round_skip_next_24, visible = paged, get = { it.alwaysShowChapterTransition }) { to, value -> to.alwaysShowChapterTransition = value },
            on(R.string.keep_screen_on, R.drawable.ic_baseline_screen_lock_portrait_24, get = { it.keepScreenOn }) { to, value -> to.keepScreenOn = value },
            steps(R.string.preload_amount, R.drawable.ic_download_24, 1f, 10f, words = { "${it.roundToInt()}" }, get = { it.preloadAmount.toFloat() }) { to, value -> to.preloadAmount = value.roundToInt() },
        )),
        Section(R.string.data_saver, listOf(
            choiceRow(PrefName.DataSaverMode, R.string.data_saver_mode, R.drawable.ic_round_source_24, { listOf(R.string.disabled, R.string.bandwidth_hero, R.string.wsrv_nl).map { text(it) } }),
            sliderRow(PrefName.DataSaverImageQuality, R.string.data_saver_quality, null, R.drawable.ic_round_high_quality_24, 10f, 100f, 5f, { _, value -> "${value.roundToInt()} %" }, visible = ::saves),
            switchRow(PrefName.DataSaverIgnoreJpeg, R.string.data_saver_ignore_jpeg, icon = R.drawable.ic_round_photo_size_select_actual_24, visible = ::saves),
            switchRow(PrefName.DataSaverIgnoreGif, R.string.data_saver_ignore_gif, icon = R.drawable.ic_round_photo_size_select_actual_24, visible = ::saves),
            switchRow(PrefName.DataSaverImageFormatJpeg, R.string.data_saver_image_format_jpeg, R.string.data_saver_image_format_info, R.drawable.ic_round_photo_size_select_actual_24, visible = ::saves),
        )),
    )
}

private fun saves() = PrefManager.getVal<Int>(PrefName.DataSaverMode) != 0
