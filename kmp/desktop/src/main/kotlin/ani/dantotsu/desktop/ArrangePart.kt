package ani.dantotsu.desktop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.media.InfoSection
import ani.dantotsu.sections.RowList
import ani.dantotsu.sections.SectionOrder
import ani.dantotsu.settings.saving.HomeLayoutDefaults
import ani.dantotsu.settings.saving.PrefManager
import ani.dantotsu.settings.saving.PrefName
import kotlinx.coroutines.launch

/** A list to arrange with its name and the way back to how it was at first. */
@Composable
private fun <T : Any> Arranged(name: String, pieces: Pieces<T>, heading: @Composable (String) -> Unit = { RowsHeading(it) }, reset: () -> Unit) {
    var turn by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            heading(name)
            Press(text(R.string.reset)) { reset(); turn++ }
        }
        Arranger(pieces, turn)
    }
}

/** What Home and the sidebar are made of. */
@Composable
fun ArrangePart(state: AppState) {
    val sidebar = remember { Pieces<Tab>({ text(it.label) }, { it.icon }, SidebarTabs::load, { SidebarTabs.save(it); state.readTabs() }, canHide = { it != Tab.HOME }) }
    Arranged(text(R.string.settings_section_navigation), sidebar) { SidebarTabs.reset(); state.readTabs() }
    Group {
        Line(text(R.string.startUpTab), Icons.Home) {
            var start by remember(state.tabs) { mutableStateOf(SidebarTabs.start) }
            Picker(state.tabs.map { text(it.label) }, state.tabs.indexOf(start)) { start = state.tabs[it]; SidebarTabs.start = start }
        }
        // The sidebars the app draws itself can always do it.
        if (LocalTitleBar.current.framed) {
            Divider()
            Line(text(R.string.desktop_drag_sidebar), Icons.Sort) { Toggle(state.pullsSidebar, state::pullSidebar) }
        }
    }
    val names = remember { texts(R.array.home_layouts) }
    val rows = remember { Pieces<Int>({ names[it] }, load = ::homeRows, save = { saveHomeRows(it); state.reloadHome() }, here = { it in names.indices }) }
    Arranged(text(R.string.home_layout_show), rows) {
        PrefManager.setVal(PrefName.HomeLayout, HomeLayoutDefaults.DEFAULT_VISIBILITY)
        PrefManager.setVal(PrefName.HomeLayoutOrder, HomeLayoutDefaults.DEFAULT_ORDER)
        state.reloadHome()
    }
    Group {
        Line(text(R.string.home_banner), Icons.Picture) {
            val scope = rememberCoroutineScope()
            fun own() { scope.launch { windowSystem.chooseFiles(".jpg", ".jpeg", ".png", ".webp").firstOrNull()?.let { state.choose(HomeTop.PICTURE, it) } } }
            if (state.homeTop == HomeTop.PICTURE) Capsule(text(R.string.home_banner_other_picture), true, onClick = ::own)
            Picker(HomeTop.entries.map { text(it.label) }, state.homeTop.ordinal) {
                val top = HomeTop.entries[it]
                if (top == HomeTop.PICTURE && state.homePicture == null) own() else state.choose(top)
            }
        }
        Divider()
        var showStories by remember { mutableStateOf(visibility().getOrNull(HomeLayoutDefaults.SOCIAL_FEEDS) == true) }
        Line(names.getOrElse(HomeLayoutDefaults.SOCIAL_FEEDS) { text(R.string.feed) }, Icons.Feed) {
            Toggle(showStories) { on ->
                showStories = on
                PrefManager.setVal(
                    PrefName.HomeLayout,
                    visibility().mapIndexed { row, was -> if (row == HomeLayoutDefaults.SOCIAL_FEEDS) on else was },
                )
                state.loadStories(forceRefresh = true)
            }
        }
        Divider()
        HidePrivateRow(state)
    }
}

private fun visibility() = HomeLayoutDefaults.normalizeVisibility(PrefManager.getVal(PrefName.HomeLayout))

private fun homeRows(): RowList<Int> {
    val order = HomeLayoutDefaults.normalizeOrder(PrefManager.getVal(PrefName.HomeLayoutOrder)).filter { it != HomeLayoutDefaults.FIXED_INDEX }
    val shown = visibility()
    return RowList(order, order.filter { shown.getOrNull(it) == false }, keepsPlace = true)
}

private fun saveHomeRows(rows: RowList<Int>) {
    PrefManager.setVal(PrefName.HomeLayout, visibility().mapIndexed { row, was -> if (row == HomeLayoutDefaults.FIXED_INDEX) was else row in rows.shown })
    PrefManager.setVal(PrefName.HomeLayoutOrder, rows.order)
}

/** The parts of a title's page that there are here; the saved order has the phone's others as well. */
private val TITLE_PARTS = setOf(
    InfoSection.ADAPTATION, InfoSection.DESCRIPTION, InfoSection.OTHER_TITLES, InfoSection.FOLLOWING, InfoSection.TRAILER, InfoSection.GENRES, InfoSection.TAGS, InfoSection.RANKINGS, InfoSection.LINKS,
    InfoSection.WATCH_ORDER, InfoSection.NEWS, InfoSection.REVIEWS, InfoSection.RELATIONS, InfoSection.CHARACTERS, InfoSection.STAFF, InfoSection.RECOMMENDED,
)

/** The phone's sheet for the parts of a title's page. */
@Composable
fun TitlePartsSheet(state: AppState, close: () -> Unit) {
    val sheet = rememberSheet(close)
    val parts = remember {
        Pieces<InfoSection>({ text(it.label) }, load = { RowList(InfoSection.order(), InfoSection.hidden(), keepsPlace = true) }, save = {
            PrefManager.setVal(PrefName.HiddenInfoSections, InfoSection.toSave(it.hidden))
            PrefManager.setVal(PrefName.InfoSectionOrder, SectionOrder.write(it.order.map(InfoSection::id)))
            state.readParts()
        }, here = { it in TITLE_PARTS }, canHide = { it != InfoSection.DESCRIPTION })
    }
    Sheet(sheet, {}) {
        Box(Modifier.heightIn(max = 560.dp).verticalScroll(rememberScrollState())) {
            Arranged(text(R.string.info_sections), parts, { Text(it, style = MaterialTheme.typography.titleLarge) }) {
                PrefManager.removeVal(PrefName.HiddenInfoSections)
                PrefManager.removeVal(PrefName.InfoSectionOrder)
                state.readParts()
            }
        }
        SheetButtons(R.string.genre_tag_done, true, null, sheet::leave)
    }
}
