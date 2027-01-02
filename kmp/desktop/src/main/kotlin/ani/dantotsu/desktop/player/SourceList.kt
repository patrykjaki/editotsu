package ani.dantotsu.desktop.player

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.desktop.ActionMenu
import ani.dantotsu.desktop.CAPSULE
import ani.dantotsu.desktop.Capsule
import ani.dantotsu.desktop.Choices
import ani.dantotsu.desktop.Icon
import ani.dantotsu.desktop.Icons
import ani.dantotsu.desktop.Round
import ani.dantotsu.desktop.Working
import ani.dantotsu.desktop.cardShape
import ani.dantotsu.desktop.controlShape
import ani.dantotsu.desktop.fading
import ani.dantotsu.desktop.pops
import ani.dantotsu.desktop.text
import ani.dantotsu.media.anime.StreamList
import ani.dantotsu.media.anime.selector.AudioKind
import ani.dantotsu.media.anime.selector.AudioKindFilter
import ani.dantotsu.media.anime.selector.BestReason
import ani.dantotsu.media.anime.selector.CodecLabel
import ani.dantotsu.media.anime.selector.FilterDimension
import ani.dantotsu.media.anime.selector.FilterState
import ani.dantotsu.media.anime.selector.FilteredEntries
import ani.dantotsu.media.anime.selector.PickerEntry
import ani.dantotsu.media.anime.selector.PickerFilter
import ani.dantotsu.media.anime.selector.PickerFilterStore
import ani.dantotsu.media.anime.selector.PickerSort
import ani.dantotsu.media.anime.selector.RowRef
import ani.dantotsu.media.anime.selector.StreamCardQualities

/** Filter, sort and audio state for one show's source list, remembered per title via [PickerFilterStore]. */
internal class SourceListState(val mediaId: Int) {
    var filterState by mutableStateOf(PickerFilterStore.load(mediaId))
        private set
    var audio by mutableStateOf<AudioKind?>(null)
        private set
    var audioChosenByUser by mutableStateOf(false)
        private set
    var filterOpen by mutableStateOf(false)
    var groupsOpen by mutableStateOf(false)

    fun updateFilter(next: FilterState) {
        filterState = next
        PickerFilterStore.save(mediaId, next)
    }

    fun toggle(dimension: FilterDimension, value: String) = updateFilter(filterState.toggled(dimension, value))

    fun sort(sort: PickerSort) = updateFilter(filterState.copy(sort = sort))

    fun clearFilters() = updateFilter(filterState.cleared())

    fun chooseAudio(kind: AudioKind?) {
        audio = kind
        audioChosenByUser = true
    }

    fun effectiveAudio(found: StreamList?): AudioKind? {
        val entries = found?.list?.entries.orEmpty()
        if (!AudioKindFilter.shouldShow(entries)) return null
        if (audioChosenByUser) return audio?.takeIf { it in AudioKindFilter.kinds(entries) }
        return found?.list?.bestIndex?.takeIf { it in entries.indices }?.let { entries[it].audioKind }
    }

    fun openFilter() {
        groupsOpen = false
        filterOpen = true
    }

    fun closeFilter() {
        filterOpen = false
    }
}

@Composable
internal fun rememberSourceListState(mediaId: Int): SourceListState = remember(mediaId) { SourceListState(mediaId) }

internal class SourceFilterSummary(
    val entries: List<PickerEntry>,
    val effective: FilterState,
    val hasReleases: Boolean,
    val availableSorts: List<PickerSort>,
    val activeSort: PickerSort,
    val activeAudio: AudioKind?,
    val filtered: FilteredEntries,
    val activeFilterCount: Int,
    val canFilter: Boolean,
) {
    val filterActive: Boolean get() = canFilter && (activeFilterCount > 0 || activeSort != PickerSort.DEFAULT)
}

internal fun summarizeSourceFilters(found: StreamList?, state: SourceListState): SourceFilterSummary {
    val entries = found?.list?.entries.orEmpty()
    val rows = found?.rows.orEmpty()
    val facets = found?.facets.orEmpty()
    val effective = PickerFilter.sanitize(state.filterState, rows)
    val hasReleases = entries.any { it is PickerEntry.Release }
    val availableSorts = if (hasReleases) PickerSort.entries else listOf(PickerSort.DEFAULT, PickerSort.QUALITY)
    val activeSort = if (effective.sort in availableSorts) effective.sort else PickerSort.DEFAULT
    val activeAudio = state.effectiveAudio(found)
    val filtered = PickerFilter.apply(entries, facets, activeAudio, effective.copy(sort = activeSort))
    val activeFilterCount = FilterDimension.entries.sumOf { effective.values(it).size }
    val canFilter = entries.isNotEmpty() && (hasReleases || PickerFilter.showButton(rows, effective))
    return SourceFilterSummary(entries, effective, hasReleases, availableSorts, activeSort, activeAudio, filtered, activeFilterCount, canFilter)
}

/** What an episode can be played from, in the theme's colours. [works] while something is still on its way. */
@Composable
internal fun SourceHeader(
    watching: Watching,
    works: Boolean,
    again: (() -> Unit)? = null,
    close: (() -> Unit)? = null,
    filters: SourceListState? = null,
    phase: Phase.Choosing? = null,
) {
    val now by watching.titles.state.collectAsState()
    SourceHeaderContent(
        source = watching.source,
        sources = now.from.sources,
        selectedSource = now.from.source,
        isOwnFile = watching.isOwnFile,
        works = works,
        chooseSource = { if (it != now.from.source) watching.chooseSource(it) },
        again = again,
        close = close,
        filters = filters,
        found = phase?.list,
    )
}

@Composable
internal fun SourceHeaderContent(
    source: String,
    sources: List<String>,
    selectedSource: Int,
    isOwnFile: Boolean,
    works: Boolean,
    chooseSource: (Int) -> Unit,
    again: (() -> Unit)? = null,
    close: (() -> Unit)? = null,
    filters: SourceListState? = null,
    found: StreamList? = null,
) {
    val summary = filters?.let { summarizeSourceFilters(found, it) }
    val showingFilter = filters != null && summary != null && filters.filterOpen && summary.canFilter && !isOwnFile
    Row(
        Modifier.fillMaxWidth().height(60.dp).padding(start = if (showingFilter) 12.dp else 16.dp, end = 12.dp),
        Arrangement.spacedBy(8.dp),
        Alignment.CenterVertically,
    ) {
        if (showingFilter && filters != null && summary != null) {
            Round(Icons.Back, text(R.string.player_cd_back), press = filters::closeFilter)
            Column(Modifier.weight(1f)) {
                Text(text(R.string.picker_filter_title), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    text(
                        if (summary.hasReleases) R.string.picker_filter_results else R.string.picker_filter_results_servers,
                        summary.filtered.entries.size,
                        summary.filtered.total,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (summary.effective.hasFilters) {
                Text(
                    text(R.string.picker_filter_clear),
                    Modifier.clip(controlShape).clickable(role = Role.Button, onClick = filters::clearFilters).padding(horizontal = 8.dp, vertical = 6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
            if (close != null) Round(Icons.Close, text(R.string.close), press = close)
        } else {
            Column(Modifier.weight(1f)) {
                Text(text(if (isOwnFile) R.string.manual_torrent_server_name else R.string.select_source), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val quiet = MaterialTheme.colorScheme.onSurfaceVariant
                if (!isOwnFile) Choices(sources, selectedSource, chooseSource) { open ->
                    Row(
                        Modifier.offset(x = (-6).dp).clip(cardShape(6.dp)).clickable(sources.size > 1, text(R.string.picker_change_source), Role.DropdownList, onClick = open).padding(start = 6.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val subtitle = if (summary != null && summary.effective.hasFilters) {
                            text(R.string.picker_filter_count, source, summary.filtered.entries.size, summary.filtered.total)
                        } else source
                        Text(subtitle, color = quiet, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (sources.size > 1) Icon(Icons.Down, contentDescription = null, Modifier.size(18.dp), tint = quiet)
                    }
                }
            }
            if (filters != null && summary != null && summary.canFilter && !isOwnFile) {
                FilterButton(summary.filterActive, summary.activeFilterCount, filters::openFilter)
            }
            if (works) Working(28.dp) else if (again != null) Round(Icons.Refresh, text(R.string.picker_reload_sources), press = again)
            if (close != null) Round(Icons.Close, text(R.string.close), press = close)
        }
    }
}

@Composable
private fun FilterButton(active: Boolean, activeCount: Int, press: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val back by animateColorAsState(if (active) colors.secondaryContainer else colors.onSurface.copy(alpha = 0.08f), fading())
    val front = if (active) colors.onSecondaryContainer else colors.onSurface
    val label = if (activeCount > 0) text(R.string.picker_filter_active_cd, activeCount) else text(R.string.picker_filter_title)
    Row(
        Modifier.height(36.dp).clip(controlShape).background(back).clickable(role = Role.Button, onClick = press)
            .semantics { contentDescription = label }
            .padding(horizontal = if (activeCount > 0) 10.dp else 9.dp),
        Arrangement.spacedBy(5.dp),
        Alignment.CenterVertically,
    ) {
        Icon(Icons.Filter, contentDescription = null, Modifier.size(18.dp), tint = front)
        if (activeCount > 0) Text("$activeCount", color = front, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

/** They come in one by one and can be pressed at once. A press on a row plays its best quality, the others have a button each. */
@Composable
internal fun ColumnScope.SourceList(
    watching: Watching,
    phase: Phase.Choosing,
    filters: SourceListState = rememberSourceListState(watching.media.id),
) = SourceListContent(
    phase = phase,
    episodeNumber = watching.episode?.number.orEmpty(),
    sourceName = watching.source,
    filters = filters,
    reload = watching::reload,
    playIn = if (InstalledMpv.program == null) null else { at, outside -> phase.list?.stream(at)?.let { watching.choose(it, outside) } },
    choose = { at -> phase.list?.stream(at)?.let { watching.choose(it) } },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.SourceListContent(
    phase: Phase.Choosing,
    episodeNumber: String,
    sourceName: String,
    filters: SourceListState,
    reload: () -> Unit,
    /** With true in the person's own player. Null where there is none. */
    playIn: ((RowRef, Boolean) -> Unit)? = null,
    choose: (RowRef) -> Unit,
) {
    val found = phase.list
    if (found == null || found.list.entries.isEmpty()) {
        if (!phase.more) Said(text(R.string.picker_empty_title, episodeNumber), text(R.string.picker_empty_message, sourceName), text(R.string.picker_retry), reload)
        return
    }
    val summary = summarizeSourceFilters(found, filters)
    if (filters.filterOpen && summary.canFilter) {
        SourceFilterPanel(found, summary, filters)
        return
    }
    if (AudioKindFilter.shouldShow(summary.entries)) {
        val matching = PickerFilter.matchingFilters(summary.entries, found.facets, summary.effective)
        val kinds = listOf<AudioKind?>(null) + AudioKindFilter.kinds(summary.entries)
        FlowRow(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            Arrangement.spacedBy(6.dp),
            Arrangement.spacedBy(6.dp),
        ) {
            kinds.forEach { kind ->
                val count = AudioKindFilter.count(matching, kind)
                val label = text(
                    when (kind) {
                        null -> R.string.picker_audio_all
                        AudioKind.SUB -> R.string.picker_audio_sub
                        AudioKind.DUB -> R.string.picker_audio_dub
                        AudioKind.DUAL -> R.string.picker_audio_dual
                    },
                )
                FilterChip(label, count, kind == summary.activeAudio) { filters.chooseAudio(kind) }
            }
        }
    }
    val visible = summary.filtered.entries
    val audioPool = AudioKindFilter.apply(summary.entries, summary.activeAudio)
    val hiddenByFilters = summary.effective.hasFilters && visible.isEmpty()
    if (hiddenByFilters) {
        val hiddenCount = audioPool.size.takeIf { it > 0 } ?: summary.entries.size
        Said(text(R.string.picker_filter_hidden_all, hiddenCount), null, text(R.string.picker_filter_clear)) {
            filters.clearFilters()
            if (audioPool.isEmpty()) filters.chooseAudio(null)
        }
        return
    }
    if (!phase.more && found.list.rememberedFamilyMissing) Text(
        text(R.string.picker_family_missing), Modifier.padding(horizontal = 8.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall,
    )
    // Enter plays the best one. Not before all are there: it could still change under the finger.
    val first = remember { FocusRequester() }
    LaunchedEffect(phase.more) { if (!phase.more) runCatching { first.requestFocus() } }
    val bestPick = found.list.best
    val bestIndex = if (bestPick != null) visible.indexOfFirst { bestPick.ref in it.refs } else 0
    val focusIndex = bestIndex.takeIf { it in visible.indices } ?: 0
    visible.forEachIndexed { index, entry ->
        val isBest = index == bestIndex
        @Composable
        fun row() = Source(entry, found, isBest, if (index == focusIndex) Modifier.focusRequester(first) else Modifier, choose)
        if (playIn == null) row() else ActionMenu({
            val main = found.list.defaultQuality(entry) ?: entry.refs.first()
            listOf(Triple(text(R.string.desktop_play_in, "Editotsu"), "play.rectangle") { playIn(main, false) }, Triple(text(R.string.desktop_play_in, "mpv"), "arrow.up.forward.square") { playIn(main, true) })
        }) { row() }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceFilterPanel(found: StreamList, summary: SourceFilterSummary, state: SourceListState) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), Arrangement.spacedBy(14.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(text(R.string.picker_sort), color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                summary.availableSorts.forEach { sort ->
                    val label = text(
                        when (sort) {
                            PickerSort.DEFAULT -> R.string.picker_sort_default
                            PickerSort.SEEDERS -> R.string.picker_sort_seeders
                            PickerSort.SIZE -> R.string.picker_sort_size
                            PickerSort.QUALITY -> R.string.picker_sort_quality
                        },
                    )
                    FilterChip(label, count = null, selected = summary.activeSort == sort) {
                        if (state.filterState.sort != sort) state.sort(sort)
                    }
                }
            }
        }
        val options = PickerFilter.options(found.rows)
        val counts = PickerFilter.facetCounts(summary.entries, found.facets, summary.activeAudio, summary.effective)
        for (dim in FilterDimension.entries) {
            val values = options.getValue(dim)
            val selected = summary.effective.values(dim)
            if (values.size < 2 && selected.isEmpty()) continue
            val dimCounts = counts.getValue(dim)
            val (shownValues, hiddenValues) = if (dim == FilterDimension.GROUP) {
                PickerFilter.groupList(values, dimCounts, selected).let {
                    if (state.groupsOpen) (it.shown + it.hidden) to emptyList() else it.shown to it.hidden
                }
            } else values to emptyList()
            val title = text(
                when (dim) {
                    FilterDimension.RESOLUTION -> R.string.picker_filter_resolution
                    FilterDimension.CODEC -> R.string.picker_filter_codec
                    FilterDimension.HDR -> R.string.picker_filter_hdr
                    FilterDimension.GROUP -> R.string.picker_filter_group
                },
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    shownValues.forEach { value ->
                        val label = if (dim == FilterDimension.CODEC) CodecLabel.of(value) else value
                        FilterChip(label, dimCounts[value] ?: 0, value in selected) { state.toggle(dim, value) }
                    }
                    if (hiddenValues.isNotEmpty()) {
                        FilterChip(text(R.string.picker_filter_more, hiddenValues.size), count = null, selected = false) {
                            state.groupsOpen = true
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FilterChip(label: String, count: Int?, selected: Boolean, press: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val back by animateColorAsState(if (selected) colors.primary else colors.onSurface.copy(alpha = 0.07f), fading())
    val front = if (selected) colors.onPrimary else colors.onSurface
    Row(
        Modifier.pops(selected, 0.06f).height(28.dp).clip(controlShape).background(back).clickable(role = Role.Button, onClick = press).padding(horizontal = 11.dp),
        Arrangement.spacedBy(6.dp),
        Alignment.CenterVertically,
    ) {
        Text(label, color = front, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count != null) {
            Text(
                "$count",
                color = front.copy(alpha = 0.85f),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Normal),
                maxLines = 1,
            )
        }
    }
}

/** A short message with one thing to do about it. */
@Composable
internal fun Said(title: String, more: String?, button: String, press: () -> Unit) = Column(Modifier.padding(horizontal = 8.dp, vertical = 12.dp), Arrangement.spacedBy(8.dp)) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    more?.takeIf { it.isNotBlank() }?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
    Capsule(button, true, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary, onClick = press)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Source(entry: PickerEntry, found: StreamList, best: Boolean, modifier: Modifier, play: (RowRef) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val main = found.list.defaultQuality(entry) ?: entry.refs.first()
    val why = found.list.best?.takeIf { it.ref in entry.refs }?.reason
    Row(
        modifier.fillMaxWidth().clip(cardShape(12.dp)).background(if (best) colors.onSurface.copy(alpha = 0.08f) else Color.Transparent)
            .clickable(role = Role.Button) { play(main) }.padding(horizontal = 12.dp, vertical = 10.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), Arrangement.spacedBy(4.dp)) {
            if (why != null) Text(
                text(when (why) { BestReason.REMEMBERED -> R.string.picker_best_remembered; BestReason.SAME_GROUP -> R.string.picker_best_same_group; BestReason.EXTENSION_PREFERRED -> R.string.picker_best_preferred }),
                color = colors.primary, style = MaterialTheme.typography.labelMedium,
            )
            when (entry) {
                is PickerEntry.StreamGroup -> {
                    val chosen = StreamCardQualities.main(entry, main)
                    Name(entry.name, chosen?.label)
                    entry.audioTag?.let { Aside(it) }
                    Others(StreamCardQualities.others(entry, chosen).map { (one, label) -> label to one.ref }, play)
                }
                is PickerEntry.Release -> {
                    val view = found.view(entry.row.ref)
                    Name(view?.header ?: entry.row.header, null)
                    (view?.cleanSubtitle ?: view?.subtitle)?.let { Aside(it, 2) }
                    val pills = view?.pills.orEmpty()
                    if (pills.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { pills.forEach { Tag(it.text) } }
                    view?.meta?.takeIf { it.isNotEmpty() }?.let { Aside(it.joinToString("  ") { one -> one.text }) }
                    Others(entry.qualities.filter { it.ref != main }.map { (it.resolution?.let { high -> "${high}p" } ?: "?") to it.ref }, play)
                }
            }
        }
        Box(Modifier.size(36.dp).background(if (best) colors.primary else colors.onSurface.copy(alpha = 0.1f), CircleShape), Alignment.Center) {
            Icon(Icons.PlayArrow, null, Modifier.size(20.dp), tint = if (best) colors.onPrimary else colors.onSurface)
        }
    }
}

@Composable
private fun Name(name: String, quality: String?) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    Text(name, Modifier.weight(1f, fill = false), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
    quality?.let { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.titleMedium, maxLines = 1) }
}

@Composable
private fun Aside(words: String, lines: Int = 1) =
    Text(words, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = lines, overflow = TextOverflow.Ellipsis)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Others(all: List<Pair<String, RowRef>>, play: (RowRef) -> Unit) {
    if (all.isNotEmpty()) FlowRow(Modifier.padding(top = 2.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
        all.forEach { (label, at) ->
            Text(
                label, Modifier.clip(controlShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)).clickable(role = Role.Button) { play(at) }.padding(horizontal = 12.dp, vertical = 5.dp),
                style = MaterialTheme.typography.labelMedium,
            )
        }
    }
}

@Composable
private fun Tag(words: String) =
    Text(words, Modifier.clip(CAPSULE).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)).padding(horizontal = 8.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall)
