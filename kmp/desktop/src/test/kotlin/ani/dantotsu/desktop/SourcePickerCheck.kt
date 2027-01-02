package ani.dantotsu.desktop

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ani.dantotsu.desktop.player.*
import ani.dantotsu.media.anime.StreamList
import ani.dantotsu.media.anime.selector.*

internal fun sourcePickerCheck(state: AppState, draw: (String, Int, Int, @Composable () -> Unit) -> Unit) {
    val rows = List(8) { i ->
        val high = if (i % 2 == 0) 1080 else 720
        val group = listOf("Harbour", "Orchid", "Moonrise", "Rain", "Blue", "Sky", "Morning", "Glass")[i]
        PickerRow(RowRef(i, 0), "fixture", SourcePresentationKind.RELEASE, group, high, "Torrent",
            AudioKind.entries[i % 3], facets = RowFacets("${high}p", if (i < 4) "HEVC" else "AVC",
                if (i % 2 == 0) "HDR10" else "SDR", group, i + 1, (12L - i) * 100000000, high))
    }
    val list = StreamList(emptyList(), PickerListBuilder.build(rows), emptyMap(), rows)
    val filters = SourceListState(777)
    filters.chooseAudio(null)
    fun visible() = summarizeSourceFilters(list, filters).filtered.entries
    filters.sort(PickerSort.SEEDERS)
    check(visible().first().refs.first().extractor == 7)
    filters.sort(PickerSort.SIZE)
    check(visible().first().refs.first().extractor == 0)
    filters.sort(PickerSort.QUALITY)
    filters.toggle(FilterDimension.RESOLUTION, "1080p")
    check(visible().size == 4)
    check(SourceListState(777).filterState == filters.filterState && !SourceListState(778).filterState.hasFilters)
    filters.toggle(FilterDimension.HDR, "SDR")
    check(visible().isEmpty())
    filters.clearFilters()
    filters.toggle(FilterDimension.CODEC, "HEVC")
    filters.chooseAudio(AudioKind.DUB)
    check(visible().size == 1)
    filters.chooseAudio(null)
    filters.openFilter()
    fun page(name: String, width: Int) = draw(name, width, 610) {
        Column(Modifier.fillMaxSize().padding(12.dp)) {
            SourceHeaderContent("Harbour", listOf("Harbour"), 0, false, false, {}, filters = filters, found = list)
            SourceListContent(Phase.Choosing(list, false), "4", "Harbour", filters, {}) {}
        }
    }
    page("filter-dark", 460)
    page("filter-narrow", 310)
    filters.closeFilter()
    page("filtered", 360)
    state.change(Look("OCEAN", Look.LIGHT, black = false))
    filters.openFilter()
    page("filter-light", 460)
    println("ok: source filter persistence, sort, audio, empty intersection and clear")
}
