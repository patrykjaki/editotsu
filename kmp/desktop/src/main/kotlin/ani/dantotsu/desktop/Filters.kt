package ani.dantotsu.desktop

import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ani.dantotsu.R
import ani.dantotsu.connections.anilist.AniMangaSearchResults
import ani.dantotsu.connections.anilist.Anilist
import ani.dantotsu.media.GenreTagGroups
import ani.dantotsu.media.GenreTagGroups.Entry
import ani.dantotsu.media.GenreTagGroups.Group
import ani.dantotsu.media.GenreTagGroups.Mark
import ani.dantotsu.media.Media
import ani.dantotsu.media.SearchFilterPolicy
import ani.dantotsu.media.SearchStatePolicy
import ani.dantotsu.media.user.ListSort
import ani.dantotsu.media.user.UserListFilter
import ani.dantotsu.media.user.UserListFilterPolicy
import java.time.Year

/** One thing to narrow by; one of [options] or none. [sorts] if it only puts in order, so that there is always one. */
class Facet(val name: String, val options: List<Pair<String, String>>, val chosen: String?, val open: Boolean = true, val sorts: Boolean = false, val choose: (String?) -> Unit)

/** Wanted and unwanted genres and tags. */
data class Picks(val genres: List<String>, val noGenres: List<String>, val tags: List<String>, val noTags: List<String>) {
    fun mark(entry: Entry) = if (entry.kind == GenreTagGroups.Kind.GENRE) GenreTagGroups.markOf(entry.name, genres, noGenres) else GenreTagGroups.markOf(entry.name, tags, noTags)

    fun with(entry: Entry, mark: Mark): Picks {
        val genre = entry.kind == GenreTagGroups.Kind.GENRE
        val yes = (if (genre) genres else tags).toMutableList()
        val no = (if (genre) noGenres else noTags).toMutableList()
        GenreTagGroups.set(entry.name, mark, yes, no)
        return if (genre) copy(genres = yes, noGenres = no) else copy(tags = yes, noTags = no)
    }

    val all get() = GenreTagGroups.selected(genres, noGenres, tags, noTags)
}

/** All that a page can be narrowed by, the same for search and for one's own lists. */
class Filters(val facets: List<Facet>, val picks: Picks, val pick: (Picks) -> Unit, val clear: () -> Unit)

private fun named(all: List<String>) = all.map { it to words(it.replace(' ', '_')) }

private val countries = listOf("JP" to R.string.country_japan, "KR" to R.string.country_korea, "CN" to R.string.country_china, "TW" to R.string.country_taiwan)

fun searchFilters(state: AppState, kind: Kind): Filters {
    val now = state.filters
    val anime = kind == Kind.ANIME
    fun set(new: AniMangaSearchResults) = state.filter(new)
    val sorts = Anilist.sortBy.zip(texts(R.array.sort_by))
    return Filters(
        listOfNotNull(
            Facet(text(R.string.chip_sort), sorts, now.sort ?: SearchFilterPolicy.DEFAULT_SORT, open = false, sorts = true) { set(now.copy(sort = SearchFilterPolicy.normalizeSort(it))) },
            Facet(text(R.string.format), named(if (anime) Anilist.animeFormats else Anilist.mangaFormats), now.format) { set(now.copy(format = it)) },
            Facet(text(R.string.chip_status), named(if (anime) Anilist.animeStatus else Anilist.mangaStatus), now.status) { set(now.copy(status = it)) },
            if (anime) Facet(text(R.string.season), named(Anilist.seasons), now.season) { set(now.copy(season = it)) } else null,
            Facet(text(R.string.year), years(Year.now().value + 1), (if (anime) now.seasonYear else now.startYear)?.toString(), open = false) {
                set(if (anime) now.copy(seasonYear = it?.toInt()) else now.copy(startYear = it?.toInt()))
            },
            if (state.account != null) Facet(text(R.string.list), listOf("true" to text(R.string.filter_on_list_in), "false" to text(R.string.filter_on_list_not_in)), now.onList?.toString()) {
                set(now.copy(onList = it?.toBoolean()))
            } else null,
            Facet(text(R.string.chip_country), countries.map { (code, name) -> code to text(name) }, now.countryOfOrigin, open = false) { set(now.copy(countryOfOrigin = it)) },
            Facet(text(R.string.source), named(SearchFilterPolicy.sources(Anilist.source, anime)), now.source, open = false) { set(now.copy(source = it)) },
            adult(now.isAdult) { set(now.copy(isAdult = it)) },
        ),
        Picks(now.genres.orEmpty(), now.excludedGenres.orEmpty(), now.tags.orEmpty(), now.excludedTags.orEmpty()),
        {
            fun List<String>.orNone() = toMutableList().takeIf { it.isNotEmpty() }
            set(now.copy(genres = it.genres.orNone(), excludedGenres = it.noGenres.orNone(), tags = it.tags.orNone(), excludedTags = it.noTags.orNone()))
        },
        // The order stays: it never hides anything.
        { set(now.copy().also { SearchStatePolicy.clearFilters(it); it.sort = now.sort }) },
    )
}

/** For the list called [name] out of [lists]. */
fun listFilters(state: AppState, kind: Kind, lists: Map<String, List<Media>>, name: String): Filters {
    val now = state.listFilters.getValue(kind)
    val anime = kind == Kind.ANIME
    fun set(new: UserListFilter) = state.filterList(kind, new)
    val sorts = mapOf(
        ListSort.DEFAULT to R.string.list_sort_default, ListSort.SCORE to R.string.list_sort_score, ListSort.TITLE to R.string.list_sort_title,
        ListSort.RELEASE to R.string.list_sort_release, ListSort.UPDATED to R.string.list_sort_updated,
    )
    val used = lists.values.flatten().mapNotNullTo(HashSet()) { it.startDate?.year }
    return Filters(
        listOfNotNull(
            Facet(text(R.string.chip_sort), sorts.map { (sort, name) -> sort.name to text(name) }, now.sortOf(name).name, open = false, sorts = true) {
                set(now.copy(listSorts = (now.listSorts + (name to ListSort.valueOf(checkNotNull(it)))).toMutableMap()))
            },
            Facet(text(R.string.format), named(UserListFilterPolicy.availableFormats(lists, if (anime) Anilist.animeFormats else Anilist.mangaFormats)), now.format) { set(now.copy(format = it)) },
            Facet(text(R.string.chip_status), named(UserListFilterPolicy.availableStatuses(lists, if (anime) Anilist.animeStatus else Anilist.mangaStatus)), now.status) { set(now.copy(status = it)) },
            Facet(text(R.string.year), used.sortedDescending().map { "$it" to "$it" }, now.year?.toString(), open = false) { set(now.copy(year = it?.toInt())) },
            adult(now.adultOnly) { set(now.copy(adultOnly = it)) },
        ),
        Picks(now.genres, now.excludedGenres, now.tags, now.excludedTags),
        { set(now.copy(genres = it.genres.toMutableList(), excludedGenres = it.noGenres.toMutableList(), tags = it.tags.toMutableList(), excludedTags = it.noTags.toMutableList())) },
        { set(UserListFilter(query = now.query, sort = now.sort, listSorts = now.listSorts)) },
    )
}

private fun years(newest: Int) = SearchFilterPolicy.yearsDescending(newest).map { "$it" to "$it" }

/** Only for accounts that show such titles. */
private fun adult(on: Boolean, set: (Boolean) -> Unit) =
    if (Anilist.adult) Facet(text(R.string.adult), listOf("true" to text(R.string.adult)), "true".takeIf { on }, open = false) { set(it != null) } else null

/** Genres first, then the tags by what they are about. */
fun groupsOf(genres: List<String>, tags: List<String>): List<Group> =
    GenreTagGroups.groups(genres, tags, Anilist.tagCategories, text(R.string.genres), text(R.string.other))

/** What is set, right above the results: a press takes it away again. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Chosen(filters: Filters, modifier: Modifier = Modifier) {
    val set = filters.facets.filter { !it.sorts && it.chosen != null }.map { facet ->
        Triple(facet.options.firstOrNull { it.first == facet.chosen }?.second ?: facet.name, true) { facet.choose(null) }
    } + filters.picks.all.map { (entry, mark) ->
        val wanted = mark == Mark.INCLUDE
        Triple(entry.name, wanted) { filters.pick(filters.picks.with(entry, Mark.NONE)) }
    }
    AnimatedVisibility(set.isNotEmpty(), modifier) {
        FlowRow(Modifier.padding(top = 8.dp), Arrangement.spacedBy(6.dp), Arrangement.spacedBy(6.dp)) {
            val colors = MaterialTheme.colorScheme
            set.forEach { (name, wanted, remove) ->
                Row(
                    Modifier.height(28.dp).clip(controlShape).marked(if (wanted) colors.primary else Color.Transparent, !wanted).clickable(role = Role.Button, onClick = remove)
                        .semantics { contentDescription = text(R.string.remove_filter, name) }.padding(start = 12.dp, end = 8.dp),
                    Arrangement.spacedBy(4.dp), Alignment.CenterVertically,
                ) {
                    MarkName(name, wanted, !wanted)
                    Icon(Icons.Close, contentDescription = null, Modifier.size(14.dp), tint = if (wanted) colors.onPrimary else colors.onSurfaceVariant)
                }
            }
            if (set.size > 1) Box(Modifier.height(28.dp).clip(controlShape).clickable(role = Role.Button, onClick = filters.clear).padding(horizontal = 10.dp), Alignment.Center) {
                Text(text(R.string.reset_filters), color = colors.primary, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** Every filter, always there: a press works at once. [genres] is null while they are on their way. */
@Composable
fun FilterPanel(filters: Filters, genres: List<Group>?, top: @Composable () -> Unit = {}) {
    val folded = remember { mutableStateMapOf<String, Boolean>() }
    var looked by remember { mutableStateOf("") }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
        item("top") { top() }
        filters.facets.forEach { facet ->
            item(facet.name) {
                val open = folded[facet.name]?.not() ?: facet.open
                Section(facet.name, facet.options.firstOrNull { it.first == facet.chosen }?.second, open, { folded[facet.name] = open }) {
                    Options(facet.options, { it.first == facet.chosen }) { (key, name) ->
                        Mark(name, key == facet.chosen, false) { if (key != facet.chosen) facet.choose(key) else if (!facet.sorts) facet.choose(null) }
                    }
                }
            }
        }
        if (genres == null) return@LazyColumn item("waiting") { Box(Modifier.fillMaxWidth().padding(24.dp), Alignment.Center) { Working() } }
        item("look") { SmallField(looked, text(R.string.search_genres_and_tags), Modifier.padding(top = 14.dp)) { looked = it } }
        val groups = if (looked.isBlank()) genres else GenreTagGroups.search(genres, looked)
        groups.forEach { group ->
            item("group ${group.title}") {
                val open = looked.isNotBlank() || (folded[group.title]?.not() ?: group.isGenres)
                val marked = group.entries.filter { filters.picks.mark(it) != Mark.NONE }
                Section(group.title, marked.takeIf { it.isNotEmpty() }?.joinToString { it.name }, open, { folded[group.title] = open }) {
                    Options(group.entries, { it in marked }, if (group.isGenres) group.entries.size else FIRST) { entry ->
                        // The first press wants one, the second leaves it out, the third forgets it.
                        val mark = filters.picks.mark(entry)
                        Mark(entry.name, mark == Mark.INCLUDE, mark == Mark.EXCLUDE) {
                            filters.pick(filters.picks.with(entry, Mark.entries[(mark.ordinal + 1) % Mark.entries.size]))
                        }
                    }
                }
            }
        }
    }
}

private const val FIRST = 12

/** A name that folds what is under it. Folded, it says what is chosen there. */
@Composable
private fun Section(name: String, chosen: String?, open: Boolean, fold: () -> Unit, content: @Composable () -> Unit) = Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
    val colors = MaterialTheme.colorScheme
    val turn by animateFloatAsState(if (open) 180f else 0f, fading())
    if (name.isNotEmpty()) Row(
        Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = fold), Arrangement.spacedBy(8.dp), Alignment.CenterVertically,
    ) {
        Text(name, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        Text(if (open) "" else chosen.orEmpty(), Modifier.weight(1f), color = colors.primary, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Icon(Icons.Down, contentDescription = null, Modifier.size(20.dp).rotate(turn), tint = colors.onSurfaceVariant)
    }
    AnimatedVisibility(open) { Box(Modifier.padding(bottom = 8.dp)) { content() } }
}

/** The [first] ones and what is chosen; the rest on request. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> Options(all: List<T>, chosen: (T) -> Boolean, first: Int = FIRST, option: @Composable (T) -> Unit) {
    var more by remember { mutableStateOf(false) }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        all.filterIndexed { index, it -> more || all.size <= first + 2 || index < first || chosen(it) }.forEach { option(it) }
        if (!more && all.size > first + 2) Box(Modifier.height(28.dp).clip(controlShape).clickable(role = Role.Button) { more = true }.padding(horizontal = 10.dp), Alignment.Center) {
            Text(text(R.string.show_more), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun Mark(name: String, wanted: Boolean, unwanted: Boolean, press: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val back by animateColorAsState(
        when {
            wanted -> colors.primary
            unwanted -> Color.Transparent
            else -> colors.onSurface.copy(alpha = 0.07f)
        }, fading(),
    )
    Box(Modifier.pops(wanted to unwanted, 0.06f).height(28.dp).clip(controlShape).marked(back, unwanted).clickable(role = Role.Button, onClick = press).padding(horizontal = 11.dp), Alignment.Center) {
        MarkName(name, wanted, unwanted)
    }
}

/** Filled for what is wanted, only a frame for what is left out: in a red theme the colours alone would look the same. */
@Composable
private fun Modifier.marked(back: Color, unwanted: Boolean) =
    background(back).then(if (unwanted) Modifier.border(1.5.dp, MaterialTheme.colorScheme.error, controlShape) else Modifier)

@Composable
private fun MarkName(name: String, wanted: Boolean, unwanted: Boolean) = Text(
    name, color = if (wanted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
    textDecoration = if (unwanted) TextDecoration.LineThrough else null, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
)

@Composable
fun SmallField(value: String, hint: String, modifier: Modifier = Modifier, icon: ImageVector = Icons.Search, enter: (() -> Unit)? = null, hidden: Boolean = false, type: (String) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface)
    val keys = if (enter == null) Modifier else Modifier.onPreviewKeyEvent { event ->
        (event.key == Key.Enter || event.key == Key.NumPadEnter).also { if (it && event.type == KeyEventType.KeyDown && value.isNotBlank()) enter() }
    }
    BasicTextField(value, type, modifier.fillMaxWidth().then(keys), singleLine = true, textStyle = style, cursorBrush = SolidColor(colors.primary), visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None) { field ->
        Row(Modifier.height(32.dp).background(colors.onSurface.copy(alpha = 0.08f), controlShape).border(1.dp, rim(Color.Transparent), controlShape).padding(horizontal = 10.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, Modifier.size(16.dp), tint = colors.onSurfaceVariant)
            Box(Modifier.weight(1f)) {
                if (value.isEmpty()) Text(hint, color = colors.onSurfaceVariant, style = style, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
            if (value.isNotEmpty()) Icon(Icons.Close, text(R.string.clear), Modifier.size(16.dp).clip(controlShape).clickable(role = Role.Button) { type("") }, tint = colors.onSurfaceVariant)
        }
    }
}

/** The genres and tags that AniList knows, asked for the first time they are needed. */
@Composable
fun knownGroups(state: AppState): List<Group>? {
    LaunchedEffect(Unit) { state.loadGenres() }
    val genres = (state.genres as? Load.Done)?.value
    return remember(genres) { genres?.let { groupsOf(it, Anilist.tags.orEmpty().filterKeys { adult -> !adult || Anilist.adult }.values.flatten()) } }
}

/** Only what is on these lists. Tags that give something away are left out. */
@Composable
fun groupsOnLists(state: AppState, lists: Map<String, List<Media>>): List<Group> {
    LaunchedEffect(Unit) { state.loadGenres() }
    return remember(lists, state.genres) {
        val all = lists.values.flatten().distinctBy { it.id }
        groupsOf(all.flatMap { it.genres }.distinct(), all.flatMap { one -> one.tags.filterIndexed { index, _ -> one.tagsIsSpoiler.getOrNull(index) != true } }.distinct())
    }
}
